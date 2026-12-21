package com.monetcarlos.monetsu.manager.adb

import com.monetcarlos.monetsu.manager.MonetSUSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal object PairingStatus {
    enum class Phase { READY, SEARCHING, CODE_FOUND, CONNECTING, PAIRED, FAILED }

    private const val PAIRED_KEY = "wireless_pairing_confirmed"
    private val current = MutableStateFlow(
        if (MonetSUSettings.getPreferences().getBoolean(PAIRED_KEY, false)) Phase.PAIRED
        else Phase.READY
    )
    val phase = current.asStateFlow()

    fun update(next: Phase) {
        current.value = next
    }

    fun confirm() {
        MonetSUSettings.getPreferences().edit().putBoolean(PAIRED_KEY, true).apply()
        update(Phase.PAIRED)
    }

    fun requirePairing() {
        MonetSUSettings.getPreferences().edit().remove(PAIRED_KEY).apply()
        if (current.value == Phase.PAIRED) update(Phase.READY)
    }

    fun finishSearch() {
        if (current.value in setOf(Phase.SEARCHING, Phase.CODE_FOUND, Phase.CONNECTING)) {
            update(
                if (MonetSUSettings.getPreferences().getBoolean(PAIRED_KEY, false)) Phase.PAIRED
                else Phase.READY
            )
        }
    }
}
