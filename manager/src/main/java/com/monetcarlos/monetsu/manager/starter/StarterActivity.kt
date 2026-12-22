// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.manager.starter

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.monetcarlos.monetsu.manager.*
import com.monetcarlos.monetsu.manager.AppConstants.EXTRA
import com.monetcarlos.monetsu.manager.R
import com.monetcarlos.monetsu.manager.adb.AdbPairingTutorialActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import rikka.lifecycle.viewModels

class StarterActivity : SubpageActivity() {

    private val viewModel by viewModels {
        StarterViewModel(
            AppLanguage.localizedContext(applicationContext),
            if (intent.getBooleanExtra(EXTRA_IS_ROOT, true)) StartMode.ROOT else StartMode.WIRELESS,
            intent.getBooleanExtra(EXTRA_OFFLINE, false),
            intent.getBooleanExtra(EXTRA_REPLACE_RUNNING, false)
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        showSubpage {
            val state by viewModel.state.collectAsState()
            var showDetails by remember { mutableStateOf(false) }
            LaunchedEffect(state.started) {
                if (state.started) {
                    delay(3000)
                    if (!isFinishing) finish()
                }
            }
            Page(stringResource(R.string.ms_start_service), ::returnToParent) {
                Block {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        val failure = state.error
                        if (failure == null) {
                            Label(state.report, 14, muted())
                        } else {
                            Label(stringResource(failure), 16)
                            if (failure == R.string.ms_pair_required) {
                                Action(stringResource(R.string.ms_pair_now), Modifier.fillMaxWidth(), true) {
                                    startActivity(Intent(this@StarterActivity, AdbPairingTutorialActivity::class.java))
                                    finish()
                                }
                            }
                            if (failure in wirelessSettingsErrors) {
                                Action(stringResource(R.string.ms_developer_options), Modifier.fillMaxWidth()) {
                                    runCatching {
                                        startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                                            .putExtra(":settings:fragment_args_key", "toggle_adb_wireless"))
                                    }.onFailure {
                                        Toast.makeText(this@StarterActivity, R.string.ms_enable_developer, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                            if (failure != R.string.ms_pair_required) {
                                Action(stringResource(R.string.notification_adb_pairing_retry), Modifier.fillMaxWidth(), true) {
                                    showDetails = false
                                    viewModel.start()
                                }
                            }
                            if (state.report.isNotBlank()) {
                                val label = if (showDetails) R.string.ms_hide_details else R.string.ms_details
                                Action(stringResource(label), Modifier.fillMaxWidth()) { showDetails = !showDetails }
                                if (showDetails) Label(state.report, 14, muted())
                            }
                        }
                        Action(stringResource(R.string.ms_return_home), Modifier.fillMaxWidth(), failure == null) {
                            returnToParent()
                        }
                    }
                }
            }
        }
    }

    companion object {

        const val EXTRA_IS_ROOT = "$EXTRA.IS_ROOT"
        const val EXTRA_OFFLINE = "$EXTRA.OFFLINE"
        const val EXTRA_REPLACE_RUNNING = "$EXTRA.REPLACE_RUNNING"
        private val wirelessSettingsErrors = setOf(
            R.string.ms_diag_debugging_off, R.string.ms_diag_discovery_timeout,
            R.string.ms_diag_discovery_failed, R.string.cannot_connect_port
        )
    }
}

private data class StartScreen(
    val report: String = "",
    @StringRes val error: Int? = null,
    val started: Boolean = false,
)

private class StarterViewModel(
    private val context: Context,
    private val mode: StartMode,
    private val offline: Boolean,
    private val replaceRunning: Boolean,
) : ViewModel() {
    private val output = MutableStateFlow(StartScreen(context.getString(R.string.ms_connecting)))
    val state = output.asStateFlow()
    private var startup: Job? = null

    init {
        start()
    }

    fun start() {
        if (startup?.isActive == true) return
        output.value = StartScreen(context.getString(R.string.ms_connecting))
        startup = viewModelScope.launch {
            try {
                ServiceRecovery.runManual(replaceRunning) {
                    ServiceStartup.start(mode, StartSource.MANUAL, offline = offline, replaceRunning = replaceRunning) { line ->
                        output.update {
                            it.copy(report = (it.report + "\n" + line.trimEnd()).takeLast(12_000))
                        }
                    }
                }
                output.update {
                    it.copy(report = it.report + "\n" + context.getString(R.string.ms_started), started = true)
                }
            } catch (error: StartException) {
                output.update { it.copy(error = error.reason.message) }
            }
        }
    }
}
