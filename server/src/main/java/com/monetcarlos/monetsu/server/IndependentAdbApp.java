package com.monetcarlos.monetsu.server;

import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.SystemClock;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.util.Base64;
import android.util.Log;

import com.monetcarlos.monetsu.common.util.OsUtils;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.TimeUnit;

import rikka.hidden.compat.PackageManagerApis;

public enum IndependentAdbApp {
    SCENE("com.omarea.vtools", "1Lzh6hJQTq0YJ3opQ0FBUK+y1JitNm7cZV9R+nZFEfM="),
    BREVENT("me.piebridge.brevent", "t6s4+jjILvPLKLH5BEwDYHlKvxCbyyzpforZOdc2vR8=");

    public enum Result { STARTED, NEEDS_ADB, NOT_INSTALLED, UNSUPPORTED, FAILED }

    static final File NULL = new File("/dev/null");
    public final String packageName;
    private final byte[] publisher;

    IndependentAdbApp(String packageName, String certificate) {
        this.packageName = packageName;
        this.publisher = Base64.decode(certificate, Base64.DEFAULT);
    }

    public static IndependentAdbApp forPackage(String packageName) {
        for (IndependentAdbApp app : values()) {
            if (app.packageName.equals(packageName)) return app;
        }
        return null;
    }

    public boolean isPublisher(PackageInfo info) {
        if (info == null || !packageName.equals(info.packageName) || info.signingInfo == null) return false;
        Signature[] signers = info.signingInfo.getApkContentsSigners();
        if (signers == null || signers.length != 1) return false;
        try {
            return MessageDigest.isEqual(publisher,
                    MessageDigest.getInstance("SHA-256").digest(signers[0].toByteArray()));
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    synchronized Result start(int userId) {
        if (OsUtils.getUid() != 2000) return Result.NEEDS_ADB;
        if (userId != 0) return Result.UNSUPPORTED;
        PackageInfo info = PackageManagerApis.getPackageInfoNoThrow(
                packageName, PackageManager.GET_SIGNING_CERTIFICATES, userId);
        if (info == null || info.applicationInfo == null) return Result.NOT_INSTALLED;
        try {
            if (isRunning()) return Result.STARTED;
            if (!isPublisher(info) && !(this == SCENE && SceneAdbStarter.isVerifiedTestBuild(info))) {
                return Result.UNSUPPORTED;
            }
            return switch (this) {
                case SCENE -> SceneAdbStarter.start(info.applicationInfo);
                case BREVENT -> BreventAdbStarter.start(info.applicationInfo);
            };
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.FAILED;
        } catch (Exception e) {
            Log.w("IndependentAdbApp", "Could not start " + packageName, e);
            return Result.FAILED;
        }
    }

    Boolean runningStatus(int userId) {
        if (userId != 0) return null;
        try {
            return isRunning();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            Log.w("IndependentAdbApp", "Could not check " + packageName, e);
            return null;
        }
    }

    synchronized boolean stop(int userId) {
        if (userId != 0) return false;
        try {
            switch (this) {
                case SCENE -> SceneAdbStarter.stop();
                case BREVENT -> {
                    PackageInfo info = PackageManagerApis.getPackageInfoNoThrow(packageName, 0, userId);
                    BreventAdbStarter.stop(info == null ? null : info.applicationInfo);
                }
            }
            long deadline = SystemClock.elapsedRealtime() + 2500;
            while (isRunning()) {
                if (SystemClock.elapsedRealtime() >= deadline) return false;
                Thread.sleep(100);
            }
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception e) {
            Log.w("IndependentAdbApp", "Could not stop " + packageName, e);
            return false;
        }
    }

    private boolean isRunning() throws Exception {
        return switch (this) {
            case SCENE -> SceneAdbStarter.isRunning();
            case BREVENT -> BreventAdbStarter.isRunning();
        };
    }

    static boolean hasShellProcess(String name, String... executables) throws Exception {
        return checkShellProcesses(name, false, executables);
    }

    static void stopShellProcesses(String name, String... executables) throws Exception {
        checkShellProcesses(name, true, executables);
    }

    private static boolean checkShellProcesses(String name, boolean stop, String... executables) throws Exception {
        Process process = new ProcessBuilder("/system/bin/pidof", name).redirectError(NULL).start();
        try {
            if (!process.waitFor(2, TimeUnit.SECONDS)) throw new IOException("Process lookup timed out");
            if (process.exitValue() == 1) return false;
            if (process.exitValue() != 0) throw new IOException("Process lookup failed");
            String output;
            try (var reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                output = reader.readLine();
            }
            if (output == null) return false;
            for (String pid : output.trim().split("\\s+")) {
                if (!pid.matches("[0-9]+")) continue;
                String proc = "/proc/" + pid;
                try {
                    if (Os.stat(proc).st_uid != 2000) continue;
                    String executable = Os.readlink(proc + "/exe");
                    for (String path : executables) {
                        if (path.equals(executable) || (path + " (deleted)").equals(executable)) {
                            if (!stop) return true;
                            Os.kill(Integer.parseInt(pid), OsConstants.SIGTERM);
                            break;
                        }
                    }
                } catch (ErrnoException e) {
                    if (e.errno != OsConstants.ENOENT && e.errno != OsConstants.ESRCH) throw e;
                }
            }
            return false;
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }

    static void ensurePrivateDirectory(Path directory) throws Exception {
        if (!Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) {
            Files.createDirectory(directory, PosixFilePermissions.asFileAttribute(
                    PosixFilePermissions.fromString("rwx------")));
        }
        var stat = Os.lstat(directory.toString());
        if (!OsConstants.S_ISDIR(stat.st_mode) || stat.st_uid != OsUtils.getUid()
                || (stat.st_mode & 0777) != 0700) {
            throw new IOException("Unsafe ADB working directory");
        }
    }
}
