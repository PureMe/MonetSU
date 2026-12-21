package com.monetcarlos.monetsu.manager.receiver

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.PersistableBundle
import com.monetcarlos.monetsu.MonetSU
import com.monetcarlos.monetsu.manager.MonetSUSettings
import com.monetcarlos.monetsu.manager.adb.PairingStatus
import com.monetcarlos.monetsu.manager.diagnostics.StartupJournal
import com.monetcarlos.monetsu.manager.diagnostics.StartupJournal.Event
import com.monetcarlos.monetsu.manager.starter.ServiceRecovery
import com.monetcarlos.monetsu.manager.starter.ServiceStartup
import com.monetcarlos.monetsu.manager.starter.StartException
import com.monetcarlos.monetsu.manager.starter.StartMode
import com.monetcarlos.monetsu.manager.starter.StartSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive

class BootStartupJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val mode = StartMode.entries.firstOrNull { it.name == params.extras.getString(MODE) } ?: return false
        if (!allowed() || MonetSU.pingBinder()) return false
        work = scope.launch {
            val retry = try {
                ServiceStartup.start(mode, StartSource.BOOT, network = params.network, allowed = ::allowed)
                false
            } catch (cancelled: CancellationException) {
                if (!isActive) return@launch
                false
            } catch (failure: StartException) {
                val count = MonetSUSettings.getPreferences().getInt(ATTEMPTS, 0) + 1
                MonetSUSettings.getPreferences().edit().putInt(ATTEMPTS, count).apply()
                failure.reason.retryable && count < MAX_ATTEMPTS && allowed()
            }
            // If Android stopped the job, its callback owns the reschedule decision.
            jobFinished(params, retry)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return allowed() && !MonetSU.pingBinder()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun allowed() = isEnabled(this) && ServiceRecovery.automaticAllowed()

    companion object {
        private const val ID = 0x4d5355
        private const val MODE = "mode"
        private const val LAST_BOOT = "startup_last_boot_job"
        private const val ATTEMPTS = "startup_boot_attempt_count"
        private const val MAX_ATTEMPTS = 3

        fun isEnabled(context: Context): Boolean =
            context.packageManager.getComponentEnabledSetting(receiver(context)) ==
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED

        fun setEnabled(context: Context, enabled: Boolean) {
            val state = if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            context.packageManager.setComponentEnabledSetting(receiver(context), state, PackageManager.DONT_KILL_APP)
            if (!enabled) cancel(context)
        }

        fun cancel(context: Context) {
            context.getSystemService(JobScheduler::class.java).cancel(ID)
        }

        internal fun schedule(context: Context, mode: StartMode) {
            if (!isEnabled(context)) return
            val prefs = MonetSUSettings.getPreferences()
            val boot = ServiceRecovery.bootNumber()
            if (prefs.getInt(LAST_BOOT, -1) == boot) return
            if (mode == StartMode.WIRELESS && !PairingStatus.isPaired()) {
                StartupJournal.record(Event.FAILED, "BOOT / PAIR_REQUIRED")
                return
            }

            val builder = JobInfo.Builder(ID, ComponentName(context, BootStartupJob::class.java))
                .setExtras(PersistableBundle().apply { putString(MODE, mode.name) })
                .setBackoffCriteria(20_000, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            if (mode == StartMode.WIRELESS) {
                builder.setRequiredNetwork(NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build())
            }
            val scheduler = context.getSystemService(JobScheduler::class.java)
            try {
                if (scheduler.schedule(builder.build()) == JobScheduler.RESULT_SUCCESS) {
                    prefs.edit().putInt(LAST_BOOT, boot).putInt(ATTEMPTS, 0).apply()
                    StartupJournal.record(
                        if (mode == StartMode.WIRELESS) Event.BOOT_WAIT_WIFI else Event.BOOT_QUEUED,
                        mode.name
                    )
                } else {
                    StartupJournal.record(Event.FAILED, "BOOT / schedule failed")
                }
            } catch (error: RuntimeException) {
                StartupJournal.record(Event.FAILED, "BOOT / ${error.javaClass.simpleName}")
            }
        }

        private fun receiver(context: Context) = ComponentName(context, BootCompleteReceiver::class.java)
    }
}
