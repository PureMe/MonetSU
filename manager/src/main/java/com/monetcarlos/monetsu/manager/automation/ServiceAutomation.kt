package com.monetcarlos.monetsu.manager.automation

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.PersistableBundle
import android.util.Base64
import androidx.annotation.StringRes
import com.monetcarlos.monetsu.MonetSU
import com.monetcarlos.monetsu.manager.MonetSUSettings
import com.monetcarlos.monetsu.manager.R
import com.monetcarlos.monetsu.manager.diagnostics.StartupJournal
import com.monetcarlos.monetsu.manager.starter.*
import com.monetcarlos.monetsu.manager.utils.UserHandleCompat
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.*

internal enum class ServiceAction(@param:StringRes val label: Int) {
    START(R.string.ms_start_service),
    STOP(R.string.ms_stop_service),
    RESTART(R.string.ms_restart),
    TOGGLE(R.string.ms_automation_toggle);

    val action get() = "com.monetcarlos.monetsu.action.${name}_SERVICE"
}

internal object ServiceAutomation {
    private const val ENABLED = "enable_service_intents"
    private const val TOKEN = "service_intent_token"
    const val TOKEN_EXTRA = "auth"
    const val JOB_ID = 0x4d5357
    private val prefs get() = MonetSUSettings.getPreferences()

    fun enabled() = prefs.getBoolean(ENABLED, false)
    fun token() = prefs.getString(TOKEN, null)

    fun setEnabled(context: Context, value: Boolean) {
        if (value && token() == null) rotate(context)
        prefs.edit().putBoolean(ENABLED, value).apply()
        if (!value) context.getSystemService(JobScheduler::class.java).cancel(JOB_ID)
    }

    fun rotate(context: Context): String {
        val token = Base64.encodeToString(ByteArray(32).also(SecureRandom()::nextBytes),
            Base64.NO_WRAP or Base64.NO_PADDING or Base64.URL_SAFE)
        prefs.edit().putString(TOKEN, token).apply()
        context.getSystemService(JobScheduler::class.java).cancel(JOB_ID)
        return token
    }

    fun accepts(token: String?) = enabled() && UserHandleCompat.myUserId() == 0 &&
        token?.length == 43 && token().let { expected ->
            expected != null && MessageDigest.isEqual(expected.encodeToByteArray(), token.encodeToByteArray())
        }
}

class AutomationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = ServiceAction.entries.firstOrNull { it.action == intent.action } ?: return
        val token = runCatching { intent.getStringExtra(ServiceAutomation.TOKEN_EXTRA) }.getOrNull()
        if (!ServiceAutomation.accepts(token)) return
        val scheduler = context.getSystemService(JobScheduler::class.java)
        if (scheduler.getPendingJob(ServiceAutomation.JOB_ID) != null) return
        val job = JobInfo.Builder(ServiceAutomation.JOB_ID, ComponentName(context, AutomationJob::class.java))
            .setExtras(PersistableBundle().apply { putString("action", action.name) })
            .setOverrideDeadline(0)
            .build()
        scheduler.schedule(job)
    }
}

class AutomationJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val action = ServiceAction.entries.firstOrNull { it.name == params.extras.getString("action") } ?: return false
        if (!ServiceAutomation.enabled()) return false
        work = CoroutineScope(Dispatchers.Main).launch {
            try {
                val running = withContext(Dispatchers.IO) { MonetSU.pingBinder() }
                if (!ServiceAutomation.enabled()) return@launch
                val stop = action == ServiceAction.STOP || (action == ServiceAction.TOGGLE && running)
                if (stop) {
                    if (running) {
                        ServiceRecovery.pauseForStop()
                        withContext(Dispatchers.IO) { MonetSU.exit() }
                    }
                    return@launch
                }
                val replace = action == ServiceAction.RESTART && running
                if (running && !replace) return@launch
                val mode = if (running) StartMode.connected() ?: return@launch
                    else StartMode.last() ?: StartMode.WIRELESS
                val offline = !replace && mode == StartMode.WIRELESS && OfflineAccess.connection.value != null
                ServiceRecovery.runManual(replace) {
                    ServiceStartup.start(mode, StartSource.MANUAL, offline = offline, replaceRunning = replace,
                        allowed = ServiceAutomation::enabled)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: StartException) {
                StartupJournal.record(StartupJournal.Event.FAILED, "INTENT / ${failure.reason.name}")
            } catch (_: Exception) {
                StartupJournal.record(StartupJournal.Event.FAILED, "INTENT / UNKNOWN")
            } finally {
                if (isActive) jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return false
    }

    override fun onDestroy() {
        work?.cancel()
        super.onDestroy()
    }
}
