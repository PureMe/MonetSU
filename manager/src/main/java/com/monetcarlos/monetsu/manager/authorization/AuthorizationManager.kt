// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.manager.authorization

import android.content.pm.PackageInfo
import android.os.IBinder
import android.os.Parcel
import com.monetcarlos.monetsu.server.ServerConstants
import rikka.parcelablelist.ParcelableListSlice
import com.monetcarlos.monetsu.MonetSU
import moe.shizuku.server.IShizukuService

internal enum class AppPermission {
    NONE, SESSION, PERMANENT;

    val granted get() = this != NONE
}

object AuthorizationManager {

    private const val FLAG_ALLOWED = 1 shl 1
    private const val FLAG_DENIED = 1 shl 2
    private const val MASK_PERMISSION = FLAG_ALLOWED or FLAG_DENIED

    private fun getApplications(userId: Int): List<PackageInfo> {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken("moe.shizuku.server.IShizukuService")
            data.writeInt(userId)
            try {
                MonetSU.getBinder()!!.transact(ServerConstants.BINDER_TRANSACTION_getApplications, data, reply, 0)
            } catch (e: Throwable) {
                throw RuntimeException(e)
            }
            reply.readException()
            @Suppress("UNCHECKED_CAST")
            (ParcelableListSlice.CREATOR.createFromParcel(reply) as ParcelableListSlice<PackageInfo>).list!!
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    fun getPackages() = getApplications(-1)

    internal fun status(uid: Int): AppPermission {
        val flags = MonetSU.getFlagsForUid(uid, MASK_PERMISSION or ServerConstants.FLAG_SESSION_ALLOWED)
        return when {
            flags and FLAG_ALLOWED != 0 -> AppPermission.PERMANENT
            flags and ServerConstants.FLAG_SESSION_ALLOWED != 0 -> AppPermission.SESSION
            else -> AppPermission.NONE
        }
    }

    fun setGranted(uid: Int, allowed: Boolean) {
        MonetSU.updateFlagsForUid(uid, MASK_PERMISSION, if (allowed) FLAG_ALLOWED else 0)
    }

    internal fun revokeSelected(binder: IBinder, selection: Map<Int, Set<String>>): Int {
        if (MonetSU.getBinder() != binder || !binder.isBinderAlive) return 0
        val installed = getPackages().groupBy({ it.applicationInfo?.uid }, { it.packageName })
        val service = IShizukuService.Stub.asInterface(binder)
        return selection.count { (uid, selectedPackages) ->
            val sameApps = installed[uid]?.toSet() == selectedPackages
            sameApps && MonetSU.getBinder() == binder && binder.isBinderAlive && runCatching {
                service.updateFlagsForUid(uid, MASK_PERMISSION, 0)
            }.isSuccess
        }
    }
}
