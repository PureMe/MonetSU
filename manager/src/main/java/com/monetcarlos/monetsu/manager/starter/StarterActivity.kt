// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.manager.starter

import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.topjohnwu.superuser.CallbackList
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import com.monetcarlos.monetsu.manager.AppConstants.EXTRA
import com.monetcarlos.monetsu.RuntimeLog
import com.monetcarlos.monetsu.manager.R
import com.monetcarlos.monetsu.manager.MonetSUSettings
import com.monetcarlos.monetsu.manager.adb.AdbClient
import com.monetcarlos.monetsu.manager.adb.AdbPairingTutorialActivity
import com.monetcarlos.monetsu.manager.adb.PairingStatus
import android.content.Intent
import com.monetcarlos.monetsu.manager.adb.AdbKey
import com.monetcarlos.monetsu.manager.adb.AdbKeyException
import com.monetcarlos.monetsu.manager.adb.PreferenceAdbKeyStore
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import com.monetcarlos.monetsu.manager.*
import rikka.lifecycle.Resource
import rikka.lifecycle.Status
import rikka.lifecycle.viewModels
import com.monetcarlos.monetsu.MonetSU
import java.net.ConnectException
import javax.net.ssl.SSLProtocolException

private class NotRootedException : Exception()

class StarterActivity : LocalizedActivity() {

    private val viewModel by viewModels {
        ViewModel(
            AppLanguage.localizedContext(applicationContext),
            intent.getBooleanExtra(EXTRA_IS_ROOT, true),
            intent.getStringExtra(EXTRA_HOST),
            intent.getIntExtra(EXTRA_PORT, 0)
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()
        var report by mutableStateOf(getString(R.string.ms_connecting))
        var problem by mutableStateOf<Int?>(null)
        var showDetails by mutableStateOf(false)
        setContentView(ComposeView(this).apply { setContent {
            Page(stringResource(R.string.ms_start_service), ::finish) {
                Block {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        val failure = problem
                        if (failure == null) {
                            Label(report, 14, muted())
                        } else {
                            Label(stringResource(failure), 16)
                            if (failure == R.string.ms_pair_required) {
                                Action(stringResource(R.string.ms_pair_now), Modifier.fillMaxWidth(), true) {
                                    startActivity(Intent(this@StarterActivity, AdbPairingTutorialActivity::class.java))
                                    finish()
                                }
                            }
                            if (report.isNotBlank()) {
                                val label = if (showDetails) R.string.ms_hide_details else R.string.ms_details
                                Action(stringResource(label), Modifier.fillMaxWidth()) { showDetails = !showDetails }
                                if (showDetails) Label(report, 14, muted())
                            }
                        }
                        Action(stringResource(R.string.ms_return_home), Modifier.fillMaxWidth(), failure == null) {
                            finish()
                        }
                    }
                }
            }
        } })
        viewModel.output.observe(this) {
            val output = it.data!!.trim()
            if (output.endsWith("info: monetsu_starter exit with 0")) {
                viewModel.appendOutput("")
                viewModel.appendOutput(getString(R.string.ms_waiting_service))

                MonetSU.addBinderReceivedListenerSticky(object : MonetSU.OnBinderReceivedListener {
                    override fun onBinderReceived() {
                        MonetSU.removeBinderReceivedListener(this)
                        viewModel.appendOutput(getString(R.string.ms_started))

                        window?.decorView?.postDelayed({
                            if (!isFinishing) finish()
                        }, 3000)
                    }
                })
            } else if (it.status == Status.ERROR) {
                problem = when (val failure = it.error) {
                    is AdbKeyException -> R.string.adb_error_key_store
                    is NotRootedException -> R.string.start_with_root_failed
                    is ConnectException -> R.string.cannot_connect_port
                    is SSLProtocolException -> {
                        val certificateAlert = listOf("CERTIFICATE_UNKNOWN", "BAD_CERTIFICATE", "CERTIFICATE_REQUIRED")
                            .any { alert -> failure.message?.contains(alert, ignoreCase = true) == true }
                        if (certificateAlert) {
                            PairingStatus.requirePairing()
                            R.string.ms_pair_required
                        } else R.string.ms_start_failed
                    }
                    else -> R.string.ms_start_failed
                }
            }
            report = output.toString()
        }
    }

    companion object {

        const val EXTRA_IS_ROOT = "$EXTRA.IS_ROOT"
        const val EXTRA_HOST = "$EXTRA.HOST"
        const val EXTRA_PORT = "$EXTRA.PORT"
    }
}

private class ViewModel(private val context: Context, root: Boolean, host: String?, port: Int) : androidx.lifecycle.ViewModel() {

    private val sb = StringBuffer()
    private val _output = MutableLiveData<Resource<String>>()

    val output = _output as LiveData<Resource<String>>

    init {
        try {
            if (root) {
                startRoot()
            } else {
                startAdb(host!!, port)
            }
        } catch (e: Throwable) {
            postResult(e)
        }
    }

    fun appendOutput(line: String) {
        sb.appendLine(line)
        postResult()
    }

    private fun postResult(throwable: Throwable? = null) {
        if (throwable != null) RuntimeLog.add("Startup failure: " + throwable.javaClass.simpleName)
        if (throwable == null)
            _output.postValue(Resource.success(sb.toString()))
        else
            _output.postValue(Resource.error(throwable, sb.toString()))
    }

    private fun startRoot() {
        RuntimeLog.add("Root startup requested")
        sb.append(context.getString(R.string.ms_starting_root)).append('\n').append('\n')
        postResult()

        GlobalScope.launch(Dispatchers.IO) {
            if (!Shell.getShell().isRoot) {
                Shell.getCachedShell()?.close()
                sb.append('\n').append(context.getString(R.string.ms_retrying_root)).append('\n')

                postResult()
                if (!Shell.getShell().isRoot) {
                    sb.append('\n').append(context.getString(R.string.ms_root_unavailable)).append('\n')
                    postResult(NotRootedException())
                    return@launch
                }
            }

            Shell.cmd(Starter.internalCommand).to(object : CallbackList<String?>() {
                override fun onAddElement(s: String?) {
                    sb.append(s).append('\n')
                    postResult()
                }
            }).submit {
                if (it.code != 0) {
                    sb.append('\n').append(context.getString(R.string.ms_share_start_log))
                    postResult()
                }
            }
        }
    }

    private fun startAdb(host: String, port: Int) {
        RuntimeLog.add("Wireless ADB startup requested")
        sb.append(context.getString(R.string.ms_connecting_port, port)).append('\n').append('\n')
        postResult()

        GlobalScope.launch(Dispatchers.IO) {
            val key = try {
                AdbKey(PreferenceAdbKeyStore(MonetSUSettings.getPreferences()), "monetsu")
            } catch (e: Throwable) {
                e.printStackTrace()
                sb.append('\n').append(Log.getStackTraceString(e))

                postResult(AdbKeyException(e))
                return@launch
            }

            AdbClient(host, port, key).runCatching {
                connect()
                PairingStatus.confirm()
                shellCommand(Starter.internalCommand) {
                    sb.append(String(it))
                    postResult()
                }
                close()
            }.onFailure {
                it.printStackTrace()

                sb.append('\n').append(Log.getStackTraceString(it))
                postResult(it)
            }
        }
    }
}
