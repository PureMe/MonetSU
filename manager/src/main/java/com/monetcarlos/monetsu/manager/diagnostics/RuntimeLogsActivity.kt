package com.monetcarlos.monetsu.manager.diagnostics

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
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

class RuntimeLogsActivity : LocalizedActivity() {
    private var localLog by mutableStateOf<List<String>>(emptyList())
    private var serviceLog by mutableStateOf<List<String>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Diagnostics.isLoggingEnabled()) {
            finish()
            return
        }
        enableEdgeToEdge()
        setContentView(ComposeView(this).apply { setContent {
            LazyColumn(
                Modifier.fillMaxSize().background(canvasColor()).systemBarsPadding(),
                contentPadding = PaddingValues(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Action(stringResource(R.string.ms_back)) { finish() }
                    Spacer(Modifier.height(12.dp))
                    Label(stringResource(R.string.ms_live_log), 30, weight = FontWeight.Bold)
                }
                logs(R.string.ms_log_manager, localLog, R.string.ms_log_empty)
                logs(R.string.ms_log_service, serviceLog, R.string.ms_log_service_missing)
            }
        } })
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (Diagnostics.isLoggingEnabled()) {
                    localLog = RuntimeLog.snapshot()
                    serviceLog = withContext(Dispatchers.IO) { Diagnostics.readServiceLog() }
                    delay(1000)
                }
                finish()
            }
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
