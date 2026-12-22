package com.monetcarlos.monetsu.server;

import java.util.LinkedHashMap;

final class AuthorizationDiagnostics {
    private static final int MAX_APPS = 160;
    private final LinkedHashMap<AppKey, Events> recent = new LinkedHashMap<>(32, 0.75f, true);

    private record AppKey(int uid, String packageName) {}

    record Events(long connectedAt, long requestedAt) {
        static final Events NONE = new Events(0, 0);
    }

    synchronized void connected(ClientRecord client) {
        AppKey key = new AppKey(client.uid, client.packageName);
        Events previous = recent.getOrDefault(key, Events.NONE);
        put(key, new Events(System.currentTimeMillis(), previous.requestedAt()));
    }

    synchronized void requested(ClientRecord client) {
        AppKey key = new AppKey(client.uid, client.packageName);
        Events previous = recent.getOrDefault(key, Events.NONE);
        put(key, new Events(previous.connectedAt(), System.currentTimeMillis()));
    }

    synchronized Events events(int uid, String packageName) {
        return recent.getOrDefault(new AppKey(uid, packageName), Events.NONE);
    }

    private void put(AppKey key, Events events) {
        recent.put(key, events);
        if (recent.size() > MAX_APPS) recent.remove(recent.keySet().iterator().next());
    }
}
