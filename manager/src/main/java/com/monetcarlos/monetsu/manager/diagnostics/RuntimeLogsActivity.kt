package com.monetcarlos.monetsu.manager.diagnostics

import android.os.Bundle
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.monetcarlos.monetsu.RuntimeLog
import com.monetcarlos.monetsu.manager.R
import com.monetcarlos.monetsu.manager.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class RuntimeLogsActivity : LogExportActivity() {
    private var startupLog by mutableStateOf<List<String>>(emptyList())
    private var localLog by mutableStateOf<List<String>>(emptyList())
    private var serviceLog by mutableStateOf<List<String>?>(null)
    private var showClearConfirmation by mutableStateOf(false)
    private var clearing by mutableStateOf(false)
    private val logAccess = Mutex()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Diagnostics.isLoggingEnabled()) {
            finish()
            return
        }
        showSubpage {
            ScrollViewport { top, bottom ->
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 18.dp, top = top + 18.dp, end = 18.dp, bottom = bottom),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Action(stringResource(R.string.ms_back), click = ::returnToParent)
                        Spacer(Modifier.height(12.dp))
                        Label(stringResource(R.string.ms_live_log), 30, weight = FontWeight.Bold)
                    }
                    if (startupLog.isNotEmpty() || localLog.isNotEmpty() || !serviceLog.isNullOrEmpty()) {
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Action(stringResource(R.string.ms_log_export), Modifier.weight(1f), true) {
                                    if (!clearing) exportSnapshot()
                                }
                                Action(stringResource(R.string.ms_clear_logs), Modifier.weight(1f)) {
                                    if (!clearing) showClearConfirmation = true
                                }
                            }
                        }
                    }
                    logs(R.string.ms_startup_diagnostics, startupLog, R.string.ms_log_empty)
                    logs(R.string.ms_log_manager, localLog, R.string.ms_log_empty)
                    logs(R.string.ms_log_service, serviceLog, R.string.ms_log_service_missing)
                }
            }
            if (showClearConfirmation) {
                ClearLogDialog({ showClearConfirmation = false }, ::clearLogs)
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (Diagnostics.isLoggingEnabled()) {
                    logAccess.withLock {
                        serviceLog = withContext(Dispatchers.IO) { Diagnostics.readServiceLog() }
                        startupLog = StartupJournal.snapshot(this@RuntimeLogsActivity)
                        localLog = RuntimeLog.snapshot()
                    }
                    delay(1000)
                }
                finish()
            }
        }
    }

    private fun exportSnapshot() {
        val report = buildString {
            appendLine("MonetSU ${BuildConfig.VERSION_NAME}")
            appendLine(getString(R.string.ms_startup_diagnostics))
            startupLog.forEach { appendLine(it) }
            appendLine()
            appendLine(getString(R.string.ms_log_manager))
            localLog.forEach { appendLine(it) }
            appendLine()
            appendLine(getString(R.string.ms_log_service))
            val remote = serviceLog
            if (remote == null) appendLine(getString(R.string.ms_log_service_missing))
            else remote.forEach { appendLine(it) }
        }
        exportLog("MonetSU-runtime-log.txt", report)
    }

    private fun clearLogs() {
        if (clearing) return
        clearing = true
        lifecycleScope.launch {
            val success = logAccess.withLock {
                val remoteCleared = withContext(Dispatchers.IO) { Diagnostics.clearRuntimeLogs() }
                startupLog = StartupJournal.snapshot(this@RuntimeLogsActivity)
                localLog = RuntimeLog.snapshot()
                if (remoteCleared && serviceLog != null) serviceLog = emptyList()
                remoteCleared
            }
            clearing = false
            Toast.makeText(
                this@RuntimeLogsActivity,
                if (success) R.string.ms_logs_cleared else R.string.ms_log_clear_failed,
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun LazyListScope.logs(title: Int, lines: List<String>?, empty: Int) {
        item {
            Label(stringResource(title), 17, weight = FontWeight.SemiBold)
            if (lines.isNullOrEmpty()) {
                Label(stringResource(if (lines == null) empty else R.string.ms_log_empty), 14, muted())
            }
        }
        items(lines.orEmpty().asReversed()) { line ->
            Block { Label(line, 13, modifier = Modifier.padding(12.dp)) }
        }
    }
}
