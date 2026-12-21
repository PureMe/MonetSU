package com.monetcarlos.monetsu.manager.diagnostics

import android.os.Parcel
import com.monetcarlos.monetsu.MonetSU
import com.monetcarlos.monetsu.MonetSUApiConstants
import com.monetcarlos.monetsu.RuntimeLog
import com.monetcarlos.monetsu.manager.MonetSUSettings
import com.monetcarlos.monetsu.server.ServerConstants

internal object Diagnostics {
    private const val ENABLED = "runtime_logging_enabled"

    fun isLoggingEnabled(): Boolean =
        MonetSUSettings.getPreferences().getBoolean(ENABLED, true)

    fun initialize() {
        RuntimeLog.setEnabled(isLoggingEnabled())
        RuntimeLog.add("Manager process started")
    }

    fun setLoggingEnabled(enabled: Boolean) {
        MonetSUSettings.getPreferences().edit().putBoolean(ENABLED, enabled).apply()
        RuntimeLog.setEnabled(enabled)
        if (enabled) RuntimeLog.add("Runtime logging enabled")
    }

    /** Runs off the UI thread. Null also covers a service from before this feature. */
    fun readServiceLog(): List<String>? {
        val service = MonetSU.getBinder() ?: return null
        val request = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            request.writeInterfaceToken(MonetSUApiConstants.BINDER_DESCRIPTOR)
            request.writeBoolean(isLoggingEnabled())
            if (!service.transact(ServerConstants.BINDER_TRANSACTION_RUNTIME_LOG, request, reply, 0)) {
                null
            } else {
                reply.readException()
                reply.createStringArrayList()
            }
        } catch (_: Exception) {
            null
        } finally {
            reply.recycle()
            request.recycle()
        }
    }
}
