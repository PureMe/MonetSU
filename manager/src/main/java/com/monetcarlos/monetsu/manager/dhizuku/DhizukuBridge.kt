package com.monetcarlos.monetsu.manager.dhizuku

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import androidx.annotation.Keep
import com.monetcarlos.monetsu.manager.MonetSUSettings
import java.util.concurrent.ConcurrentHashMap

@Keep
class MonetSUDeviceAdminReceiver : DeviceAdminReceiver() {
    override fun onDisabled(context: Context, intent: android.content.Intent) {
        super.onDisabled(context, intent)
        MonetSUSettings.initialize(context)
        DhizukuBridge.setEnabled(false)
    }
}

internal object DhizukuBridge {
    const val ACTION = "com.monetcarlos.monetsu.action.REQUEST_DHIZUKU_PERMISSION"
    const val PACKAGE = "com.rosan.dhizuku"
    private const val ENABLED = "dhizuku_bridge_enabled"
    private const val PERMISSION = "$PACKAGE.permission.API"
    private val clients = ConcurrentHashMap<Int, Client>()
    private val grants = ConcurrentHashMap.newKeySet<Client>()
    internal data class Client(val uid: Int, val packageName: String, val installed: Long)

    fun admin(context: Context) = ComponentName(context, MonetSUDeviceAdminReceiver::class.java)

    fun ownsProfile(context: Context): Boolean {
        val policy = context.getSystemService(DevicePolicyManager::class.java)
        return (policy.isDeviceOwnerApp(context.packageName) || policy.isProfileOwnerApp(context.packageName)) &&
            policy.isAdminActive(admin(context))
    }

    fun enabled() = MonetSUSettings.getPreferences().getBoolean(ENABLED, false)

    fun setEnabled(enabled: Boolean) {
        if (!enabled) {
            clients.clear()
            grants.clear()
        }
        MonetSUSettings.getPreferences().edit().putBoolean(ENABLED, enabled).apply()
    }

    fun active(context: Context) = enabled() && ownsProfile(context)

    private fun identity(context: Context, uid: Int): Client? {
        val pm = context.packageManager
        val pkg = pm.getPackagesForUid(uid)?.singleOrNull() ?: return null
        return try {
            val info = pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS)
            if (info.applicationInfo?.uid != uid || pkg == context.packageName ||
                info.requestedPermissions?.any { it == PERMISSION || it == "${PERMISSION}_V2" } != true) return null
            Client(uid, pkg, info.firstInstallTime)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    fun register(context: Context, uid: Int, callingPackage: String, callback: IBinder): Client? {
        if (!active(context)) return null
        val client = identity(context, uid)?.takeIf { it.packageName == callingPackage } ?: return null
        val previous = clients.put(uid, client)
        if (previous != null && previous != client) grants.remove(previous)
        try {
            callback.linkToDeath({
                // Grants remain available for the current MonetSU manager session.
                // Reinstalling a package changes the identity checked on each call.
                if (identity(context, uid) != client) {
                    clients.remove(uid, client)
                    grants.remove(client)
                }
            }, 0)
        } catch (_: android.os.RemoteException) {
            return null
        }
        return client
    }

    fun requested(context: Context, uid: Int): Client? =
        if (active(context)) clients[uid]?.takeIf { it == identity(context, uid) } else null

    fun authorized(context: Context, client: Client): Boolean = requested(context, client.uid) == client && client in grants

    fun authorize(context: Context, client: Client): Boolean =
        requested(context, client.uid) == client && (grants.add(client) || client in grants)
}

class DhizukuOwnerProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val context = requireNotNull(context)
        val calling = callingPackage ?: return null
        val callback = extras?.getBinder("client") ?: return null
        val uid = Binder.getCallingUid()
        val client = when (method) {
            "client" -> DhizukuBridge.register(context, uid, calling, callback)
            "compat_client" -> {
                if (calling != DhizukuBridge.PACKAGE ||
                    context.packageManager.checkSignatures(context.packageName, calling) != PackageManager.SIGNATURE_MATCH
                ) return null
                val caller = extras.getString("caller_package") ?: return null
                DhizukuBridge.register(context, extras.getInt("caller_uid", -1), caller, callback)
            }
            else -> null
        } ?: return null
        return Bundle().apply { putBinder("dhizuku_binder", DhizukuBinder(context, client)) }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?,
        order: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?): Int = 0
}

// Protocol identifiers follow the published Dhizuku API contract. The remote
// transaction endpoint dispatches only these package-management calls to Android.
private class DhizukuBinder(
    private val context: Context,
    private val client: DhizukuBridge.Client,
) : Binder() {
    init { attachInterface(null, CLIENT_DESCRIPTOR) }

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code == INTERFACE_TRANSACTION) return super.onTransact(code, data, reply, flags)
        if (reply == null || getCallingUid() != client.uid) return false
        return when (code) {
            FIRST_CALL_TRANSACTION, FIRST_CALL_TRANSACTION + 1, FIRST_CALL_TRANSACTION + 2 -> {
                data.enforceInterface(CLIENT_DESCRIPTOR)
                reply.writeNoException()
                when (code) {
                    FIRST_CALL_TRANSACTION -> reply.writeInt(1)
                    FIRST_CALL_TRANSACTION + 1 -> reply.writeString("MonetSU")
                    else -> reply.writeBoolean(DhizukuBridge.authorized(context, client))
                }
                true
            }
            FIRST_CALL_TRANSACTION + 10 -> {
                if (!DhizukuBridge.authorized(context, client)) throw SecurityException("Dhizuku access was not granted")
                data.enforceInterface(REMOTE_DESCRIPTOR)
                // Use the actual device policy service via its public API. Ignore caller-supplied Binder handles.
                data.readStrongBinder() ?: return false
                val operation = transactionName(data.readInt()) ?: return false
                if (data.readInt() != 0) return false
                val arguments = Parcel.obtain()
                try {
                    arguments.appendFrom(data, data.dataPosition(), data.dataAvail())
                    arguments.setDataPosition(0)
                    dispatch(operation, arguments, reply)
                } finally {
                    arguments.recycle()
                }
            }
            else -> false
        }
    }

    private fun dispatch(operation: String, data: Parcel, reply: Parcel): Boolean {
        if (operation !in packageOperations) return false
        data.enforceInterface("android.app.admin.IDevicePolicyManager")
        val admin = DhizukuBridge.admin(context)
        if (data.readTypedObject(ComponentName.CREATOR) != admin) return false
        data.readString() // Android's caller-package argument is supplied by DevicePolicyManager below.
        val policy = context.getSystemService(DevicePolicyManager::class.java)
        val identity = clearCallingIdentity()
        return try {
            if (operation == "setPackagesSuspended") {
                val packages = data.createStringArray() ?: return false
                if (packages.size > 500 || packages.any { !canManage(it) }) return false
                val suspend = data.readBoolean()
                val failed = policy.setPackagesSuspended(admin, packages, suspend)
                reply.writeNoException()
                reply.writeStringArray(failed)
            } else {
                val pkg = data.readString()?.takeIf(::canManage) ?: return false
                val result = when (operation) {
                    "setApplicationHidden" -> {
                        val hidden = data.readBoolean()
                        if (data.readBoolean()) return false
                        policy.setApplicationHidden(admin, pkg, hidden)
                    }
                    "isApplicationHidden" -> {
                        if (data.readBoolean()) return false
                        policy.isApplicationHidden(admin, pkg)
                    }
                    else -> policy.isPackageSuspended(admin, pkg)
                }
                reply.writeNoException()
                reply.writeBoolean(result)
            }
            true
        } finally {
            restoreCallingIdentity(identity)
        }
    }

    private fun canManage(pkg: String): Boolean {
        if (pkg == context.packageName || pkg == DhizukuBridge.PACKAGE || pkg == "android") return false
        return try {
            context.packageManager.getPackageUid(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES) % 100_000 >= Process.FIRST_APPLICATION_UID
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    companion object {
        private const val CLIENT_DESCRIPTOR = "com.rosan.dhizuku.aidl.IDhizuku"
        private const val REMOTE_DESCRIPTOR = "com.rosan.dhizuku.server"
        private val packageOperations = setOf("setApplicationHidden", "isApplicationHidden", "setPackagesSuspended", "isPackageSuspended")
        private val transactionLookup by lazy {
            runCatching {
                Class.forName("android.app.admin.IDevicePolicyManager\$Stub")
                    .getMethod("getDefaultTransactionName", Int::class.javaPrimitiveType)
            }.getOrNull()
        }
        fun transactionName(code: Int): String? = runCatching { transactionLookup?.invoke(null, code) as? String }.getOrNull()
    }
}
