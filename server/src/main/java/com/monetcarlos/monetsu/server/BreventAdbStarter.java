package com.monetcarlos.monetsu.server;

import android.content.pm.ApplicationInfo;
import android.os.SystemClock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;

import static com.monetcarlos.monetsu.server.IndependentAdbApp.NULL;
import static com.monetcarlos.monetsu.server.IndependentAdbApp.Result;

final class BreventAdbStarter {
    private static final Path WORK = Path.of("/data/local/tmp/monetsu-brevent");
    private static final Path DAEMON = WORK.resolve("brevent");
    private static final String[] SERVER_EXECUTABLES = {"/system/bin/app_process64", "/system/bin/app_process32"};

    private BreventAdbStarter() {}

    static boolean isRunning() throws Exception {
        return IndependentAdbApp.hasShellProcess("brevent_server", SERVER_EXECUTABLES);
    }

    static void stop(ApplicationInfo info) throws Exception {
        if (info != null && info.nativeLibraryDir != null) {
            IndependentAdbApp.stopShellProcesses("brevent_daemon", Path.of(info.nativeLibraryDir, "libbrevent.so").toString());
        }
        // Terminate the loader before the server so it cannot restart the server.
        IndependentAdbApp.stopShellProcesses("brevent_daemon", DAEMON.toString(), "/data/local/tmp/brevent");
        IndependentAdbApp.stopShellProcesses("brevent_server", SERVER_EXECUTABLES);
    }

    static Result start(ApplicationInfo info) throws Exception {
        if (info.nativeLibraryDir == null) return Result.UNSUPPORTED;
        Path loader = Path.of(info.nativeLibraryDir, "libbrevent.so");
        if (!Files.isRegularFile(loader)) return Result.UNSUPPORTED;

        // Brevent's ADB bootstrap selects this packaged loader. Stage it directly in a private directory.
        IndependentAdbApp.ensurePrivateDirectory(WORK);
        Path temporary = Files.createTempFile(WORK, "loader", ".tmp");
        try {
            Files.copy(loader, temporary, StandardCopyOption.REPLACE_EXISTING);
            Files.setPosixFilePermissions(temporary, PosixFilePermissions.fromString("rwx------"));
            Files.move(temporary, DAEMON, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
        new ProcessBuilder(DAEMON.toString()).directory(WORK.toFile())
                .redirectInput(NULL).redirectOutput(NULL).redirectError(NULL).start();
        long deadline = SystemClock.elapsedRealtime() + 3500;
        do {
            if (isRunning()) return Result.STARTED;
            Thread.sleep(150);
        } while (SystemClock.elapsedRealtime() < deadline);
        return Result.FAILED;
    }
}
