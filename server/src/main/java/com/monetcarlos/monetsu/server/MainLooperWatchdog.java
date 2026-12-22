package com.monetcarlos.monetsu.server;

import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;

/** Exits the unhealthy service so the opted-in offline starter can recover it. */
final class MainLooperWatchdog {
    private static final long POLL_INTERVAL_MS = 5_000L;
    private static final long TIMEOUT_MS = 45_000L;

    private final Handler main;
    private Thread worker;

    MainLooperWatchdog(Handler main) {
        this.main = main;
    }

    synchronized void setEnabled(boolean enabled) {
        if (enabled && worker == null) {
            worker = new Thread(this::monitor, "MonetSU main looper watchdog");
            worker.setDaemon(true);
            worker.start();
        } else if (!enabled && worker != null) {
            worker.interrupt();
            worker = null;
        }
    }

    private void monitor() {
        final Thread monitoringThread = Thread.currentThread();
        try {
            while (!monitoringThread.isInterrupted()) {
                final long start = SystemClock.uptimeMillis();
                final java.util.concurrent.atomic.AtomicBoolean responded = new java.util.concurrent.atomic.AtomicBoolean();
                final Runnable heartbeat = () -> responded.set(true);
                main.post(heartbeat);
                try {
                    do {
                        Thread.sleep(POLL_INTERVAL_MS);
                        if (responded.get()) break;
                    } while (SystemClock.uptimeMillis() - start < TIMEOUT_MS);
                    synchronized (this) {
                        if (worker == monitoringThread && !responded.get()) {
                            Log.e("MonetSU", "Service main looper did not respond, requesting recovery");
                            android.os.Process.killProcess(android.os.Process.myPid());
                            return;
                        }
                    }
                } finally {
                    main.removeCallbacks(heartbeat);
                }
            }
        } catch (InterruptedException ignored) {
            monitoringThread.interrupt();
        }
    }
}
