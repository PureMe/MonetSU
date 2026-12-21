// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.manager.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.monetcarlos.monetsu.manager.shell.ShellBinderRequestHandler

class MonetSUReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if ("com.monetcarlos.monetsu.intent.action.REQUEST_BINDER" == intent.action) {
            ShellBinderRequestHandler.handleRequest(context, intent)
        }
    }
}
