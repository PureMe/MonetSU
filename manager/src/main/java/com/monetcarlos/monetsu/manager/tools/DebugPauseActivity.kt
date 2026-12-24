package com.monetcarlos.monetsu.manager.tools

import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.monetcarlos.monetsu.manager.*
import com.monetcarlos.monetsu.manager.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DebugPauseActivity : SubpageActivity() {
    private data class App(val label: String, val info: ApplicationInfo)
    private val developer by lazy { intent.getBooleanExtra(EXTRA_DEVELOPER_OPTIONS, false) }
    private var selected by mutableStateOf(emptySet<String>())
    private var apps by mutableStateOf<List<App>>(emptyList())
    private var loading by mutableStateOf(true)
    private var usageAllowed by mutableStateOf(false)
    private var secureAllowed by mutableStateOf(false)
    private var notificationAllowed by mutableStateOf(false)
    private var pendingRestore by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selected = DebugPauseService.selectedApps(developer)
        showSubpage {
            var query by rememberSaveable { mutableStateOf("") }
            val active = DebugPauseService.isModeActive(developer)
            val monitoring = DebugPauseService.activeModes.value.isNotEmpty()
            LaunchedEffect(monitoring) { refreshPermissions() }
            val title = stringResource(if (developer) R.string.ms_pause_developer_options else R.string.ms_pause_usb_debugging)
            val visible = remember(apps, query, selected) {
                val term = query.trim()
                apps.filter { it.label.contains(term, true) || it.info.packageName.contains(term, true) }
                    .sortedByDescending { it.info.packageName in selected }
            }
            ScrollViewport { top, bottom ->
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = top + 18.dp, bottom = bottom),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        PageBackButton(::returnToParent)
                        Spacer(Modifier.height(12.dp))
                        Label(title, 30, weight = FontWeight.Bold)
                        Label(stringResource(R.string.ms_debug_pause_warning), 15, muted())
                    }
                    item {
                        Block {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Label(stringResource(R.string.ms_debug_pause_permissions), 18, weight = FontWeight.SemiBold)
                                Label(stringResource(if (usageAllowed) R.string.ms_debug_pause_usage_granted
                                    else R.string.ms_debug_pause_usage_required), 14, muted())
                                if (!usageAllowed) Action(stringResource(R.string.ms_debug_pause_usage_settings), Modifier.fillMaxWidth()) {
                                    openSettings(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                                }
                                Label(stringResource(if (secureAllowed) R.string.ms_debug_pause_secure_granted
                                    else R.string.ms_debug_pause_secure_required), 14, muted())
                                if (!secureAllowed) Action(stringResource(R.string.ms_debug_pause_copy_permission), Modifier.fillMaxWidth()) {
                                    val clipboard = getSystemService(ClipboardManager::class.java)
                                    clipboard.setPrimaryClip(ClipData.newPlainText("ADB",
                                        "adb shell pm grant ${packageName} android.permission.WRITE_SECURE_SETTINGS"))
                                    Toast.makeText(this@DebugPauseActivity, R.string.ms_command_copied, Toast.LENGTH_SHORT).show()
                                }
                                if (!notificationAllowed) {
                                    Label(stringResource(R.string.ms_debug_pause_notification_required), 14, muted())
                                    Action(stringResource(R.string.ms_notification_settings), Modifier.fillMaxWidth()) {
                                        openSettings(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                                    }
                                }
                                if (pendingRestore && !monitoring) {
                                    Label(stringResource(R.string.ms_debug_pause_restore_pending), 15, muted())
                                    Action(stringResource(R.string.ms_debug_pause_restore), Modifier.fillMaxWidth(), primary = true) {
                                        DebugPauseService.restorePending(this@DebugPauseActivity)
                                        refreshPermissions()
                                    }
                                }
                                if (active) Label(stringResource(R.string.ms_debug_pause_monitoring), 15, accent())
                                if (!active && usageAllowed && secureAllowed && notificationAllowed && selected.isNotEmpty()) {
                                    Action(stringResource(R.string.ms_debug_pause_start), Modifier.fillMaxWidth(), primary = true) {
                                        if (!DebugPauseService.start(this@DebugPauseActivity, developer))
                                            Toast.makeText(this@DebugPauseActivity, R.string.ms_start_failed, Toast.LENGTH_SHORT).show()
                                    }
                                }
                                if (monitoring) Action(stringResource(R.string.ms_debug_pause_stop), Modifier.fillMaxWidth(), danger = true) {
                                    DebugPauseService.stop(this@DebugPauseActivity)
                                }
                            }
                        }
                    }
                    item {
                        AppSearchField(query) { query = it }
                        Label(stringResource(R.string.ms_debug_pause_selected, selected.size), 18)
                        if (active) Label(stringResource(R.string.ms_debug_pause_stop_to_edit), 14, muted())
                        if (loading) AppListProgress()
                        else if (visible.isEmpty()) Label(stringResource(R.string.ms_search_empty), 15, muted())
                    }
                    items(visible, key = { it.info.packageName }) { app ->
                        Block {
                            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                AppRowIcon(app.info, accent())
                                Column(Modifier.weight(1f)) {
                                    Label(app.label, 17, weight = FontWeight.Medium)
                                    Label(app.info.packageName, 13, muted())
                                }
                                Switch(app.info.packageName in selected, app.label, optimistic = false) { enabled ->
                                    if (!DebugPauseService.isModeActive(developer)) {
                                        selected = if (enabled) selected + app.info.packageName else selected - app.info.packageName
                                        DebugPauseService.setSelectedApps(developer, selected)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        lifecycleScope.launch {
            apps = withContext(Dispatchers.IO) {
                val pm = packageManager
                val home = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
                    .map { it.activityInfo.packageName }.toSet()
                val settingsPackage = Intent(Settings.ACTION_SETTINGS).resolveActivity(pm)?.packageName
                pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                    .mapNotNull { info ->
                        val app = info.activityInfo?.applicationInfo ?: return@mapNotNull null
                        if (app.packageName == packageName || app.packageName in home ||
                            app.packageName == settingsPackage || app.packageName == "com.android.settings")
                            return@mapNotNull null
                        App(app.loadLabel(pm).toString(), app)
                    }.distinctBy { it.info.packageName }
                    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
            }
            loading = false
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissions()
    }

    private fun refreshPermissions() {
        usageAllowed = DebugPauseService.hasUsageAccess(this)
        secureAllowed = DebugPauseService.hasSecurePermission(this)
        notificationAllowed = getSystemService(NotificationManager::class.java).areNotificationsEnabled()
        pendingRestore = DebugPauseService.hasPendingRestore(this)
    }

    private fun openSettings(intent: Intent) {
        runCatching { startActivity(intent) }
    }

    companion object {
        const val EXTRA_DEVELOPER_OPTIONS = "pause_developer_options"
    }
}
