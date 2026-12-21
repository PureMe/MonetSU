package com.monetcarlos.monetsu.manager.diagnostics

import android.content.ClipData
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.monetcarlos.monetsu.manager.R
import com.monetcarlos.monetsu.manager.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class CrashLogActivity : LocalizedActivity() {
    private var crash by mutableStateOf<String?>(null)
    private var loading by mutableStateOf(true)

    private val export = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val success = withContext(Dispatchers.IO) {
                runCatching {
                    val selectedReport = crash ?: CrashJournal.latest(this@CrashLogActivity)
                    requireNotNull(contentResolver.openOutputStream(uri, "wt")).use { output ->
                        output.write(requireNotNull(selectedReport).toByteArray(Charsets.UTF_8))
                    }
                }.isSuccess
            }
            Toast.makeText(this@CrashLogActivity, if (success) R.string.ms_crash_exported else R.string.ms_log_action_failed, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(ComposeView(this).apply { setContent {
            Page(stringResource(R.string.ms_crash_log), ::finish) {
                val report = crash
                Block {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (report == null) {
                            val message = if (loading) R.string.ms_log_loading else R.string.ms_crash_empty
                            Label(stringResource(message), 15, muted())
                        } else {
                            Action(stringResource(R.string.ms_log_export), Modifier.fillMaxWidth(), true) {
                                export.launch("MonetSU-crash-log.txt")
                            }
                            Action(stringResource(R.string.ms_log_share), Modifier.fillMaxWidth()) {
                                share(report)
                            }
                            Label(report, 13)
                        }
                    }
                }
            }
        } })
        lifecycleScope.launch {
            crash = withContext(Dispatchers.IO) { CrashJournal.latest(this@CrashLogActivity) }
            loading = false
        }
    }

    private fun share(report: String) {
        lifecycleScope.launch {
            val uri = withContext(Dispatchers.IO) {
                runCatching {
                    val folder = File(cacheDir, "crash-shares").apply { mkdirs() }
                    folder.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000 }
                        ?.forEach { it.delete() }
                    val file = File.createTempFile("MonetSU-crash-", ".txt", folder)
                    file.writeText(report, Charsets.UTF_8)
                    FileProvider.getUriForFile(this@CrashLogActivity, "$packageName.crash-files", file)
                }.getOrNull()
            }
            val sent = uri != null && runCatching {
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri("MonetSU crash log", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(share, getString(R.string.ms_log_share)))
            }.isSuccess
            if (!sent) Toast.makeText(this@CrashLogActivity, R.string.ms_log_action_failed, Toast.LENGTH_SHORT).show()
        }
    }
}
