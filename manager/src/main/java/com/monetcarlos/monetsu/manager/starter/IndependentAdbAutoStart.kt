package com.monetcarlos.monetsu.manager.starter

import android.os.IBinder
import android.os.Parcel
import androidx.annotation.StringRes
import com.monetcarlos.monetsu.MonetSU
import com.monetcarlos.monetsu.MonetSUApiConstants
import com.monetcarlos.monetsu.manager.MonetSUSettings
import com.monetcarlos.monetsu.manager.R
import com.monetcarlos.monetsu.manager.utils.UserHandleCompat
import com.monetcarlos.monetsu.server.IndependentAdbApp
import com.monetcarlos.monetsu.server.ServerConstants
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.shizuku.server.IShizukuService

/**
 * User-selected independent ADB launchers only. Never accepts user-provided
 * shell commands or grants permissions. The existing manager-only server
 * transaction verifies the app publisher/build and actual shell UID.
 */
internal object IndependentAdbAutoStart {
    enum class Status(@StringRes val label: Int) {
        WAITING(R.string.ms_adb_auto_activation_waiting),
        STARTING(R.string.ms_adb_activation_starting),
        STARTED(R.string.ms_adb_service_running),
        NEEDS_ADB(R.string.ms_adb_activation_needs_shell),
        NOT_INSTALLED(R.string.ms_adb_activation_not_installed),
        UNSUPPORTED(R.string.ms_adb_activation_unsupported),
        FAILED(R.string.ms_adb_activation_failed),
        INTERRUPTED(R.string.ms_adb_auto_activation_interrupted),
        OLD_SERVICE(R.string.ms_adb_auto_activation_old_service),
    }

    private const val SELECTION = "independent_adb_auto_start"
    private const val SESSION = "independent_adb_auto_start_session"
    private const val STATUS_PREFIX = "independent_adb_auto_start_status."
    private val prefs get() = MonetSUSettings.getPreferences()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val selectedState = MutableStateFlow(emptySet<IndependentAdbApp>())
    val selected = selectedState.asStateFlow()
    private val statusState = MutableStateFlow(emptyMap<IndependentAdbApp, Status>())
    val statuses = statusState.asStateFlow()
    private var initialized = false
    private val operationLock = Mutex()
    private var observed: IBinder? = null
    private var work: Job? = null
    @Volatile private var skipped = emptySet<IndependentAdbApp>()

    fun initialize() {
        if (initialized) return
        initialized = true
        if (UserHandleCompat.myUserId() != 0) return
        selectedState.value = prefs.getStringSet(SELECTION, emptySet()).orEmpty()
            .mapNotNull(IndependentAdbApp::forPackage).toSet()
        statusState.value = IndependentAdbApp.values().associateWith { app ->
            val stored = prefs.getString(STATUS_PREFIX + app.name, null)
            val status = Status.entries.firstOrNull { it.name == stored } ?: Status.WAITING
            if (status == Status.STARTING) Status.INTERRUPTED else status
        }
    }

    fun setEnabled(app: IndependentAdbApp, enabled: Boolean): Boolean {
        initialize()
        if (UserHandleCompat.myUserId() != 0) return false
        val current = selectedState.value
        if ((app in current) == enabled) return true
        val next = if (enabled) current + app else current - app
        if (!prefs.edit().putStringSet(SELECTION, next.mapTo(mutableSetOf()) { it.packageName })
                .putString(STATUS_PREFIX + app.name, Status.WAITING.name).commit()) return false
        selectedState.value = next
        if (!enabled) skipped = skipped + app
        statusState.value = statusState.value + (app to Status.WAITING)
        return true
    }

    private fun update(app: IndependentAdbApp, status: Status) {
        if (app !in selectedState.value) return
        prefs.edit().putString(STATUS_PREFIX + app.name, status.name).apply()
        statusState.value = statusState.value + (app to status)
    }

    // Manual stop should not be followed by a queued automatic activation from
    // the same service connection.
    fun skipForCurrentService(app: IndependentAdbApp) {
        skipped = skipped + app
    }

    suspend fun <T> runManualOperation(action: () -> T): T = operationLock.withLock { action() }

    fun onConnected(binder: IBinder) {
        initialize()
        if (UserHandleCompat.myUserId() != 0 || observed == binder) return
        observed = binder
        skipped = emptySet()
        work?.cancel()
        // Freeze the opt-in cohort at connection time. New selections apply
        // to the following service start rather than this already-live one.
        val cohort = selectedState.value.toList()
        work = scope.launch {
            val identity = withContext(Dispatchers.IO) { StartMode.readStartupIdentity(binder) }
            if (MonetSU.getBinder() != binder || !binder.isBinderAlive) return@launch
            val session = identity?.sessionId
            if (session.isNullOrBlank()) {
                cohort.forEach { update(it, Status.OLD_SERVICE) }
                return@launch
            }
            // Persist before executing any command. Even if this manager
            // process is recreated, a living server retains the same session.
            if (prefs.getString(SESSION, null) == session) return@launch
            if (!prefs.edit().putString(SESSION, session).commit()) {
                cohort.forEach { update(it, Status.FAILED) }
                return@launch
            }
            if (cohort.isEmpty()) return@launch
            val shell = withContext(Dispatchers.IO) {
                runCatching { IShizukuService.Stub.asInterface(binder).uid == 2000 }.getOrDefault(false)
            }
            if (MonetSU.getBinder() != binder || !binder.isBinderAlive) return@launch
            if (!shell) {
                cohort.forEach { update(it, Status.NEEDS_ADB) }
                return@launch
            }
            for (app in cohort) {
                if (MonetSU.getBinder() != binder || !binder.isBinderAlive) return@launch
                if (app in skipped || app !in selectedState.value) continue
                update(app, Status.STARTING)
                try {
                    val status = withContext(Dispatchers.IO) {
                        // Always use the captured verified shell binder,
                        // never a replacement connection or a Root shell.
                        operationLock.withLock {
                            if (app !in selectedState.value || app in skipped || MonetSU.getBinder() != binder ||
                                !binder.isBinderAlive) Status.INTERRUPTED else request(binder, app)
                        }
                    }
                    if (MonetSU.getBinder() == binder) update(app, status)
                } catch (cancelled: CancellationException) {
                    if (observed == binder) update(app, Status.INTERRUPTED)
                    throw cancelled
                } catch (_: Exception) {
                    if (observed == binder) update(app, Status.FAILED)
                }
            }
        }
    }

    fun onDisconnected() {
        observed = null
        work?.cancel()
        statusState.value.filterValues { it == Status.STARTING }.keys.forEach { update(it, Status.INTERRUPTED) }
    }

    private fun request(binder: IBinder, app: IndependentAdbApp): Status {
        val request = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            request.writeInterfaceToken(MonetSUApiConstants.BINDER_DESCRIPTOR)
            request.writeString(app.packageName)
            if (!binder.transact(ServerConstants.BINDER_TRANSACTION_START_ADB_APP, request, reply, 0))
                return Status.FAILED
            reply.readException()
            when (reply.readString()) {
                IndependentAdbApp.Result.STARTED.name -> Status.STARTED
                IndependentAdbApp.Result.NEEDS_ADB.name -> Status.NEEDS_ADB
                IndependentAdbApp.Result.NOT_INSTALLED.name -> Status.NOT_INSTALLED
                IndependentAdbApp.Result.UNSUPPORTED.name -> Status.UNSUPPORTED
                else -> Status.FAILED
            }
        } finally {
            request.recycle()
            reply.recycle()
        }
    }
}
