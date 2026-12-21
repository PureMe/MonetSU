// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.manager.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.monetcarlos.monetsu.MonetSU
import com.monetcarlos.monetsu.manager.starter.ServiceRecovery
import com.monetcarlos.monetsu.manager.starter.StartMode

class BootCompleteReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val locked = intent.action == Intent.ACTION_LOCKED_BOOT_COMPLETED
        if (!locked && intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!ServiceRecovery.automaticAllowed() || MonetSU.pingBinder()) return
        val mode = StartMode.last() ?: return
        // Wireless starts can wait for Wi-Fi after the first unlock; Root does not need networking.
        if (!locked || mode == StartMode.ROOT) BootStartupJob.schedule(context, mode)
    }
}
