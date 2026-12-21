// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.manager.authorization

import android.content.pm.PackageInfo
import android.os.IBinder
import android.os.Parcel
import com.monetcarlos.monetsu.server.ServerConstants
import rikka.parcelablelist.ParcelableListSlice
import com.monetcarlos.monetsu.MonetSU
import com.monetcarlos.monetsu.MonetSUApiConstants
import moe.shizuku.server.IShizukuService

internal enum class AppPermission {
    NONE, SESSION, PERMANENT;

    val granted get() = this != NONE
}

internal class AppInventoryUnavailable : IllegalStateException()

object AuthorizationManager {

    private const val FLAG_ALLOWED = 1 shl 1
    private const val FLAG_DENIED = 1 shl 2
    private const val MASK_PERMISSION = FLAG_ALLOWED or FLAG_DENIED

    private fun readPackages(
        transaction: Int,
        binder: IBinder = checkNotNull(MonetSU.getBinder()) { "MonetSU is disconnected" }
    ): List<PackageInfo>? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(MonetSUApiConstants.BINDER_DESCRIPTOR)
            data.writeInt(-1)
            if (!binder.transact(transaction, data, reply, 0)) return null
            reply.readException()
            @Suppress("UNCHECKED_CAST")
            (ParcelableListSlice.CREATOR.createFromParcel(reply) as ParcelableListSlice<PackageInfo>).list.orEmpty()
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    fun getPackages(): List<PackageInfo> =
        checkNotNull(readPackages(ServerConstants.BINDER_TRANSACTION_getApplications))

    internal fun getInstalledPackages(): List<PackageInfo> =
        readPackages(ServerConstants.BINDER_TRANSACTION_GET_INSTALLED_APPLICATIONS)
            ?: throw AppInventoryUnavailable()

    internal fun status(uid: Int): AppPermission {
        val flags = MonetSU.getFlagsForUid(uid, MASK_PERMISSION or ServerConstants.FLAG_SESSION_ALLOWED)
        return when {
            flags and FLAG_ALLOWED != 0 -> AppPermission.PERMANENT
            flags and ServerConstants.FLAG_SESSION_ALLOWED != 0 -> AppPermission.SESSION
            else -> AppPermission.NONE
        }
    }

    internal fun setGranted(binder: IBinder, uid: Int, packageName: String, allowed: Boolean): Boolean {
        check(MonetSU.getBinder() == binder && binder.isBinderAlive)
        val compatible = checkNotNull(readPackages(ServerConstants.BINDER_TRANSACTION_getApplications, binder))
        if (compatible.none { it.packageName == packageName && it.applicationInfo?.uid == uid }) return false
        check(MonetSU.getBinder() == binder && binder.isBinderAlive)
        IShizukuService.Stub.asInterface(binder)
            .updateFlagsForUid(uid, MASK_PERMISSION, if (allowed) FLAG_ALLOWED else 0)
        return true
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
