package com.monetcarlos.monetsu.server;

import static android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT;
import static android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER;
import static android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED;

import android.content.ComponentName;
import android.content.pm.ApplicationInfo;
import android.content.pm.IPackageManager;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Parcel;
import android.os.Process;
import android.os.ServiceManager;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

import rikka.hidden.compat.PackageManagerApis;
import rikka.parcelablelist.ParcelableListSlice;

final class AppFreeze {
    private static final Set<String> PROTECTED = Set.of(
            ServerConstants.MANAGER_APPLICATION_ID, "moe.shizuku.privileged.api",
            "com.android.settings", "com.android.systemui",
            "com.android.packageinstaller", "com.google.android.packageinstaller",
            "com.android.permissioncontroller", "com.google.android.permissioncontroller");

    private AppFreeze() {}

    static void writeApps(Parcel reply, int userId) throws ReflectiveOperationException {
        IPackageManager pm = packageManager();
        Set<String> homes = homePackages(pm);
        var readState = IPackageManager.class.getMethod("getApplicationEnabledSetting", String.class, int.class);
        ArrayList<PackageInfo> apps = new ArrayList<>();
        ArrayList<Integer> states = new ArrayList<>();
        ArrayList<Integer> selectable = new ArrayList<>();
        for (PackageInfo app : ClientPackages.read(PackageManager.GET_SERVICES, userId)) {
            ApplicationInfo info = app.applicationInfo;
            if (info == null) continue;
            int state;
            try {
                state = (int) readState.invoke(pm, app.packageName, userId);
            } catch (ReflectiveOperationException | RuntimeException error) {
                // The package may have been removed since enumeration.
                continue;
            }
            boolean available = !isProtected(app, homes) && (state == COMPONENT_ENABLED_STATE_DISABLED_USER ||
                    info.enabled && (state == COMPONENT_ENABLED_STATE_DEFAULT || state == COMPONENT_ENABLED_STATE_ENABLED));
            app.services = null;
            apps.add(app);
            states.add(state);
            selectable.add(available ? 1 : 0);
        }
        reply.writeNoException();
        new ParcelableListSlice<>(apps).writeToParcel(reply, 0);
        reply.writeIntArray(states.stream().mapToInt(Integer::intValue).toArray());
        reply.writeIntArray(selectable.stream().mapToInt(Integer::intValue).toArray());
    }

    static synchronized boolean change(int userId, String name, int uid, long installedAt,
                                       boolean freeze, int expectedState, int restoreState) {
        if (name == null) return false;
        try {
            IPackageManager pm = packageManager();
            PackageInfo app = PackageManagerApis.getPackageInfoNoThrow(name, PackageManager.GET_SERVICES, userId);
            if (app == null || app.applicationInfo == null || app.applicationInfo.uid != uid ||
                    app.firstInstallTime != installedAt || isProtected(app, homePackages(pm))) return false;

            var readState = IPackageManager.class.getMethod("getApplicationEnabledSetting", String.class, int.class);
            int state = (int) readState.invoke(pm, name, userId);
            int target;
            if (freeze) {
                if (state != expectedState || !app.applicationInfo.enabled) return false;
                if (state != COMPONENT_ENABLED_STATE_DEFAULT && state != COMPONENT_ENABLED_STATE_ENABLED) return false;
                target = COMPONENT_ENABLED_STATE_DISABLED_USER;
            } else {
                if (state != COMPONENT_ENABLED_STATE_DISABLED_USER) return false;
                if (restoreState != COMPONENT_ENABLED_STATE_DEFAULT && restoreState != COMPONENT_ENABLED_STATE_ENABLED) return false;
                target = restoreState;
            }
            IPackageManager.class.getMethod("setApplicationEnabledSetting",
                    String.class, int.class, int.class, int.class, String.class)
                    .invoke(pm, name, target, 0, userId, Process.myUid() == 0 ? "root" : "com.android.shell");
            return (int) readState.invoke(pm, name, userId) == target;
        } catch (ReflectiveOperationException | RuntimeException error) {
            return false;
        }
    }

    private static IPackageManager packageManager() {
        return IPackageManager.Stub.asInterface(ServiceManager.getService("package"));
    }

    private static Set<String> homePackages(IPackageManager pm) throws ReflectiveOperationException {
        ArrayList<ResolveInfo> homes = new ArrayList<>();
        ComponentName current = (ComponentName) IPackageManager.class.getMethod("getHomeActivities", java.util.List.class)
                .invoke(pm, homes);
        Set<String> packages = new HashSet<>(PROTECTED);
        if (current != null) packages.add(current.getPackageName());
        for (ResolveInfo home : homes) {
            if (home.activityInfo != null) packages.add(home.activityInfo.packageName);
        }
        return packages;
    }

    private static boolean isProtected(PackageInfo app, Set<String> packages) {
        ApplicationInfo info = app.applicationInfo;
        if (packages.contains(app.packageName) || info.uid % 100_000 < Process.FIRST_APPLICATION_UID ||
                (info.flags & ApplicationInfo.FLAG_PERSISTENT) != 0) return true;
        if (app.services != null) {
            for (var service : app.services) {
                if ("android.permission.BIND_INPUT_METHOD".equals(service.permission)) return true;
            }
        }
        return false;
    }
}
