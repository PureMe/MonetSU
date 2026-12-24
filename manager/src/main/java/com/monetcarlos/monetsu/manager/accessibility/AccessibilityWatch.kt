package com.monetcarlos.monetsu.manager.accessibility

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AppOpsManager
import android.app.Notification
import android.app.admin.DevicePolicyManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ApplicationInfo
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.UserManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.mutableStateOf
import com.monetcarlos.monetsu.MonetSU
import com.monetcarlos.monetsu.MonetSUApiConstants
import com.monetcarlos.monetsu.server.ServerConstants
import com.monetcarlos.monetsu.manager.AppLanguage
import com.monetcarlos.monetsu.manager.MonetSUSettings
import com.monetcarlos.monetsu.manager.R
import java.security.MessageDigest

/**
 * A "lock" is a user-selected monitoring registration for an already granted
 * service, not a system permission lock. Android owns third-party service
 * binding. Monitoring never writes accessibility settings, including after a
 * crash, force-stop, revoked grant, or package/signing identity change.
 */
internal object AccessibilityWatch {
    private const val ENABLED = "accessibility_watch_enabled"
    private const val BOOT = "accessibility_watch_on_boot"
    private const val LOCKS = "accessibility_watch_locks"
    private val prefs get() = MonetSUSettings.getPreferences()

    fun enabled() = prefs.getBoolean(ENABLED, false)
    fun onBoot() = prefs.getBoolean(BOOT, false)
    fun setEnabled(value: Boolean) = prefs.edit().putBoolean(ENABLED, value).apply()
    fun setOnBoot(value: Boolean) = prefs.edit().putBoolean(BOOT, value).apply()

    private fun rawGrants(context: Context): List<String>? = runCatching {
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(':').filter { it.isNotBlank() }
    }.getOrNull()

    private fun component(token: String) = ComponentName.unflattenFromString(token)?.flattenToString()
    fun granted(context: Context): Set<String>? =
        rawGrants(context)?.mapNotNull(::component)?.toSet()

    fun reported(context: Context): Set<String> {
        val framework = runCatching {
            context.getSystemService(AccessibilityManager::class.java)
                .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .mapNotNull { component(it.id) }.toSet()
        }.getOrDefault(emptySet())
        // Android's public list may omit a bound service with no event
        // subscription. Our own actual connection is independently observable.
        val local = MonetSUAccessibilityService.connection.value
        return if (local == null) framework else framework +
            ComponentName(context, MonetSUAccessibilityService::class.java).flattenToString()
    }

    fun installed(context: Context): Set<String> = runCatching {
        context.getSystemService(AccessibilityManager::class.java).installedAccessibilityServiceList
            .orEmpty().mapNotNull { component(it.id) }.toSet()
    }.getOrDefault(emptySet())

    enum class GrantResult { SUCCESS, MISSING_PERMISSION, RESTRICTED, CHANGED, FAILED }

    private fun directWriteAllowed(context: Context) =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /** Ask the already authorized ADB service to read the real OS policy. */
    private fun systemTargetPolicy(context: Context, uid: Int, target: ComponentName): Boolean? {
        val binder = MonetSU.getBinder() ?: return null
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(MonetSUApiConstants.BINDER_DESCRIPTOR)
            data.writeInt(uid)
            data.writeString(target.packageName)
            // Android 17 checks the concrete AccessibilityServiceInfo rather
            // than the package/uid pair. Older servers ignore trailing data.
            val info = context.getSystemService(AccessibilityManager::class.java)
                .installedAccessibilityServiceList.orEmpty().firstOrNull {
                    component(it.id) == target.flattenToString()
                }
            data.writeTypedObject(info, 0)
            if (!binder.transact(ServerConstants.BINDER_TRANSACTION_ACCESSIBILITY_TARGET_POLICY, data, reply, 0)) null
            else {
                reply.readException()
                when (reply.readInt()) { 1 -> true; 0 -> false; else -> null }
            }
        } catch (_: Exception) {
            null
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    // AppOps MODE_ALLOWED explicitly means unrestricted. On Android 15+
    // MODE_DEFAULT is a deferred ECM decision, not approval. Never change
    // this app-op or attempt to clear a restricted setting ourselves.
    private fun enablePolicyAllows(context: Context, target: ComponentName, app: ApplicationInfo): Boolean =
        runCatching {
            // The framework's own policy verdict covers trusted installers,
            // restricted settings and management policy on modern Android.
            systemTargetPolicy(context, app.uid, target)?.let { return@runCatching it }
            val users = context.getSystemService(UserManager::class.java)
            val system = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            // Built-in accessibility services are exempt from DPM's permitted
            // service list. For third-party services, fail closed if another
            // admin/profile could impose a policy we cannot publicly query.
            if (!system && (!users.isSystemUser || users.userProfiles.size != 1 ||
                    context.getSystemService(DevicePolicyManager::class.java).activeAdmins.orEmpty().isNotEmpty())) {
                return@runCatching false
            }
            if (Build.VERSION.SDK_INT >= 33) {
                val ops = context.getSystemService(AppOpsManager::class.java)
                ops.unsafeCheckOpRawNoThrow("android:access_restricted_settings", app.uid, target.packageName) ==
                    AppOpsManager.MODE_ALLOWED
            } else true
        }.getOrDefault(false)

    /** Only called by a confirmed, explicit switch action in the manager UI. */
    @Synchronized
    fun changeGrant(context: Context, target: ComponentName, enable: Boolean, expectedIdentity: String?): GrantResult {
        if (!directWriteAllowed(context)) return GrantResult.MISSING_PERMISSION
        if (context.getSystemService(UserManager::class.java).hasUserRestriction("no_config_accessibility")) {
            return GrantResult.RESTRICTED
        }
        val key = target.flattenToString()
        val raw = rawGrants(context) ?: return GrantResult.FAILED
        val contains = raw.any { component(it) == key }
        if (expectedIdentity == null || fingerprint(context, key) != expectedIdentity) return GrantResult.CHANGED
        val info = runCatching { context.packageManager.getServiceInfo(target, 0) }.getOrNull()
            ?: return GrantResult.CHANGED
        if (key !in installed(context) || info.permission != Manifest.permission.BIND_ACCESSIBILITY_SERVICE) {
            return GrantResult.CHANGED
        }
        if (enable) {
            if (contains) return GrantResult.SUCCESS
            if (!enablePolicyAllows(context, target, info.applicationInfo)) return GrantResult.RESTRICTED
        } else {
            // Disabling clears monitoring registration before the write.
            unlock(key)
            if (!contains) return GrantResult.SUCCESS
        }
        // Preserve other setting tokens (including unknown ones), and
        // recheck identity after policy query before writing.
        if (fingerprint(context, key) != expectedIdentity) return GrantResult.CHANGED
        val next = if (enable) raw + key else raw.filterNot { component(it) == key }
        val updated = runCatching {
            Settings.Secure.putString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                next.joinToString(":")) && (granted(context)?.contains(key) == enable)
        }.getOrDefault(false)
        return if (updated) GrantResult.SUCCESS else GrantResult.FAILED
    }

    fun fingerprint(context: Context, key: String): String? = runCatching {
        val component = ComponentName.unflattenFromString(key) ?: return@runCatching null
        val info = context.packageManager.getPackageInfo(component.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val signers = info.signingInfo?.apkContentsSigners.orEmpty()
        if (signers.isEmpty()) return@runCatching null
        val certificates = signers.map {
            MessageDigest.getInstance("SHA-256").digest(it.toByteArray())
                .joinToString("") { byte -> "%02x".format(byte.toInt() and 255) }
        }.sorted().joinToString(",")
        "${info.firstInstallTime}:$certificates"
    }.getOrNull()

    private fun records(): Map<String, String> =
        prefs.getStringSet(LOCKS, emptySet()).orEmpty().mapNotNull { entry ->
            val key = entry.substringBefore('|')
            val identity = entry.substringAfter('|', "")
            if (identity.isBlank() || component(key) != key) null else key to identity
        }.toMap()

    private fun store(records: Map<String, String>) =
        prefs.edit().putStringSet(LOCKS, records.entries.mapTo(mutableSetOf()) { "${it.key}|${it.value}" }).commit()

    @Synchronized
    fun unlock(key: String): Boolean = store(records() - key)

    @Synchronized
    fun lock(context: Context, key: String): Boolean {
        if (granted(context)?.contains(key) != true || key !in installed(context)) return false
        val identity = fingerprint(context, key) ?: return false
        return store(records() + (key to identity))
    }

    /** Fail closed. A disappearance, changed identity, or unknown grant can never be re-enabled. */
    @Synchronized
    fun verifiedLocks(context: Context): Set<String> {
        val allowed = granted(context) ?: return emptySet()
        val present = installed(context)
        val original = records()
        val valid = original.filter { (key, identity) ->
            key in allowed && key in present && fingerprint(context, key) == identity
        }
        if (valid != original && !store(valid)) return emptySet()
        return valid.keys
    }

    fun canNotify(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(AccessibilityWatchService.CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun syncFromForeground(context: Context): Boolean {
        val eligible = enabled() && canNotify(context) &&
            context.getSystemService(UserManager::class.java).isUserUnlocked
        if (!eligible) {
            context.stopService(Intent(context, AccessibilityWatchService::class.java))
            return false
        }
        if (AccessibilityWatchService.running.value) return true
        return runCatching { context.startForegroundService(Intent(context, AccessibilityWatchService::class.java)) }
            .isSuccess
    }

    fun startAfterBoot(context: Context) {
        if (onBoot() && enabled()) syncFromForeground(context)
    }
}

class AccessibilityWatchService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val callback = Runnable { inspect() }
    private val observer = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) { inspect() }
    }
    private val access by lazy { getSystemService(AccessibilityManager::class.java) }
    private val stateListener by lazy {
        AccessibilityManager.AccessibilityServicesStateChangeListener { inspect() }
    }
    private var lastNotice: Pair<Int, Int>? = null

    override fun onCreate() {
        super.onCreate()
        runCatching {
            contentResolver.registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), false, observer)
            contentResolver.registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.ACCESSIBILITY_ENABLED), false, observer)
        }
        if (Build.VERSION.SDK_INT >= 33) access.addAccessibilityServicesStateChangeListener(mainExecutor, stateListener)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            AccessibilityWatch.setEnabled(false)
            running.value = false
            stopSelf()
            return START_NOT_STICKY
        }
        if (!AccessibilityWatch.enabled() || !AccessibilityWatch.canNotify(this) ||
            !getSystemService(UserManager::class.java).isUserUnlocked) {
            stopSelf()
            return START_NOT_STICKY
        }
        // Establish the visible stop control before polling or package checks.
        if (!runCatching { startForeground(ID, notification(0, 0)) }.isSuccess) {
            stopSelf()
            return START_NOT_STICKY
        }
        running.value = true
        inspect()
        return START_STICKY
    }

    private fun inspect() {
        handler.removeCallbacks(callback)
        if (!running.value) return
        if (!AccessibilityWatch.enabled() || !AccessibilityWatch.canNotify(this)) {
            running.value = false
            stopSelf()
            return
        }
        val locked = AccessibilityWatch.verifiedLocks(this)
        val missing = if (locked.isEmpty()) 0 else (locked - AccessibilityWatch.reported(this)).size
        val counts = locked.size to missing
        if (counts != lastNotice) {
            lastNotice = counts
            runCatching { getSystemService(NotificationManager::class.java).notify(ID, notification(counts.first, counts.second)) }
        }
        // The framework performs any permitted rebind. An unavailable granted
        // service is reported via the notification; no toggle-off/on workaround.
        handler.postDelayed(callback, 15_000)
    }

    private fun notification(total: Int, missing: Int): Notification {
        val ctx = AppLanguage.localizedContext(this)
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL,
            ctx.getString(R.string.ms_access_watch), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        val stop = PendingIntent.getService(this, 1, Intent(this, AccessibilityWatchService::class.java)
            .setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open = PendingIntent.getActivity(this, 2, Intent(this, AccessibilityManagerActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_system_icon)
            .setContentTitle(ctx.getString(R.string.ms_access_watch))
            .setContentText(if (total == 0) ctx.getString(R.string.ms_access_watch_waiting)
                else ctx.getString(R.string.ms_access_watch_counts, total, missing))
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, ctx.getString(R.string.ms_access_watch_stop), stop).build())
            .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PRIVATE).build()
    }

    override fun onDestroy() {
        running.value = false
        handler.removeCallbacks(callback)
        runCatching { contentResolver.unregisterContentObserver(observer) }
        if (Build.VERSION.SDK_INT >= 33) access.removeAccessibilityServicesStateChangeListener(stateListener)
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        internal const val CHANNEL = "monetsu_accessibility_watch"
        private const val ID = 0x4d535b
        private const val ACTION_STOP = "com.monetcarlos.monetsu.action.ACCESSIBILITY_WATCH_STOP"
        internal val running = mutableStateOf(false)
    }
}
