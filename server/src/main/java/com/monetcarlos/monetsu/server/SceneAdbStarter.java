package com.monetcarlos.monetsu.server;

import android.content.pm.PackageInfo;
import android.os.Build;
import android.util.Base64;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipFile;

import static com.monetcarlos.monetsu.server.IndependentAdbApp.NULL;
import static com.monetcarlos.monetsu.server.IndependentAdbApp.Result;

final class SceneAdbStarter {
    private static final Path WORK = Path.of("/data/local/tmp/monetsu-scene");
    private static final Path DAEMON = WORK.resolve("scene-daemon");
    private static final String SCENE_DAEMON = "/data/local/tmp/scene-daemon";
    // This test-signed Scene 9.4.18 Alpha build was checked on the Xiaomi 18 Pro.
    private static final long VERIFIED_TEST_VERSION = 920260901L;
    private static final byte[] VERIFIED_TEST_APK = Base64.decode(
            "/BamS4/QQcBB0vWOxg8iqZuySeCJmUoO9t2E2udVZeI=", Base64.DEFAULT);
    // Scene N1 2026.12 Alpha7 optimizes raw/daemon to res/VN and ships without the binder library.
    private static final long NEXT_ALPHA7_VERSION = 920261220L;
    private static final byte[] NEXT_ALPHA7_APK = Base64.decode(
            "peUvGhOGqnpMU7wBfVFrNKJ5/PsgIyDaZk1QoiorNYs=", Base64.DEFAULT);
    private static final Set<String> SKIP_APPLETS = Set.of(
            "sh", "busybox", "shell", "swapon", "swapoff", "mkswap");

    private SceneAdbStarter() {}

    static boolean isVerifiedTestBuild(PackageInfo info) throws IOException, NoSuchAlgorithmException {
        return matchesApk(info, VERIFIED_TEST_VERSION, VERIFIED_TEST_APK);
    }

    private static boolean matchesApk(PackageInfo info, long version, byte[] expectedDigest)
            throws IOException, NoSuchAlgorithmException {
        if (info.getLongVersionCode() != version) return false;
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (var input = Files.newInputStream(Path.of(info.applicationInfo.sourceDir))) {
            byte[] buffer = new byte[64 * 1024];
            int length;
            while ((length = input.read(buffer)) != -1) {
                digest.update(buffer, 0, length);
            }
        }
        return MessageDigest.isEqual(expectedDigest, digest.digest());
    }

    static boolean isRunning() throws Exception {
        return IndependentAdbApp.hasShellProcess("scene-daemon", DAEMON.toString(), SCENE_DAEMON);
    }

    static void stop() throws Exception {
        IndependentAdbApp.stopShellProcesses("scene-daemon", DAEMON.toString(), SCENE_DAEMON);
    }

    static Result start(PackageInfo info) throws Exception {
        if (!Arrays.asList(Build.SUPPORTED_64_BIT_ABIS).contains("arm64-v8a")) return Result.UNSUPPORTED;
        try (ZipFile apk = new ZipFile(info.applicationInfo.sourceDir)) {
            int binderVersion = Build.VERSION.SDK_INT >= 35 ? 15
                    : Build.VERSION.SDK_INT >= 34 ? 14 : Build.VERSION.SDK_INT >= 33 ? 13 : 12;
            var daemonAsset = apk.getEntry("res/raw/daemon");
            var busyboxAsset = apk.getEntry("assets/toolkit/busybox");
            var binderAsset = apk.getEntry("assets/toolkit/binder" + binderVersion + ".so");
            if (busyboxAsset == null) return Result.UNSUPPORTED;
            if (daemonAsset == null && matchesApk(info, NEXT_ALPHA7_VERSION, NEXT_ALPHA7_APK)) {
                daemonAsset = apk.getEntry("res/VN");
            } else if (binderAsset == null) {
                return Result.UNSUPPORTED;
            }
            if (daemonAsset == null) return Result.UNSUPPORTED;

            IndependentAdbApp.ensurePrivateDirectory(WORK);
            Path toolkit = WORK.resolve("toolkit");
            IndependentAdbApp.ensurePrivateDirectory(toolkit);
            Path busybox = toolkit.resolve("busybox");
            unpack(apk, daemonAsset, DAEMON, "rwx------");
            unpack(apk, busyboxAsset, busybox, "rwx------");
            Path binder = WORK.resolve("binder.so");
            if (binderAsset == null) {
                Files.deleteIfExists(binder);
            } else {
                unpack(apk, binderAsset, binder, "rw-------");
            }
            linkApplets(busybox, toolkit);

            ProcessBuilder launcher = new ProcessBuilder(DAEMON.toString()).directory(WORK.toFile())
                    .redirectInput(NULL).redirectOutput(NULL).redirectError(NULL);
            launcher.environment().put("PATH", "/system/bin:/system/xbin:" + toolkit);
            launcher.environment().put("LD_LIBRARY_PATH", WORK.toString());
            Process process = launcher.start();
            return !process.waitFor(700, TimeUnit.MILLISECONDS) || isRunning()
                    ? Result.STARTED : Result.FAILED;
        }
    }

    private static void unpack(ZipFile archive, java.util.zip.ZipEntry entry, Path target, String mode)
            throws java.io.IOException {
        Path temporary = Files.createTempFile(target.getParent(), "asset", ".tmp");
        try {
            try (var stream = archive.getInputStream(entry)) {
                Files.copy(stream, temporary, StandardCopyOption.REPLACE_EXISTING);
            }
            Files.setPosixFilePermissions(temporary, PosixFilePermissions.fromString(mode));
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static void linkApplets(Path busybox, Path toolkit) throws Exception {
        Process process = new ProcessBuilder(busybox.toString(), "--list").redirectError(NULL).start();
        try (var output = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String applet;
            while ((applet = output.readLine()) != null) {
                if (!applet.matches("[A-Za-z0-9_+][A-Za-z0-9_.+-]*") || SKIP_APPLETS.contains(applet)) continue;
                linkApplet(toolkit, applet);
            }
            if (!process.waitFor(2, TimeUnit.SECONDS) || process.exitValue() != 0) {
                throw new java.io.IOException("Could not list Scene toolkit commands");
            }
            linkApplet(toolkit, "busybox_1_30_1");
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }

    private static void linkApplet(Path toolkit, String applet) throws java.io.IOException {
        Path link = toolkit.resolve(applet);
        Files.deleteIfExists(link);
        Files.createSymbolicLink(link, Path.of("busybox"));
    }
}
