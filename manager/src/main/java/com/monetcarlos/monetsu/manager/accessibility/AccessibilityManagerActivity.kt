package com.monetcarlos.monetsu.manager.accessibility

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.monetcarlos.monetsu.manager.*
import com.monetcarlos.monetsu.manager.R

class AccessibilityManagerActivity : SubpageActivity() {
    private data class Service(
        val name: String,
        val appLabel: String,
        val component: ComponentName,
        val enabled: Boolean,
        val app: ApplicationInfo,
    )
    private var services by mutableStateOf<List<Service>>(emptyList())
    private var pinned by mutableStateOf(emptySet<String>())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pinned = MonetSUSettings.getPreferences().getStringSet("pinned_accessibility_services", emptySet()).orEmpty()
        showSubpage {
            var query by rememberSaveable { mutableStateOf("") }
            val visible = remember(services, query, pinned) {
                val term = query.trim()
                services.filter { service ->
                    service.name.contains(term, ignoreCase = true) ||
                        service.appLabel.contains(term, ignoreCase = true) ||
                        service.component.flattenToString().contains(term, ignoreCase = true)
                }.sortedByDescending { it.component.flattenToString() in pinned }
            }
            Page(stringResource(R.string.ms_accessibility_manager), ::returnToParent) {
                Label(stringResource(R.string.ms_accessibility_hint), 15, muted())
                Label(stringResource(R.string.ms_accessibility_pin_hint), 15, muted())
                Action(stringResource(R.string.ms_accessibility_settings), Modifier.fillMaxWidth(), primary = true) {
                    openAccessibilitySettings()
                }
                AppSearchField(query, placeholder = R.string.ms_accessibility_search) { query = it }
                Label(stringResource(R.string.ms_accessibility_count, visible.size), 18)
                if (services.isEmpty()) Label(stringResource(R.string.ms_accessibility_empty), 15, muted())
                else if (visible.isEmpty()) Label(stringResource(R.string.ms_accessibility_search_empty), 15, muted())
                if (visible.isNotEmpty()) Block {
                    visible.forEachIndexed { index, service ->
                        if (index > 0) Rule()
                        val state = stringResource(if (service.enabled) R.string.ms_accessibility_enabled
                            else R.string.ms_accessibility_disabled)
                        val key = service.component.flattenToString()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) {
                                Line(service.name, "$state · ${service.component.flattenToShortString()}",
                                    leading = { AppRowIcon(service.app, accent()) }) {
                                    openAccessibilitySettings(service.component)
                                }
                            }
                            Box(Modifier.padding(end = 14.dp)) {
                                Switch(key in pinned, stringResource(R.string.ms_accessibility_pin_service, service.name)) { enabled ->
                                    pinned = if (enabled) pinned + key else pinned - key
                                    MonetSUSettings.getPreferences().edit()
                                        .putStringSet("pinned_accessibility_services", pinned).apply()
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val accessibility = getSystemService(AccessibilityManager::class.java)
        val enabled = accessibility.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .mapTo(mutableSetOf()) { it.id }
        services = accessibility.installedAccessibilityServiceList.orEmpty().mapNotNull { info ->
            val service = info.resolveInfo?.serviceInfo ?: return@mapNotNull null
            Service(info.resolveInfo.loadLabel(packageManager).toString(),
                service.applicationInfo.loadLabel(packageManager).toString(),
                ComponentName(service.packageName, service.name), info.id in enabled, service.applicationInfo)
        }.sortedWith(compareByDescending<Service> { it.enabled }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }
}

internal fun Activity.openAccessibilitySettings(component: ComponentName? = null) {
    val settings = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
    component?.let {
        settings.putExtra(":settings:fragment_args_key", it.flattenToString())
        settings.putExtra(":settings:show_fragment_args", Bundle().apply {
            putString(":settings:fragment_args_key", it.flattenToString())
        })
    }
    runCatching { startActivity(settings) }
}
