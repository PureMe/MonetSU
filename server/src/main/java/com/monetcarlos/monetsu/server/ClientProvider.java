package com.monetcarlos.monetsu.server;

import android.content.pm.PackageInfo;
import android.content.pm.ProviderInfo;

public enum ClientProvider {
    MONETSU(".monetsu"),
    SHIZUKU(".shizuku");

    private static final String BINDER_PERMISSION = "android.permission.INTERACT_ACROSS_USERS_FULL";
    private final String suffix;

    ClientProvider(String suffix) {
        this.suffix = suffix;
    }

    String authority(String packageName) {
        return packageName + suffix;
    }

    public boolean isDeclaredBy(PackageInfo info) {
        if (info == null || info.providers == null) return false;
        String authority = authority(info.packageName);
        for (ProviderInfo provider : info.providers) {
            if (provider.enabled && provider.exported && authority.equals(provider.authority)
                    && BINDER_PERMISSION.equals(provider.readPermission)
                    && BINDER_PERMISSION.equals(provider.writePermission)) {
                return true;
            }
        }
        return false;
    }
}
