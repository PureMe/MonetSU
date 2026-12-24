package com.monetcarlos.monetsu.manager.authorization

import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File

internal enum class CompatibilityPlugin(val packageName: String, private val asset: String, private val marker: String) {
    SHIZUKU("moe.shizuku.privileged.api", "monetsu-shizuku-compat.apk", "com.monetcarlos.monetsu.COMPAT_PLUGIN"),
    DHIZUKU("com.rosan.dhizuku", "monetsu-dhizuku-compat.apk", "com.monetcarlos.monetsu.DHIZUKU_PLUGIN");

    enum class State { ABSENT, INSTALLED, CONFLICT }

    data class PluginStatus(val state: State, val version: String? = null, val versionCode: Long = 0)

    fun status(context: Context): PluginStatus {
        val packages = context.packageManager
        val info = try {
            packages.getPackageInfo(packageName, PackageManager.GET_META_DATA)
        } catch (_: PackageManager.NameNotFoundException) {
            return PluginStatus(State.ABSENT)
        }
        return if (info.applicationInfo?.metaData?.getBoolean(marker) == true &&
            packages.checkSignatures(context.packageName, packageName) == PackageManager.SIGNATURE_MATCH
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
        // Bootstrapping these compatibility packages must not depend on
        // a third-party default installer that itself needs Shizuku/Dhizuku.
        // Keep Android's normal installation confirmation and unknown-source checks.
        @Suppress("DEPRECATION")
        val candidates = listOf(Intent.ACTION_INSTALL_PACKAGE, Intent.ACTION_VIEW)
        for (action in candidates) {
            val intent = Intent(action)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            intent.clipData = ClipData.newRawUri("compatibility plugin", uri)
            val native = context.packageManager.queryIntentActivities(
                intent, PackageManager.MATCH_DEFAULT_ONLY or PackageManager.MATCH_SYSTEM_ONLY
            ).firstOrNull { resolved ->
                val info = resolved.activityInfo
                info != null && info.enabled && info.exported &&
                    info.applicationInfo.enabled && info.packageName != "com.rosan.installer.x.revived"
            }?.activityInfo ?: continue
            return intent.setComponent(ComponentName(native.packageName, native.name))
        }
        error("No system package installer is available")
    }

    @Synchronized
    private fun verifiedArchive(context: Context): Pair<File, PackageInfo> {
        val directory = File(context.cacheDir, "compat-shares").apply { mkdirs() }
        val staged = File.createTempFile("compat-", ".apk", directory)
        try {
            context.assets.open(asset).use { input -> staged.outputStream().use { input.copyTo(it) } }
            val pm = context.packageManager
            val archive = checkNotNull(pm.getPackageArchiveInfo(staged.absolutePath,
                PackageManager.GET_META_DATA or PackageManager.GET_SIGNING_CERTIFICATES))
            val expected = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo?.apkContentsSigners?.toSet()
            check(expected?.isNotEmpty() == true && archive.packageName == packageName &&
                archive.applicationInfo?.metaData?.getBoolean(marker) == true &&
                archive.signingInfo?.apkContentsSigners?.toSet() == expected)
            val apk = File(directory, asset)
            check(staged.renameTo(apk))
            return apk to archive
        } finally {
            staged.delete()
        }
    }

    fun uninstallIntent(context: Context): Intent {
        check(status(context).state == State.INSTALLED)
        return Intent(Intent.ACTION_DELETE, Uri.fromParts("package", packageName, null))
    }
}
