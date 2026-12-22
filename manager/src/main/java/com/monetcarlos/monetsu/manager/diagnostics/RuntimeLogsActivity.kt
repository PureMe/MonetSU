package com.monetcarlos.monetsu.manager.diagnostics

import android.os.Bundle
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    private var startupLog by mutableStateOf<List<RuntimeLog.Entry>>(emptyList())
    private var localLog by mutableStateOf<List<RuntimeLog.Entry>>(emptyList())
    private var serviceLog by mutableStateOf<List<RuntimeLog.Entry>?>(null)
    private var filter by mutableStateOf(LogFilter.ALL)
    private var retention by mutableStateOf(LogRetention.ONE_DAY)
    private var showClearConfirmation by mutableStateOf(false)
    private var clearing by mutableStateOf(false)
    private val logAccess = Mutex()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Diagnostics.isLoggingEnabled()) {
            finish()
            return
        }
        filter = Diagnostics.filter()
        retention = Diagnostics.retention()
        showSubpage {
            ScrollViewport(
                header = {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        PageBackButton(::returnToParent)
                        Label(stringResource(R.string.ms_log_title), 30, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        RefreshIconButton { lifecycleScope.launch { refreshLogs() } }
                    }
                },
            ) { top, bottom ->
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 18.dp, top = top + 18.dp, end = 18.dp, bottom = bottom),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        SegmentedOptions(LogFilter.entries, filter, { stringResource(it.label) }) {
                            filter = it
                            Diagnostics.setFilter(it)
                        }
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Label(stringResource(R.string.ms_log_retention), 15, muted())
                            SegmentedOptions(LogRetention.entries, retention, { stringResource(it.label) }) {
                                Diagnostics.setRetention(it)
                                retention = it
                                startupLog = StartupJournal.snapshot(this@RuntimeLogsActivity)
                            }
                        }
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
                    logs(R.string.ms_startup_diagnostics, startupLog)
                    logs(R.string.ms_log_manager, localLog)
                    logs(R.string.ms_log_service, serviceLog)
                }
            }
            if (showClearConfirmation) {
                ClearLogDialog({ showClearConfirmation = false }, ::clearLogs)
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (Diagnostics.isLoggingEnabled()) {
                    refreshLogs()
                    delay(1000)
                }
                finish()
            }
        }
    }

    private suspend fun refreshLogs() = logAccess.withLock {
        serviceLog = withContext(Dispatchers.IO) { Diagnostics.readServiceLog() }
        startupLog = StartupJournal.snapshot(this@RuntimeLogsActivity)
        localLog = RuntimeLog.snapshot()
    }

    private fun exportSnapshot() {
        val report = buildString {
            appendLine("MonetSU ${BuildConfig.VERSION_NAME}")
            appendLine(getString(R.string.ms_startup_diagnostics))
            filtered(startupLog).forEach { appendLine(it.line) }
            appendLine()
            appendLine(getString(R.string.ms_log_manager))
            filtered(localLog).forEach { appendLine(it.line) }
            appendLine()
            appendLine(getString(R.string.ms_log_service))
            val remote = serviceLog
            if (remote == null) appendLine(getString(R.string.ms_log_service_missing))
            else filtered(remote).forEach { appendLine(it.line) }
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

    private fun filtered(entries: List<RuntimeLog.Entry>): List<RuntimeLog.Entry> {
        val cutoff = retention.cutoff()
        return entries.filter {
            (it.timestamp == 0L || it.timestamp >= cutoff) &&
                (filter.level == null || it.level == filter.level)
        }
    }

    private fun LazyListScope.logs(title: Int, entries: List<RuntimeLog.Entry>?) {
        val lines = filtered(entries.orEmpty())
        item {
            Label(stringResource(title), 17, weight = FontWeight.SemiBold)
            if (lines.isEmpty()) {
                val message = when {
                    entries == null -> R.string.ms_log_service_missing
                    filter != LogFilter.ALL -> R.string.ms_log_no_matches
                    else -> R.string.ms_log_empty
                }
                Label(stringResource(message), 14, muted())
            }
        }
        items(lines.asReversed()) { entry ->
            BasicText(
                entry.line,
                modifier = Modifier.fillMaxWidth().background(colorResource(R.color.soft), optionShape).padding(14.dp),
                style = TextStyle(color = ink(), fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 18.sp),
            )
        }
    }
}
