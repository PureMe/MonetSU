package com.monetcarlos.monetsu;

interface IOfflineStarter {
    const String PROVIDER_METHOD = "receiveOfflineStarter";
    const String EXTRA_BINDER = "offlineStarter";

    boolean startMonetSU();
    oneway void disable();
    void watchService(IBinder service);
}
