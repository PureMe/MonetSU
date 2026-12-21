package com.monetcarlos.monetsu.server;

import android.content.IContentProvider;
import android.content.pm.ApplicationInfo;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;
import android.os.RemoteException;
import android.os.SystemClock;
import android.util.Log;

import com.monetcarlos.monetsu.IOfflineStarter;
import com.monetcarlos.monetsu.server.api.IContentProviderUtils;

import java.io.File;
import java.nio.channels.FileChannel;
import java.nio.file.LinkOption;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.TimeUnit;

import rikka.hidden.compat.ActivityManagerApis;
import rikka.hidden.compat.PackageManagerApis;
import rikka.hidden.compat.adapter.ProcessObserverAdapter;

/** A shell process created by a paired wireless startup. Only the same manager UID may use it. */
public final class OfflineStarter extends IOfflineStarter.Stub {
    private static final String TAG = "MonetSUOfflineStarter";
    private static final String PACKAGE = ServerConstants.MANAGER_APPLICATION_ID;
    private static final long[] RESTART_DELAYS = {5000L, 15000L, 30000L};
    private final int user;
    private final int managerUid;
    private final String apk;
    private final Handler handler = new Handler(Looper.myLooper());
    private final Runnable publish = this::publish;
    private boolean disabled;
    private IBinder watchedService;
    private IBinder.DeathRecipient serviceDeath;
    private final Runnable recover = this::recoverService;
    private long serviceConnectedAt;
    private int recoveryAttempts;

    private OfflineStarter(int user, ApplicationInfo manager) {
        this.user = user;
        managerUid = manager.uid;
        apk = manager.sourceDir;
    }

    public static void main(String[] args) throws Exception {
        if (Process.myUid() != 2000 || args.length != 2) return;
        int user = Integer.parseInt(args[0]);
        ApplicationInfo manager = PackageManagerApis.getApplicationInfoNoThrow(PACKAGE, 0, user);
        if (manager == null || !args[1].equals(manager.sourceDir)) return;
        File lockFile = new File("/data/local/tmp", "monetsu-offline-" + user + ".lock");
        try (var channel = FileChannel.open(lockFile.toPath(), StandardOpenOption.CREATE,
                StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
             var lock = channel.tryLock()) {
            if (lock == null) return;
            Looper.prepareMainLooper();
            OfflineStarter starter = new OfflineStarter(user, manager);
            ApkChangedObservers.start(manager.sourceDir, () -> System.exit(0));
            ActivityManagerApis.registerProcessObserver(new ProcessObserverAdapter() {
                @Override
                public void onForegroundActivitiesChanged(int pid, int uid, boolean foreground) {
                    if (uid == starter.managerUid && foreground) {
                        starter.handler.removeCallbacks(starter.publish);
                        starter.handler.post(starter.publish);
                    }
                }
            });
            starter.handler.post(starter.publish);
            Looper.loop();
        }
    }

    private ApplicationInfo currentManager() {
        ApplicationInfo info = PackageManagerApis.getApplicationInfoNoThrow(PACKAGE, 0, user);
        return info != null && info.uid == managerUid && apk.equals(info.sourceDir) ? info : null;
    }

    private void enforceManager() {
        if (Binder.getCallingUid() != managerUid) {
            throw new SecurityException("Only the original MonetSU manager may use this starter");
        }
    }

    @Override
    public synchronized boolean startMonetSU() {
        enforceManager();
        if (disabled) return false;
        long identity = Binder.clearCallingIdentity();
        try {
            return launchService();
        } finally {
            Binder.restoreCallingIdentity(identity);
        }
    }

    private boolean launchService() {
        ApplicationInfo manager = currentManager();
        if (manager == null || (manager.flags & ApplicationInfo.FLAG_STOPPED) != 0) return false;
        try {
            String executable = new File(manager.nativeLibraryDir, "libmonetsu.so").getPath();
            java.lang.Process launch = new ProcessBuilder(executable, "--apk=" + apk, "--if-stopped")
                    .redirectOutput(new File("/dev/null"))
                    .redirectErrorStream(true)
                    .start();
            if (launch.waitFor(5, TimeUnit.SECONDS)) return launch.exitValue() == 0;
            launch.destroyForcibly();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (Exception exception) {
            Log.w(TAG, "Unable to start MonetSU", exception);
        }
        return false;
    }

    @Override
    public synchronized void watchService(IBinder service) throws RemoteException {
        enforceManager();
        if (disabled) return;
        if (service == null) {
            clearWatch();
            recoveryAttempts = 0;
        } else if (service != watchedService) {
            if (!com.monetcarlos.monetsu.MonetSUApiConstants.BINDER_DESCRIPTOR.equals(service.getInterfaceDescriptor())) {
                throw new IllegalArgumentException("Unexpected service binder");
            }
            clearWatch();
            IBinder.DeathRecipient death = () -> handler.post(() -> serviceDied(service));
            service.linkToDeath(death, 0);
            watchedService = service;
            serviceDeath = death;
            serviceConnectedAt = SystemClock.elapsedRealtime();
        }
    }

    private void clearWatch() {
        handler.removeCallbacks(recover);
        if (watchedService != null && serviceDeath != null) {
            try {
                watchedService.unlinkToDeath(serviceDeath, 0);
            } catch (java.util.NoSuchElementException ignored) {
                // The Binder may already be dead.
            }
        }
        watchedService = null;
        serviceDeath = null;
    }

    private synchronized void serviceDied(IBinder service) {
        if (disabled || service != watchedService) return;
        if (SystemClock.elapsedRealtime() - serviceConnectedAt >= 60_000L) recoveryAttempts = 0;
        if (recoveryAttempts < RESTART_DELAYS.length) {
            handler.postDelayed(recover, RESTART_DELAYS[recoveryAttempts]);
        }
    }

    private void recoverService() {
        synchronized (this) {
            ApplicationInfo manager = currentManager();
            if (disabled || manager == null || (manager.flags & ApplicationInfo.FLAG_STOPPED) != 0 ||
                    watchedService == null || watchedService.isBinderAlive() ||
                    recoveryAttempts >= RESTART_DELAYS.length) return;
            recoveryAttempts++;
            boolean started = launchService();
            if (started) handler.post(this::publish);
            if (recoveryAttempts < RESTART_DELAYS.length) {
                handler.postDelayed(recover, RESTART_DELAYS[recoveryAttempts]);
            }
        }
    }

    @Override
    public synchronized void disable() {
        enforceManager();
        disabled = true;
        clearWatch();
        handler.post(() -> System.exit(0));
    }

    private void publish() {
        if (currentManager() == null) System.exit(0);
        final String authority = PACKAGE + ".monetsu";
        IContentProvider provider = null;
        try {
            provider = ActivityManagerApis.getContentProviderExternal(authority, user, null, authority);
            if (provider == null) return;
            Bundle extras = new Bundle();
            extras.putBinder(EXTRA_BINDER, this);
            Bundle reply = IContentProviderUtils.callCompat(provider, null, authority, PROVIDER_METHOD, null, extras);
            if (reply != null && !reply.getBoolean(EXTRA_BINDER)) {
                handler.post(() -> System.exit(0));
            }
        } catch (Exception exception) {
            Log.w(TAG, "Unable to deliver offline starter", exception);
        } finally {
            if (provider != null) {
                try {
                    ActivityManagerApis.removeContentProviderExternal(authority, null);
                } catch (Exception exception) {
                    Log.w(TAG, "Unable to release manager provider", exception);
                }
            }
        }
    }
}
