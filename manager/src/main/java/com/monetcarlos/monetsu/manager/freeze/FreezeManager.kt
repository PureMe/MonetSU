package com.monetcarlos.monetsu.manager.freeze

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.Parcel
import com.monetcarlos.monetsu.MonetSU
import com.monetcarlos.monetsu.MonetSUApiConstants
import com.monetcarlos.monetsu.server.ServerConstants
import rikka.parcelablelist.ParcelableListSlice

internal data class FreezeApp(
    val name: String,
    val info: ApplicationInfo,
    val installedAt: Long,
    val enabledState: Int,
    val selectable: Boolean,
) {
    val pkg get() = info.packageName
    val system get() = info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
    val frozen get() = enabledState == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
    val preferenceKey get() = "${info.uid}/$pkg/$installedAt"
}

internal class FreezeServiceOutdated : IllegalStateException()

internal object FreezeManager {
    fun list(context: Context, binder: IBinder): List<FreezeApp> =
        request(binder, ServerConstants.BINDER_TRANSACTION_FREEZE_APPS, {}, { reply ->
            @Suppress("UNCHECKED_CAST")
            val apps = (ParcelableListSlice.CREATOR.createFromParcel(reply) as ParcelableListSlice<PackageInfo>).list.orEmpty()
            val states = checkNotNull(reply.createIntArray())
            val available = checkNotNull(reply.createIntArray())
            check(states.size == apps.size && available.size == apps.size)
            apps.mapIndexedNotNull { index, app ->
                val info = app.applicationInfo ?: return@mapIndexedNotNull null
                val name = runCatching { info.loadLabel(context.packageManager).toString() }.getOrDefault(info.packageName)
                FreezeApp(name, info, app.firstInstallTime, states[index], available[index] != 0)
            }.sortedBy { it.name.lowercase() }
        })

    @Synchronized
    fun change(context: Context, binder: IBinder, apps: List<FreezeApp>, freeze: Boolean): Int {
        val previous = context.createDeviceProtectedStorageContext()
            .getSharedPreferences("frozen_app_states", Context.MODE_PRIVATE)
        return apps.distinctBy { it.pkg }.count { app ->
            if (!app.selectable || app.frozen == freeze || !binder.isBinderAlive || MonetSU.getBinder() != binder) {
                return@count false
            }
            if (freeze && !previous.edit().putInt(app.preferenceKey, app.enabledState).commit()) return@count false
            val restore = previous.getInt(app.preferenceKey, PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            val changed = runCatching {
                request(binder, ServerConstants.BINDER_TRANSACTION_SET_APP_FROZEN, { data ->
                    data.writeString(app.pkg)
                    data.writeInt(app.info.uid)
                    data.writeLong(app.installedAt)
                    data.writeBoolean(freeze)
                    data.writeInt(app.enabledState)
                    data.writeInt(restore)
                }, Parcel::readBoolean)
            }.getOrDefault(false)
            if (changed && !freeze) previous.edit().remove(app.preferenceKey).apply()
            changed
        }
    }

    private fun <T> request(binder: IBinder, transaction: Int, write: (Parcel) -> Unit, read: (Parcel) -> T): T {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(MonetSUApiConstants.BINDER_DESCRIPTOR)
            write(data)
            if (!binder.transact(transaction, data, reply, 0)) throw FreezeServiceOutdated()
            reply.readException()
            read(reply)
        } finally {
            reply.recycle()
            data.recycle()
        }
    }
}
