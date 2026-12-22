package com.monetcarlos.monetsu.manager.authorization

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File

internal object ShizukuCompat {
    private const val PACKAGE = "moe.shizuku.privileged.api"
    private const val ASSET = "monetsu-shizuku-compat.apk"
    private const val MARKER = "com.monetcarlos.monetsu.COMPAT_PLUGIN"

    enum class State { ABSENT, INSTALLED, CONFLICT }

    fun state(context: Context): State {
        val packages = context.packageManager
        val info = try {
            packages.getApplicationInfo(PACKAGE, PackageManager.GET_META_DATA)
        } catch (_: PackageManager.NameNotFoundException) {
            return State.ABSENT
        }
        return if (info.metaData?.getBoolean(MARKER) == true &&
            packages.checkSignatures(context.packageName, PACKAGE) == PackageManager.SIGNATURE_MATCH
        ) State.INSTALLED else State.CONFLICT
    }

    fun isBundled(context: Context): Boolean =
        runCatching { context.assets.open(ASSET).use { true } }.getOrDefault(false)

    fun installIntent(context: Context): Intent {
        check(state(context) == State.ABSENT)
        if (!context.packageManager.canRequestPackageInstalls()) {
            return Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", context.packageName, null))
        }
        val dir = File(context.cacheDir, "compat-shares").apply { mkdirs() }
        val apk = File(dir, ASSET)
        context.assets.open(ASSET).use { input -> apk.outputStream().use { input.copyTo(it) } }
        val pm = context.packageManager
        val archive = pm.getPackageArchiveInfo(apk.absolutePath,
            PackageManager.GET_META_DATA or PackageManager.GET_SIGNING_CERTIFICATES)
        val expected = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            .signingInfo?.apkContentsSigners?.toSet()
        check(expected?.isNotEmpty() == true && archive?.packageName == PACKAGE &&
            archive.applicationInfo?.metaData?.getBoolean(MARKER) == true &&
            archive.signingInfo?.apkContentsSigners?.toSet() == expected)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.crash-files", apk)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    fun uninstallIntent(context: Context): Intent {
        check(state(context) == State.INSTALLED)
        return Intent(Intent.ACTION_DELETE, Uri.fromParts("package", PACKAGE, null))
    }
}
