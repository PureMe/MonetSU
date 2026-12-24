package com.monetcarlos.monetsu.manager.starter

import android.os.IBinder
import com.monetcarlos.monetsu.IOfflineStarter
import com.monetcarlos.monetsu.manager.MonetSUSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal object OfflineAccess {
    private const val ENABLED = "offline_start_enabled"
    private val prefs get() = MonetSUSettings.getPreferences()
    private val starter = MutableStateFlow<IOfflineStarter?>(null)
    val connection = starter.asStateFlow()
    private var death: IBinder.DeathRecipient? = null

    fun isEnabled() = prefs.getBoolean(ENABLED, true)

    @Synchronized
    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(ENABLED, enabled).apply()
        if (!enabled) {
            val current = starter.value
            clear()
            runCatching { current?.disable() }
        }
    }

    @Synchronized
    fun receive(binder: IBinder): Boolean {
        if (!isEnabled()) return false
        if (starter.value?.asBinder() == binder) return true
        clear()
        val listener = IBinder.DeathRecipient { disconnected(binder) }
        binder.linkToDeath(listener, 0)
        death = listener
        starter.value = IOfflineStarter.Stub.asInterface(binder)
        return true
    }

    /** A prepared, still-live starter is scoped to this boot and signed manager. */
    fun canStart(): Boolean = isEnabled() && starter.value?.asBinder()?.isBinderAlive == true

    fun start(): Boolean = canStart() && starter.value?.startMonetSU() == true

    fun watchService(service: IBinder?): Boolean {
        val current = starter.value ?: return false
        return runCatching { current.watchService(service) }.isSuccess
    }

    @Synchronized
    private fun disconnected(binder: IBinder) {
        if (starter.value?.asBinder() == binder) clear()
    }

    private fun clear() {
        val previous = starter.value
        starter.value = null
        val listener = death
        death = null
        if (listener != null) runCatching { previous?.asBinder()?.unlinkToDeath(listener, 0) }
    }
}
