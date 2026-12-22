package com.monetcarlos.monetsu.manager.starter

import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import com.monetcarlos.monetsu.MonetSU
import com.monetcarlos.monetsu.manager.MonetSUSettings
import com.monetcarlos.monetsu.manager.application
import com.monetcarlos.monetsu.manager.diagnostics.StartupJournal
import com.monetcarlos.monetsu.manager.diagnostics.StartupJournal.Event
import com.monetcarlos.monetsu.manager.receiver.BootStartupJob
import com.monetcarlos.monetsu.manager.utils.UserHandleCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Observes only the MonetSU service, and only while this manager process is alive. */
internal object ServiceRecovery {
    private const val ENABLED = "recover_on_disconnect"
    private const val GUARD_ENABLED = "guard_service_process"
    private const val PAUSED_BOOT = "service_manually_stopped_on_boot"
    private const val HEALTHY_MS = 60_000L
    private val delays = longArrayOf(2_000, 6_000, 15_000)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs get() = MonetSUSettings.getPreferences()

    private var current: IBinder? = null
    private var mode: StartMode? = null
    private var connectedAt = 0L
    private var attempts = 0
    private var recovery: Job? = null
    @Volatile private var manualStarts = 0
    private var guardArmed = false

    fun initialize() {
        if (UserHandleCompat.myUserId() != 0) return
        MonetSU.addBinderReceivedListenerSticky(::connected)
        MonetSU.addBinderDeadListener(::disconnected)
        scope.launch { OfflineAccess.connection.collect { updateGuard() } }
    }

    fun bootNumber() = Settings.Global.getInt(application.contentResolver, Settings.Global.BOOT_COUNT, 0)

    fun isEnabled() = prefs.getBoolean(ENABLED, true)
    fun isGuardEnabled() = prefs.getBoolean(GUARD_ENABLED, false)

    fun setGuardEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(GUARD_ENABLED, enabled).apply()
        if (enabled) updateGuard() else clearGuard()
    }

    private fun clearGuard() {
        OfflineAccess.watchService(null)
        guardArmed = false
    }

    private fun updateGuard() {
        if (OfflineAccess.connection.value == null) {
            guardArmed = false
            return
        }
        val binder = current ?: return
        if (!isGuardEnabled() || mode != StartMode.WIRELESS || manualStarts != 0 || !automaticAllowed()) {
            clearGuard()
            return
        }
        guardArmed = OfflineAccess.watchService(binder)
    }

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(ENABLED, enabled).apply()
        if (!enabled) recovery?.cancel()
    }

    fun automaticAllowed() =
        UserHandleCompat.myUserId() == 0 && prefs.getInt(PAUSED_BOOT, -1) != bootNumber()

    fun pauseForStop() {
        prefs.edit().putInt(PAUSED_BOOT, bootNumber()).apply()
        recovery?.cancel()
        clearGuard()
        BootStartupJob.cancel(application)
        StartupJournal.record(Event.STOP)
    }

    suspend fun runManual(replaceRunning: Boolean, action: suspend () -> Unit) {
        // Only an intentional restart needs to disarm the guard around the old binder.
        if (replaceRunning) {
            manualStarts++
            clearGuard()
        }
        try {
            action()
            prefs.edit().remove(PAUSED_BOOT).apply()
            attempts = 0
            connectedAt = SystemClock.elapsedRealtime()
        } finally {
            if (replaceRunning) manualStarts--
            updateGuard()
        }
    }

    private fun connected() {
        val binder = MonetSU.getBinder() ?: return
        if (current == binder) return
        val activeMode = StartMode.connected() ?: return
        current = binder
        mode = activeMode
        connectedAt = SystemClock.elapsedRealtime()
        MonetSUSettings.setLastLaunchMode(activeMode.preference)
        updateGuard()
    }

    private fun disconnected() {
        if (MonetSU.pingBinder() || current == null) return
        current = null
        val previousMode = mode ?: return
        if (guardArmed && isGuardEnabled() && OfflineAccess.connection.value != null) {
            guardArmed = false
            return
        }
        if (!isEnabled() || !automaticAllowed() || manualStarts != 0 || recovery?.isActive == true) return
        if (SystemClock.elapsedRealtime() - connectedAt >= HEALTHY_MS) attempts = 0

        recovery = scope.launch {
            while (attempts < delays.size) {
                StartupJournal.record(Event.RETRY, "RECOVERY / ${previousMode.name} / ${attempts + 1}/${delays.size}")
                delay(delays[attempts])
                if (!isEnabled() || !automaticAllowed() || MonetSU.pingBinder()) return@launch
                attempts++
                try {
                    ServiceStartup.start(previousMode, StartSource.RECOVERY, allowed = {
                        isEnabled() && automaticAllowed()
                    })
                    if (MonetSU.pingBinder()) return@launch
                } catch (error: StartException) {
                    if (!error.reason.retryable) {
                        StartupJournal.record(Event.RECOVERY_DONE, error.reason.name)
                        return@launch
                    }
                }
            }
            StartupJournal.record(Event.RECOVERY_DONE)
        }
    }
}
