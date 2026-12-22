package com.monetcarlos.monetsu.manager.authorization

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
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

    data class PluginStatus(val state: State, val version: String? = null, val versionCode: Long = 0)

    fun status(context: Context): PluginStatus {
        val packages = context.packageManager
        val info = try {
            packages.getPackageInfo(PACKAGE, PackageManager.GET_META_DATA)
        } catch (_: PackageManager.NameNotFoundException) {
            return PluginStatus(State.ABSENT)
        }
        return if (info.applicationInfo?.metaData?.getBoolean(MARKER) == true &&
            packages.checkSignatures(context.packageName, PACKAGE) == PackageManager.SIGNATURE_MATCH
        ) PluginStatus(State.INSTALLED, info.versionName, info.longVersionCode) else PluginStatus(State.CONFLICT)
    }

    fun bundledVersion(context: Context): Long? =
        runCatching { verifiedArchive(context).second.longVersionCode }.getOrNull()

    fun installIntent(context: Context): Intent {
        val installed = status(context)
        check(installed.state != State.CONFLICT)
        if (!context.packageManager.canRequestPackageInstalls()) {
            return Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", context.packageName, null))
        }
        val (apk, archive) = verifiedArchive(context)
        check(installed.state == State.ABSENT || archive.longVersionCode > installed.versionCode)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.crash-files", apk)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    @Synchronized
    private fun verifiedArchive(context: Context): Pair<File, PackageInfo> {
        val directory = File(context.cacheDir, "compat-shares").apply { mkdirs() }
        val staged = File.createTempFile("compat-", ".apk", directory)
        try {
            context.assets.open(ASSET).use { input -> staged.outputStream().use { input.copyTo(it) } }
            val pm = context.packageManager
            val archive = checkNotNull(pm.getPackageArchiveInfo(staged.absolutePath,
                PackageManager.GET_META_DATA or PackageManager.GET_SIGNING_CERTIFICATES))
            val expected = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo?.apkContentsSigners?.toSet()
            check(expected?.isNotEmpty() == true && archive.packageName == PACKAGE &&
                archive.applicationInfo?.metaData?.getBoolean(MARKER) == true &&
                archive.signingInfo?.apkContentsSigners?.toSet() == expected)
            val apk = File(directory, ASSET)
            check(staged.renameTo(apk))
            return apk to archive
        } finally {
            staged.delete()
        }
    }

    fun uninstallIntent(context: Context): Intent {
        check(status(context).state == State.INSTALLED)
        return Intent(Intent.ACTION_DELETE, Uri.fromParts("package", PACKAGE, null))
    }
}
