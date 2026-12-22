package com.monetcarlos.monetsu.manager

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import java.util.UUID
import kotlin.math.roundToInt

internal enum class LauncherIconStyle(
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
    private val alias: String,
) {
    SYSTEM(R.string.ms_follow_system, R.drawable.ic_launcher, "LauncherSystem"),
    LIGHT(R.string.ms_light, R.drawable.ic_launcher_light, "LauncherLight"),
    DARK(R.string.ms_dark, R.drawable.ic_launcher_dark, "LauncherDark"),
    CUSTOM(R.string.ms_app_icon_custom, R.drawable.ic_launcher, "LauncherSystem");

    fun component(context: Context) = ComponentName(context, "${MainActivity::class.java.packageName}.$alias")
}

internal object LauncherIcons {
    const val STYLE_KEY = "launcher_icon_style"
    private const val SHORTCUT_ID = "monetsu_custom_icon"
    const val PENDING_PIN = "pending_launcher_icon_pin"
    private const val PIN_TOKEN = "pin_token"
    private val prefs get() = MonetSUSettings.getPreferences()
    private val builtIn = listOf(LauncherIconStyle.SYSTEM, LauncherIconStyle.LIGHT, LauncherIconStyle.DARK)

    enum class PhotoResult { UPDATED, REQUESTED, UNAVAILABLE }

    fun current(): LauncherIconStyle = LauncherIconStyle.entries.firstOrNull {
        it.name == prefs.getString(STYLE_KEY, null)
    } ?: LauncherIconStyle.SYSTEM

    fun setBuiltIn(context: Context, style: LauncherIconStyle) {
        require(style in builtIn)
        val packages = context.packageManager
        val enabled = style.component(context)
        val updates = builtIn.map { it.component(context) }.associateWith { component ->
            if (component == enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        if (Build.VERSION.SDK_INT >= 33) {
            packages.setComponentEnabledSettings(updates.map { (component, state) ->
                PackageManager.ComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
            })
        } else {
            packages.setComponentEnabledSetting(enabled, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            updates.filterKeys { it != enabled }.forEach { (component, state) ->
                packages.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
            }
        }
        saveStyle(style)
        val manager = context.getSystemService(ShortcutManager::class.java)
        if (manager.pinnedShortcuts.any { it.id == SHORTCUT_ID }) {
            manager.updateShortcuts(listOf(shortcut(context, Icon.createWithResource(context, style.icon))))
        }
    }

    fun canCustomize(context: Context): Boolean {
        val manager = context.getSystemService(ShortcutManager::class.java)
        return manager.isRequestPinShortcutSupported || hasPinnedIcon(context)
    }

    fun hasPinnedIcon(context: Context): Boolean =
        context.getSystemService(ShortcutManager::class.java).pinnedShortcuts.any { it.id == SHORTCUT_ID }

    fun hasPendingPin(): Boolean = prefs.contains(PENDING_PIN)

    fun readPhoto(context: Context, uri: Uri): Bitmap {
        val decoded = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val width = info.size.width
            val height = info.size.height
            require(width > 0 && height > 0)
            val scale = minOf(1f, 768f / maxOf(width, height))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSize((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
        }
        val side = minOf(decoded.width, decoded.height)
        val square = Bitmap.createBitmap(decoded, (decoded.width - side) / 2, (decoded.height - side) / 2, side, side)
        return Bitmap.createScaledBitmap(square, 192, 192, true)
    }

    fun applyPhoto(context: Context, bitmap: Bitmap): PhotoResult {
        val manager = context.getSystemService(ShortcutManager::class.java)
        val info = shortcut(context, Icon.createWithBitmap(bitmap))
        if (hasPinnedIcon(context)) {
            if (!manager.updateShortcuts(listOf(info))) return PhotoResult.UNAVAILABLE
            saveStyle(LauncherIconStyle.CUSTOM)
            return PhotoResult.UPDATED
        }
        if (!manager.isRequestPinShortcutSupported) return PhotoResult.UNAVAILABLE
        val token = UUID.randomUUID().toString()
        val callback = Intent(context, LauncherIconPinnedReceiver::class.java).putExtra(PIN_TOKEN, token)
        val pending = PendingIntent.getBroadcast(context, 0, callback,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        prefs.edit().putString(PENDING_PIN, token).apply()
        var requested = false
        try {
            requested = manager.requestPinShortcut(info, pending.intentSender)
            return if (requested) PhotoResult.REQUESTED else PhotoResult.UNAVAILABLE
        } finally {
            if (!requested) prefs.edit().remove(PENDING_PIN).apply()
        }
    }

    fun confirmPin(intent: Intent) {
        val pending = prefs.getString(PENDING_PIN, null)
        if (pending != null && pending == intent.getStringExtra(PIN_TOKEN)) saveStyle(LauncherIconStyle.CUSTOM)
    }

    private fun saveStyle(style: LauncherIconStyle) {
        prefs.edit().putString(STYLE_KEY, style.name).remove(PENDING_PIN).apply()
    }

    private fun shortcut(context: Context, icon: Icon): ShortcutInfo =
        ShortcutInfo.Builder(context, SHORTCUT_ID)
            .setShortLabel(context.getString(R.string.app_name))
            .setIcon(icon)
            .setIntent(Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW))
            .build()
}

class LauncherIconPinnedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        LauncherIcons.confirmPin(intent)
    }
}
