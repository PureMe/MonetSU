// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.manager.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.monetcarlos.monetsu.MonetSU
import com.monetcarlos.monetsu.manager.starter.ServiceRecovery
import com.monetcarlos.monetsu.manager.starter.DebuggingPreferences
import com.monetcarlos.monetsu.manager.starter.StartMode
import com.monetcarlos.monetsu.manager.accessibility.AccessibilityWatch

class BootCompleteReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val locked = intent.action == Intent.ACTION_LOCKED_BOOT_COMPLETED
        if (!locked && intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!locked) AccessibilityWatch.startAfterBoot(context)
        val bootMode = BootStartupJob.currentMode(context)
        if (!locked && bootMode == BootMode.OFF) DebuggingPreferences.disableUsbAfterReboot(context)
        if (!ServiceRecovery.automaticAllowed() || MonetSU.pingBinder()) return
        val mode = bootMode.transport() ?: return
        // Keep the previous boot-broadcast behavior for users already starting as Root.
        if (!locked || (bootMode == BootMode.BROADCAST && mode == StartMode.ROOT)) {
            BootStartupJob.schedule(context, bootMode, mode)
        }
    }
}
