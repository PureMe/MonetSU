package com.monetcarlos.monetsu.server;

import android.content.pm.IPackageManager;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.ServiceManager;
import android.util.Log;
import java.util.List;
import rikka.hidden.compat.PackageManagerApis;

/** Lists packages for both initial Binder delivery and the manager's client list. */
final class ClientPackages {
    private ClientPackages() {}

    @SuppressWarnings("unchecked")
    static List<PackageInfo> read(long flags, int user) {
        if (Build.VERSION.SDK_INT > 36) {
            // API 37 changes the return type. Resolve by parameters instead of binding
            // the old ParceledListSlice return descriptor into the call site.
            try {
                IPackageManager pm = IPackageManager.Stub.asInterface(ServiceManager.getService("package"));
                Object slice = IPackageManager.class.getMethod("getInstalledPackages", long.class, int.class)
                        .invoke(pm, flags, user);
                if (slice != null) {
                    Object list = slice.getClass().getMethod("getList").invoke(slice);
                    if (list instanceof List) return (List<PackageInfo>) list;
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                Log.w("MonetSU", "Cannot read package list for user " + user, e);
            }
        }
        return PackageManagerApis.getInstalledPackagesNoThrow(flags, user);
    }
}
