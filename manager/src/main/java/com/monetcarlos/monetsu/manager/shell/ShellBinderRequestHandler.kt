// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.manager.shell

import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.Parcel
import com.monetcarlos.monetsu.manager.utils.Logger.LOGGER
import com.monetcarlos.monetsu.MonetSU

object ShellBinderRequestHandler {

    fun handleRequest(context: Context, intent: Intent): Boolean {
        if (intent.action != "com.monetcarlos.monetsu.intent.action.REQUEST_BINDER") {
            return false
        }

        val binder = intent.getBundleExtra("data")?.getBinder("binder") ?: return false
        val monetBinder = MonetSU.getBinder()
        if (monetBinder == null) {
            LOGGER.w("Binder not received or MonetSU service not running")
        }

        val data = Parcel.obtain()
        return try {
            data.writeStrongBinder(monetBinder)
            data.writeString(context.applicationInfo.sourceDir)
            binder.transact(1, data, null, IBinder.FLAG_ONEWAY)
            true
        } catch (e: Throwable) {
            e.printStackTrace()
            false
        } finally {
            data.recycle()
        }
    }
}
