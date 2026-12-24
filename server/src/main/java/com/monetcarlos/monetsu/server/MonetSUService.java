// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.server;

import static android.Manifest.permission.WRITE_SECURE_SETTINGS;
import static com.monetcarlos.monetsu.MonetSUApiConstants.ATTACH_APPLICATION_API_VERSION;
import static com.monetcarlos.monetsu.MonetSUApiConstants.ATTACH_APPLICATION_PACKAGE_NAME;
import static com.monetcarlos.monetsu.MonetSUApiConstants.BIND_APPLICATION_PERMISSION_GRANTED;
import static com.monetcarlos.monetsu.MonetSUApiConstants.BIND_APPLICATION_SERVER_PATCH_VERSION;
import static com.monetcarlos.monetsu.MonetSUApiConstants.BIND_APPLICATION_SERVER_SECONTEXT;
import static com.monetcarlos.monetsu.MonetSUApiConstants.BIND_APPLICATION_SERVER_UID;
import static com.monetcarlos.monetsu.MonetSUApiConstants.BIND_APPLICATION_SERVER_VERSION;
import static com.monetcarlos.monetsu.MonetSUApiConstants.BIND_APPLICATION_SHOULD_SHOW_REQUEST_PERMISSION_RATIONALE;
import static com.monetcarlos.monetsu.MonetSUApiConstants.REQUEST_PERMISSION_REPLY_ALLOWED;
import static com.monetcarlos.monetsu.MonetSUApiConstants.REQUEST_PERMISSION_REPLY_IS_ONETIME;
import static com.monetcarlos.monetsu.server.ServerConstants.MANAGER_APPLICATION_ID;
import static com.monetcarlos.monetsu.server.ServerConstants.PERMISSION;

import android.Manifest;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Context;
import android.content.IContentProvider;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.content.pm.UserInfo;
import android.ddm.DdmHandleAppName;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import kotlin.collections.ArraysKt;
import moe.shizuku.api.BinderContainer;
import com.monetcarlos.monetsu.common.util.BuildUtils;
import com.monetcarlos.monetsu.common.util.OsUtils;
import moe.shizuku.server.IShizukuApplication;
import rikka.hidden.compat.ActivityManagerApis;
import rikka.hidden.compat.DeviceIdleControllerApis;
import rikka.hidden.compat.PackageManagerApis;
import rikka.hidden.compat.PermissionManagerApis;
import rikka.hidden.compat.UserManagerApis;
import rikka.parcelablelist.ParcelableListSlice;
import rikka.rish.RishConfig;
import com.monetcarlos.monetsu.MonetSUApiConstants;
import com.monetcarlos.monetsu.RuntimeLog;
import com.monetcarlos.monetsu.server.api.IContentProviderUtils;
import com.monetcarlos.monetsu.server.util.HandlerUtil;
import com.monetcarlos.monetsu.server.util.UserHandleCompat;

public class MonetSUService extends Service<MonetSUUserServiceManager, MonetSUClientManager, MonetSUConfigManager> {
    private static boolean rootDropped;

    public static void main(String[] args) {
        rootDropped = OsUtils.getUid() == 2000 && java.util.Arrays.asList(args).contains("--root-dropped");
        DdmHandleAppName.setAppName("monetsu_server", 0);
        RishConfig.setLibraryPath(System.getProperty("monetsu.library.path"));

        Looper.prepareMainLooper();
        new MonetSUService();
        Looper.loop();
    }

    private static void waitSystemService(String name) {
        while (ServiceManager.getService(name) == null) {
            try {
                LOGGER.i("service " + name + " is not started, wait 1s.");
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                LOGGER.w(e.getMessage(), e);
            }
        }
    }

    public static ApplicationInfo getManagerApplicationInfo() {
        return PackageManagerApis.getApplicationInfoNoThrow(MANAGER_APPLICATION_ID, 0, 0);
    }

    @SuppressWarnings({"FieldCanBeLocal"})
    private final Handler mainHandler = new Handler(Looper.myLooper());
    //private final Context systemContext = HiddenApiBridge.getSystemContext();
    private final MonetSUClientManager clientManager;
    private final MonetSUConfigManager configManager;
    private final int managerAppId;
    private final MainLooperWatchdog watchdog = new MainLooperWatchdog(mainHandler);
    private final AuthorizationDiagnostics authorizationDiagnostics = new AuthorizationDiagnostics();
    // Stable only for this live server, unlike a PID that Android may reuse.
    private final String startupSession = java.util.UUID.randomUUID().toString();

    public MonetSUService() {
        super();

        HandlerUtil.setMainHandler(mainHandler);

        LOGGER.i("starting server...");

        waitSystemService("package");
        waitSystemService(Context.ACTIVITY_SERVICE);
        waitSystemService(Context.USER_SERVICE);
        waitSystemService(Context.APP_OPS_SERVICE);

        ApplicationInfo ai = getManagerApplicationInfo();
        if (ai == null) {
            System.exit(ServerConstants.MANAGER_APP_NOT_FOUND);
        }

        assert ai != null;
        managerAppId = ai.uid;

        configManager = getConfigManager();
        clientManager = getClientManager();

        final String installedApk = ai.sourceDir;
        ApkChangedObservers.start(installedApk, () -> {
            ApplicationInfo manager = getManagerApplicationInfo();
            if (manager == null) {
                LOGGER.w("manager app is uninstalled in user 0, exiting...");
                System.exit(ServerConstants.MANAGER_APP_NOT_FOUND);
            } else if (!installedApk.equals(manager.sourceDir)) {
                LOGGER.i("manager APK was replaced, exiting old service");
                System.exit(0);
            }
        });

        BinderSender.register(this);

        mainHandler.post(() -> {
            sendBinderToManager();
            sendBinderToClient();
        });
    }

    @Override
    public MonetSUUserServiceManager onCreateUserServiceManager() {
        return new MonetSUUserServiceManager();
    }

    @Override
    public MonetSUClientManager onCreateClientManager() {
        return new MonetSUClientManager(getConfigManager());
    }

    @Override
    public MonetSUConfigManager onCreateConfigManager() {
        return new MonetSUConfigManager();
    }

    @Override
    public boolean checkCallerManagerPermission(String func, int callingUid, int callingPid) {
        return UserHandleCompat.getAppId(callingUid) == managerAppId;
    }

    @Override
    public boolean checkCallerPermission(String func, int callingUid, int callingPid, @Nullable ClientRecord clientRecord) {
        if (UserHandleCompat.getAppId(callingUid) == managerAppId) {
            return true;
        }
        return false;
    }

    @Override
    public void exit() {
        enforceManagerPermission("exit");
        RuntimeLog.add("Service stop requested");
        LOGGER.i("exit");
        System.exit(0);
    }

    @Override
    public void attachUserService(IBinder binder, Bundle options) {
        enforceManagerPermission("func");

        super.attachUserService(binder, options);
    }

    @Override
    public void attachApplication(IShizukuApplication application, Bundle args) {
        if (application == null || args == null) {
            return;
        }

        String requestPackageName = args.getString(ATTACH_APPLICATION_PACKAGE_NAME);
        if (requestPackageName == null) {
            return;
        }
        int apiVersion = args.getInt(ATTACH_APPLICATION_API_VERSION, -1);

        int callingPid = Binder.getCallingPid();
        int callingUid = Binder.getCallingUid();
        boolean isManager;
        ClientRecord clientRecord = null;

        List<String> packages = PackageManagerApis.getPackagesForUidNoThrow(callingUid);
        if (!packages.contains(requestPackageName)) {
            LOGGER.w("Request package " + requestPackageName + "does not belong to uid " + callingUid);
            throw new SecurityException("Request package " + requestPackageName + "does not belong to uid " + callingUid);
        }

        isManager = MANAGER_APPLICATION_ID.equals(requestPackageName);

        clientRecord = clientManager.findClient(callingUid, callingPid);
        if (clientRecord == null) {
            synchronized (this) {
                MonetSUConfig.PackageEntry prior = configManager.find(callingUid);
                if (prior != null && !prior.packages.contains(requestPackageName)) {
                    configManager.remove(callingUid);
                }
                clientRecord = clientManager.addClient(callingUid, callingPid, application, requestPackageName, apiVersion);
            }
            if (clientRecord == null) {
                LOGGER.w("Add client failed");
                return;
            }
        }

        LOGGER.d("attachApplication: %s %d %d", requestPackageName, callingUid, callingPid);

        int replyServerVersion = MonetSUApiConstants.SERVER_VERSION;
        if (apiVersion == -1) {
            // MonetSUBinderWrapper has adapted API v13 in dev.com.monetcarlos.monetsu:api 12.2.0, however
            // attachApplication in 12.2.0 is still old, so that server treat the client as pre 13.
            // This finally cause transactRemote fails.
            // So we can pass 12 here to pretend we are v12 server.
            replyServerVersion = 12;
        }

        Bundle reply = new Bundle();
        reply.putInt(BIND_APPLICATION_SERVER_UID, OsUtils.getUid());
        reply.putInt(BIND_APPLICATION_SERVER_VERSION, replyServerVersion);
        reply.putString(BIND_APPLICATION_SERVER_SECONTEXT, OsUtils.getSELinuxContext());
        reply.putInt(BIND_APPLICATION_SERVER_PATCH_VERSION, MonetSUApiConstants.SERVER_PATCH_VERSION);
        if (!isManager) {
            reply.putBoolean(BIND_APPLICATION_PERMISSION_GRANTED, Objects.requireNonNull(clientRecord).allowed);
            reply.putBoolean(BIND_APPLICATION_SHOULD_SHOW_REQUEST_PERMISSION_RATIONALE, false);
        } else {
            try {
                PermissionManagerApis.grantRuntimePermission(MANAGER_APPLICATION_ID,
                        WRITE_SECURE_SETTINGS, UserHandleCompat.getUserId(callingUid));
            } catch (RemoteException | SecurityException e) {
                // Some devices deny this optional boot-start permission to the Shell UID.
                // The manager must still receive its binder and finish attaching.
                LOGGER.w(e, "grant WRITE_SECURE_SETTINGS");
            }
        }
        try {
            application.bindApplication(reply);
            if (!isManager) authorizationDiagnostics.connected(clientRecord);
        } catch (Throwable e) {
            LOGGER.w(e, "attachApplication");
        }
    }

    @Override
    protected void onPermissionRequested(@NonNull ClientRecord clientRecord) {
        authorizationDiagnostics.requested(clientRecord);
    }

    @Override
    public void showPermissionConfirmation(int requestCode, @NonNull ClientRecord clientRecord, int callingUid, int callingPid, int userId) {
        if (configManager.isAllowlistOnly()) {
            clientRecord.dispatchRequestPermissionResult(requestCode, false);
            return;
        }
        ApplicationInfo ai = PackageManagerApis.getApplicationInfoNoThrow(clientRecord.packageName, 0, userId);
        if (ai == null) {
            return;
        }

        PackageInfo pi = PackageManagerApis.getPackageInfoNoThrow(MANAGER_APPLICATION_ID, 0, userId);
        UserInfo userInfo = UserManagerApis.getUserInfo(userId);
        boolean isWorkProfileUser = BuildUtils.atLeast30() ?
                "android.os.usertype.profile.MANAGED".equals(userInfo.userType) :
                (userInfo.flags & UserInfo.FLAG_MANAGED_PROFILE) != 0;
        if (pi == null && !isWorkProfileUser) {
            LOGGER.w("Manager not found in non work profile user %d. Revoke permission", userId);
            clientRecord.dispatchRequestPermissionResult(requestCode, false);
            return;
        }

        Intent intent = new Intent(ServerConstants.REQUEST_PERMISSION_ACTION)
                .setPackage(MANAGER_APPLICATION_ID)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NEW_DOCUMENT)
                .putExtra("uid", callingUid)
                .putExtra("pid", callingPid)
                .putExtra("requestCode", requestCode)
                .putExtra("applicationInfo", ai);
        ActivityManagerApis.startActivityNoThrow(intent, null, isWorkProfileUser ? 0 : userId);
    }

    @Override
    public void dispatchPermissionConfirmationResult(int requestUid, int requestPid, int requestCode, Bundle data) throws RemoteException {
        if (UserHandleCompat.getAppId(Binder.getCallingUid()) != managerAppId) {
            LOGGER.w("dispatchPermissionConfirmationResult called not from the manager package");
            return;
        }

        if (data == null) {
            return;
        }

        boolean allowed = data.getBoolean(REQUEST_PERMISSION_REPLY_ALLOWED);
        if (allowed && configManager.isAllowlistOnly()) {
            for (ClientRecord record : clientManager.findClients(requestUid)) {
                if (record.pid == requestPid) record.dispatchRequestPermissionResult(requestCode, record.allowed);
            }
            return;
        }
        boolean onetime = data.getBoolean(REQUEST_PERMISSION_REPLY_IS_ONETIME);
        RuntimeLog.add("Authorization " + (allowed ? "allowed" : "denied") + " for UID " + requestUid
                + (onetime ? " (session)" : ""));

        LOGGER.i("dispatchPermissionConfirmationResult: uid=%d, pid=%d, requestCode=%d, allowed=%s, onetime=%s",
                requestUid, requestPid, requestCode, Boolean.toString(allowed), Boolean.toString(onetime));

        List<ClientRecord> records = clientManager.findClients(requestUid);
        List<String> packages = new ArrayList<>();
        if (records.isEmpty()) {
            LOGGER.w("dispatchPermissionConfirmationResult: no client for uid %d was found", requestUid);
        } else {
            for (ClientRecord record : records) {
                packages.add(record.packageName);
                record.allowed = allowed;
                if (record.pid == requestPid) {
                    record.dispatchRequestPermissionResult(requestCode, allowed);
                }
            }
        }

        if (!onetime && !packages.isEmpty()) {
            configManager.update(requestUid, packages, ConfigManager.MASK_PERMISSION, allowed ? ConfigManager.FLAG_ALLOWED : ConfigManager.FLAG_DENIED);
        }

    }

    @Override
    public int getFlagsForUid(int uid, int mask) {
        if (UserHandleCompat.getAppId(Binder.getCallingUid()) != managerAppId) {
            LOGGER.w("getFlagsForUid is allowed to be called only from the manager");
            return 0;
        }
        MonetSUConfig.PackageEntry entry = configManager.find(uid);
        int stored = entry == null ? 0 : entry.flags;
        if ((mask & ServerConstants.FLAG_SESSION_ALLOWED) != 0 && (stored & ConfigManager.FLAG_ALLOWED) == 0) {
            for (ClientRecord record : clientManager.findClients(uid)) {
                if (record.allowed) return (stored | ServerConstants.FLAG_SESSION_ALLOWED) & mask;
            }
        }
        return stored & mask;
    }

    @Override
    public void updateFlagsForUid(int uid, int mask, int value) throws RemoteException {
        if (UserHandleCompat.getAppId(Binder.getCallingUid()) != managerAppId) {
            LOGGER.w("updateFlagsForUid is allowed to be called only from the manager");
            return;
        }

        if ((mask & ConfigManager.MASK_PERMISSION) != 0) {
            boolean allowed = (value & ConfigManager.FLAG_ALLOWED) != 0;
            RuntimeLog.add("Authorization " + (allowed ? "enabled" : "revoked") + " for UID " + uid);


            List<ClientRecord> records = clientManager.findClients(uid);
            for (ClientRecord record : records) {
                if (allowed) {
                    record.allowed = true;
                } else {
                    record.allowed = false;
                    ActivityManagerApis.forceStopPackageNoThrow(record.packageName, UserHandleCompat.getUserId(record.uid));
                    onPermissionRevoked(record.packageName);
                }
            }

        }

        configManager.update(uid, PackageManagerApis.getPackagesForUidNoThrow(uid), mask, value);
    }

    private void onPermissionRevoked(String packageName) {
        getUserServiceManager().removeUserServicesForPackage(packageName);
    }

    private ParcelableListSlice<PackageInfo> getApplications(int userId) {
        List<PackageInfo> list = new ArrayList<>();
        for (int user : applicationUsers(userId)) {
            int flagsForList = PackageManager.GET_META_DATA | PackageManager.GET_PERMISSIONS | PackageManager.GET_PROVIDERS;
            for (PackageInfo pi : ClientPackages.read(flagsForList, user)) {
                if (Objects.equals(MANAGER_APPLICATION_ID, pi.packageName)) continue;
                if (pi.applicationInfo == null) continue;

                int uid = pi.applicationInfo.uid;
                int flags = 0;
                MonetSUConfig.PackageEntry entry = configManager.find(uid);
                if (entry != null) {
                    if (entry.packages != null && !entry.packages.contains(pi.packageName))
                        continue;
                    flags = entry.flags & ConfigManager.MASK_PERMISSION;
                }

                if (flags != 0 || clientManager.findClients(uid).stream()
                        .anyMatch(record -> record.allowed && pi.packageName.equals(record.packageName))) {
                    list.add(pi);
                } else if (supportsClientApi(pi)) {
                    list.add(pi);
                }
            }

        }
        return new ParcelableListSlice<>(list);
    }

    private static boolean supportsClientApi(PackageInfo info) {
        if (info.requestedPermissions == null || !ArraysKt.contains(info.requestedPermissions, PERMISSION)) {
            return false;
        }
        Bundle metadata = info.applicationInfo.metaData;
        if (metadata != null && metadata.getBoolean("moe.shizuku.client.V3_SUPPORT", false)) {
            return true;
        }
        return ClientProvider.MONETSU.isDeclaredBy(info) || ClientProvider.SHIZUKU.isDeclaredBy(info);
    }

    private static Iterable<Integer> applicationUsers(int userId) {
        return userId == -1 ? UserManagerApis.getUserIdsNoThrow() : List.of(userId);
    }

    private static ParcelableListSlice<PackageInfo> getInstalledApplications(int userId, boolean requestedPermissions) {
        List<PackageInfo> packages = new ArrayList<>();
        for (int user : applicationUsers(userId)) {
            packages.addAll(ClientPackages.read(requestedPermissions ? PackageManager.GET_PERMISSIONS : 0, user));
        }
        return new ParcelableListSlice<>(packages);
    }

    @Override
    public boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
        if (code == ServerConstants.BINDER_TRANSACTION_ALLOWLIST_ONLY) {
            enforceManagerPermission("allowlistOnly");
            data.enforceInterface(MonetSUApiConstants.BINDER_DESCRIPTOR);
            if (data.dataAvail() >= 4) configManager.setAllowlistOnly(data.readBoolean());
            reply.writeNoException();
            reply.writeBoolean(configManager.isAllowlistOnly());
            return true;
        }
        if (code == ServerConstants.BINDER_TRANSACTION_SET_WATCHDOG) {
            enforceManagerPermission("setWatchdog");
            data.enforceInterface(MonetSUApiConstants.BINDER_DESCRIPTOR);
            watchdog.setEnabled(data.readBoolean());
            reply.writeNoException();
            return true;
        }
        //LOGGER.d("transact: code=%d, calling uid=%d", code, Binder.getCallingUid());
        if (code == ServerConstants.BINDER_TRANSACTION_FREEZE_APPS ||
                code == ServerConstants.BINDER_TRANSACTION_SET_APP_FROZEN) {
            enforceManagerPermission("manageFrozenApps");
            data.enforceInterface(MonetSUApiConstants.BINDER_DESCRIPTOR);
            int userId = UserHandleCompat.getUserId(Binder.getCallingUid());
            long identity = Binder.clearCallingIdentity();
            try {
                if (code == ServerConstants.BINDER_TRANSACTION_FREEZE_APPS) {
                    AppFreeze.writeApps(reply, userId);
                } else {
                    boolean changed = AppFreeze.change(userId, data.readString(), data.readInt(),
                            data.readLong(), data.readBoolean(), data.readInt(), data.readInt());
                    reply.writeNoException();
                    reply.writeBoolean(changed);
                }
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException("Package enablement is unavailable", error);
            } finally {
                Binder.restoreCallingIdentity(identity);
            }
            return true;
        }
        if (code == ServerConstants.BINDER_TRANSACTION_AUTHORIZATION_DIAGNOSTICS) {
            enforceManagerPermission("getAuthorizationDiagnostics");
            data.enforceInterface(MonetSUApiConstants.BINDER_DESCRIPTOR);
            int uid = data.readInt();
            String packageName = data.readString();
            if (!PackageManagerApis.getPackagesForUidNoThrow(uid).contains(packageName)) {
                reply.writeNoException();
                reply.writeBoolean(false);
                return true;
            }
            int permissionMask = MonetSUConfigManager.MASK_PERMISSION | ServerConstants.FLAG_SESSION_ALLOWED;
            AuthorizationDiagnostics.Events events = authorizationDiagnostics.events(uid, packageName);
            reply.writeNoException();
            reply.writeBoolean(true);
            reply.writeInt(getFlagsForUid(uid, permissionMask));
            reply.writeLong(events.connectedAt());
            reply.writeLong(events.requestedAt());
            return true;
        }
        if (code == ServerConstants.BINDER_TRANSACTION_ACCESSIBILITY_TARGET_POLICY) {
            enforceManagerPermission("getAccessibilityTargetPolicy");
            data.enforceInterface(MonetSUApiConstants.BINDER_DESCRIPTOR);
            int uid = data.readInt();
            String packageName = data.readString();
            int userId = UserHandleCompat.getUserId(Binder.getCallingUid());
            AccessibilityServiceInfo targetInfo = data.dataAvail() > 0
                    ? data.readTypedObject(AccessibilityServiceInfo.CREATOR) : null;
            int policy = -1; // unavailable/unknown
            if (packageName != null && UserHandleCompat.getUserId(uid) == userId
                    && PackageManagerApis.getPackagesForUidNoThrow(uid).contains(packageName)) {
                long identity = Binder.clearCallingIdentity();
                try {
                    // Use Android's own read-only check for device policies
                    // and Enhanced Confirmation Mode. Never change either.
                    android.os.IBinder access = ServiceManager.getService("accessibility");
                    Class<?> iface = Class.forName("android.view.accessibility.IAccessibilityManager");
                    Class<?> stub = Class.forName("android.view.accessibility.IAccessibilityManager$Stub");
                    Object service = stub.getMethod("asInterface", android.os.IBinder.class).invoke(null, access);
                    Object allowed;
                    try {
                        // Android 13–16 package-based policy API.
                        allowed = iface.getMethod("isAccessibilityTargetAllowed", String.class,
                                int.class, int.class).invoke(service, packageName, uid, userId);
                    } catch (NoSuchMethodException unavailable) {
                        // Android 17 uses the concrete service. Verify the
                        // component against the actual installed package before
                        // passing it to the platform's read-only policy check.
                        ServiceInfo supplied = targetInfo == null || targetInfo.getResolveInfo() == null
                                ? null : targetInfo.getResolveInfo().serviceInfo;
                        PackageInfo installed = PackageManagerApis.getPackageInfoNoThrow(packageName,
                                PackageManager.GET_SERVICES, userId);
                        boolean verified = supplied != null && supplied.applicationInfo != null
                                && supplied.applicationInfo.uid == uid && packageName.equals(supplied.packageName)
                                && Manifest.permission.BIND_ACCESSIBILITY_SERVICE.equals(supplied.permission)
                                && installed != null && installed.applicationInfo != null
                                && installed.applicationInfo.uid == uid && installed.services != null
                                && java.util.Arrays.stream(installed.services).anyMatch(candidate ->
                                        packageName.equals(candidate.packageName)
                                        && Objects.equals(supplied.name, candidate.name)
                                        && Manifest.permission.BIND_ACCESSIBILITY_SERVICE.equals(candidate.permission));
                        allowed = verified
                                ? iface.getMethod("isAccessibilityServiceTargetAllowed",
                                        AccessibilityServiceInfo.class, int.class)
                                        .invoke(service, targetInfo, userId)
                                : null;
                    }
                    if (allowed instanceof Boolean value) policy = value ? 1 : 0;
                } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                    LOGGER.w(error, "Accessibility target policy unavailable");
                } finally {
                    Binder.restoreCallingIdentity(identity);
                }
            }
            reply.writeNoException();
            reply.writeInt(policy);
            return true;
        }
        if (code == ServerConstants.BINDER_TRANSACTION_RECONNECT_AUTHORIZED_APP) {
            enforceManagerPermission("reconnectAuthorizedApp");
            data.enforceInterface(MonetSUApiConstants.BINDER_DESCRIPTOR);
            int uid = data.readInt();
            String packageName = data.readString();
            int userId = UserHandleCompat.getUserId(Binder.getCallingUid());
            boolean requested = false;
            if (packageName != null && UserHandleCompat.getUserId(uid) == userId
                    && PackageManagerApis.getPackagesForUidNoThrow(uid).contains(packageName)
                    && (getFlagsForUid(uid, MonetSUConfigManager.MASK_PERMISSION | ServerConstants.FLAG_SESSION_ALLOWED)
                        & (MonetSUConfigManager.FLAG_ALLOWED | ServerConstants.FLAG_SESSION_ALLOWED)) != 0) {
                PackageInfo info = PackageManagerApis.getPackageInfoNoThrow(packageName,
                        PackageManager.GET_PERMISSIONS | PackageManager.GET_PROVIDERS, userId);
                if (info != null && info.applicationInfo != null && info.applicationInfo.uid == uid
                        && info.requestedPermissions != null && ArraysKt.contains(info.requestedPermissions, PERMISSION)
                        && (ClientProvider.MONETSU.isDeclaredBy(info) || ClientProvider.SHIZUKU.isDeclaredBy(info))) {
                    long identity = Binder.clearCallingIdentity();
                    try {
                        // A retry sends only the existing service Binder, does
                        // not grant permissions or force-stop the running client.
                        sendBinderToUserApp(this, packageName, userId, false);
                        requested = true;
                    } finally {
                        Binder.restoreCallingIdentity(identity);
                    }
                }
            }
            reply.writeNoException();
            reply.writeBoolean(requested);
            return true;
        }
        if (code == ServerConstants.BINDER_TRANSACTION_START_SCENE_ADB ||
                code == ServerConstants.BINDER_TRANSACTION_START_ADB_APP) {
            enforceManagerPermission("startAdbApp");
            data.enforceInterface(MonetSUApiConstants.BINDER_DESCRIPTOR);
            int userId = UserHandleCompat.getUserId(Binder.getCallingUid());
            IndependentAdbApp app = code == ServerConstants.BINDER_TRANSACTION_START_SCENE_ADB
                    ? IndependentAdbApp.SCENE : IndependentAdbApp.forPackage(data.readString());
            IndependentAdbApp.Result result = app == null
                    ? IndependentAdbApp.Result.UNSUPPORTED : app.start(userId);
            reply.writeNoException();
            reply.writeString(result.name());
            return true;
        }
        if (code == ServerConstants.BINDER_TRANSACTION_ADB_APP_STATUS) {
            enforceManagerPermission("getAdbAppStatus");
            data.enforceInterface(MonetSUApiConstants.BINDER_DESCRIPTOR);
            IndependentAdbApp app = IndependentAdbApp.forPackage(data.readString());
            int userId = UserHandleCompat.getUserId(Binder.getCallingUid());
            Boolean running = app == null ? null : app.runningStatus(userId);
            reply.writeNoException();
            reply.writeInt(running == null ? -1 : running ? 1 : 0);
            return true;
        }
        if (code == ServerConstants.BINDER_TRANSACTION_STOP_ADB_APP) {
            enforceManagerPermission("stopAdbApp");
            data.enforceInterface(MonetSUApiConstants.BINDER_DESCRIPTOR);
            IndependentAdbApp app = IndependentAdbApp.forPackage(data.readString());
            int userId = UserHandleCompat.getUserId(Binder.getCallingUid());
            boolean stopped = app != null && app.stop(userId);
            reply.writeNoException();
            reply.writeBoolean(stopped);
            return true;
        }
        if (code == ServerConstants.BINDER_TRANSACTION_ROOT_DROPPED) {
            enforceManagerPermission("getStartupIdentity");
            data.enforceInterface(MonetSUApiConstants.BINDER_DESCRIPTOR);
            reply.writeNoException();
            reply.writeBoolean(rootDropped);
            reply.writeInt(OsUtils.getPid());
            reply.writeString(startupSession);
            return true;
        }
        if (code == ServerConstants.BINDER_TRANSACTION_RUNTIME_LOG ||
            code == ServerConstants.BINDER_TRANSACTION_CLEAR_RUNTIME_LOG) {
            if (!checkCallerManagerPermission("runtimeLog", Binder.getCallingUid(), Binder.getCallingPid())) {
                throw new SecurityException("Only the MonetSU manager can access runtime logs");
            }
            data.enforceInterface(MonetSUApiConstants.BINDER_DESCRIPTOR);
            if (code == ServerConstants.BINDER_TRANSACTION_CLEAR_RUNTIME_LOG) {
                RuntimeLog.clear();
                reply.writeNoException();
                return true;
            }
            boolean enabled = data.readBoolean();
            boolean includeMetadata = data.dataAvail() > 0 && data.readBoolean();
            if (RuntimeLog.setEnabled(enabled) && enabled) {
                RuntimeLog.add("Service active in " + (OsUtils.getUid() == 0 ? "Root" : "ADB") + " mode");
            }
            reply.writeNoException();
            List<RuntimeLog.Entry> entries = RuntimeLog.snapshot();
            List<String> lines = new ArrayList<>(entries.size());
            for (RuntimeLog.Entry entry : entries) lines.add(entry.line);
            reply.writeStringList(lines);
            if (includeMetadata) {
                for (RuntimeLog.Entry entry : entries) {
                    reply.writeLong(entry.timestamp);
                    reply.writeInt(entry.level.ordinal());
                }
            }
            return true;
        }
        if (code == ServerConstants.BINDER_TRANSACTION_getApplications ||
                code == ServerConstants.BINDER_TRANSACTION_GET_INSTALLED_APPLICATIONS) {
            enforceManagerPermission("getApplications");
            data.enforceInterface(MonetSUApiConstants.BINDER_DESCRIPTOR);
            int userId = data.readInt();
            ParcelableListSlice<PackageInfo> result =
                    code == ServerConstants.BINDER_TRANSACTION_getApplications
                            ? getApplications(userId) : getInstalledApplications(userId, data.dataAvail() >= 4 && data.readBoolean());
            reply.writeNoException();
            result.writeToParcel(reply, android.os.Parcelable.PARCELABLE_WRITE_RETURN_VALUE);
            return true;
        }
        return super.onTransact(code, data, reply, flags);
    }

    void sendBinderToClient() {
        for (int userId : UserManagerApis.getUserIdsNoThrow()) {
            sendBinderToClient(this, userId);
        }
    }

    private static void sendBinderToClient(Binder binder, int userId) {
        try {
            for (PackageInfo pi : ClientPackages.read(PackageManager.GET_PERMISSIONS, userId)) {
                if (pi == null || pi.requestedPermissions == null)
                    continue;

                if (ArraysKt.contains(pi.requestedPermissions, PERMISSION)) {
                    sendBinderToUserApp(binder, pi.packageName, userId);
                }
            }
        } catch (Throwable tr) {
            LOGGER.e("exception when call getInstalledPackages", tr);
        }
    }

    void sendBinderToManager() {
        sendBinderToManger(this);
    }

    private static void sendBinderToManger(Binder binder) {
        for (int userId : UserManagerApis.getUserIdsNoThrow()) {
            sendBinderToManger(binder, userId);
        }
    }

    static void sendBinderToManger(Binder binder, int userId) {
        sendBinderToUserApp(binder, MANAGER_APPLICATION_ID, userId);
    }

    static void sendBinderToUserApp(Binder binder, String packageName, int userId) {
        sendBinderToUserApp(binder, packageName, userId, true);
    }

    static void sendBinderToUserApp(Binder binder, String packageName, int userId, boolean retry) {
        try {
            DeviceIdleControllerApis.addPowerSaveTempWhitelistApp(packageName, 30 * 1000, userId,
                    316/* PowerExemptionManager#REASON_SHELL */, "shell");
            LOGGER.v("Add %d:%s to power save temp whitelist for 30s", userId, packageName);
        } catch (Throwable tr) {
            LOGGER.e(tr, "Failed to add %d:%s to power save temp whitelist", userId, packageName);
        }

        if (MANAGER_APPLICATION_ID.equals(packageName)) {
            sendBinderToProvider(binder, packageName, userId, ClientProvider.MONETSU, retry);
            return;
        }
        PackageInfo info = PackageManagerApis.getPackageInfoNoThrow(packageName, PackageManager.GET_PROVIDERS, userId);
        if (!ClientProvider.MONETSU.isDeclaredBy(info)) {
            sendBinderToProvider(binder, packageName, userId, ClientProvider.SHIZUKU, retry);
            return;
        }
        if (ClientProvider.SHIZUKU.isDeclaredBy(info)) {
            sendBinderToProvider(binder, packageName, userId, ClientProvider.SHIZUKU, false);
        }
        sendBinderToProvider(binder, packageName, userId, ClientProvider.MONETSU, retry);
    }

    private static void sendBinderToProvider(Binder binder, String packageName, int userId, ClientProvider endpoint, boolean retry) {
        String name = endpoint.authority(packageName);
        IContentProvider provider = null;

        /*
         When we pass IBinder through binder (and really crossed process), the receive side (here is system_server process)
         will always get a new instance of android.os.BinderProxy.

         In the implementation of getContentProviderExternal and removeContentProviderExternal, received
         IBinder is used as the key of a HashMap. But hashCode() is not implemented by BinderProxy, so
         removeContentProviderExternal will never work.

         Luckily, we can pass null. When token is token, count will be used.
         */
        IBinder token = null;

        try {
            provider = ActivityManagerApis.getContentProviderExternal(name, userId, token, name);
            if (provider == null) {
                LOGGER.e("provider is null %s %d", name, userId);
                return;
            }
            if (!provider.asBinder().pingBinder()) {
                LOGGER.e("provider is dead %s %d", name, userId);

                if (retry) {
                    // For unknown reason, sometimes this could happens
                    // Kill MonetSU app and try again could work
                    ActivityManagerApis.forceStopPackageNoThrow(packageName, userId);
                    LOGGER.e("kill %s in user %d and try again", packageName, userId);
                    Thread.sleep(1000);
                    sendBinderToUserApp(binder, packageName, userId, false);
                }
                return;
            }

            if (!retry) {
                LOGGER.e("retry works");
            }

            Bundle extra = new Bundle();
            extra.putParcelable("moe.shizuku.privileged.api.intent.extra.BINDER", new BinderContainer(binder));

            Bundle reply = IContentProviderUtils.callCompat(provider, null, name, "sendBinder", null, extra);
            if (reply != null) {
                LOGGER.i("send binder to user app %s in user %d", packageName, userId);
            } else {
                LOGGER.w("failed to send binder to user app %s in user %d", packageName, userId);
            }
        } catch (Throwable tr) {
            LOGGER.e(tr, "failed send binder to user app %s in user %d", packageName, userId);
        } finally {
            if (provider != null) {
                try {
                    ActivityManagerApis.removeContentProviderExternal(name, token);
                } catch (Throwable tr) {
                    LOGGER.w(tr, "removeContentProviderExternal");
                }
            }
        }
    }

    // ------ Sui only ------

    @Override
    public void dispatchPackageChanged(Intent intent) throws RemoteException {

    }

    @Override
    public boolean isHidden(int uid) throws RemoteException {
        return false;
    }
}
