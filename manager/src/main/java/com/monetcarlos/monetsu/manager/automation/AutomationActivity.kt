package com.monetcarlos.monetsu.manager.automation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.os.Bundle
import android.os.PersistableBundle
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.monetcarlos.monetsu.manager.*
import com.monetcarlos.monetsu.manager.R

class AutomationActivity : SubpageActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showSubpage {
            var enabled by remember { mutableStateOf(ServiceAutomation.enabled()) }
            var token by remember { mutableStateOf(ServiceAutomation.token()) }
            var action by remember { mutableStateOf(ServiceAction.START) }
            var chooseAction by remember { mutableStateOf(false) }
            Page(stringResource(R.string.ms_automation), ::returnToParent) {
                Label(stringResource(R.string.ms_automation_hint), 15, muted())
                Block {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Label(stringResource(R.string.ms_automation_enable), 17, modifier = Modifier.weight(1f))
                        Switch(enabled, stringResource(R.string.ms_automation_enable)) {
                            ServiceAutomation.setEnabled(this@AutomationActivity, it)
                            enabled = it
                            token = ServiceAutomation.token()
                        }
                    }
                }
                if (enabled) {
                    Block {
                        Line(stringResource(R.string.ms_automation_choose_action), stringResource(action.label)) {
                            chooseAction = true
                        }
                    }
                    val component = ComponentName(this@AutomationActivity, AutomationReceiver::class.java).flattenToString()
                    val extra = ServiceAutomation.TOKEN_EXTRA
                    val secret = token.orEmpty()
                    Block {
                        Line(stringResource(R.string.ms_automation_action), action.action) { copy(action.action) }
                        Rule()
                        Line(stringResource(R.string.ms_adb_activation_package), packageName) { copy(packageName) }
                        Rule()
                        Line(stringResource(R.string.ms_automation_component), component) { copy(component) }
                        Rule()
                        Line(stringResource(R.string.ms_automation_token), "$extra · ••••••••") {
                            copy("$extra:$secret", sensitive = true)
                        }
                        Rule()
                        Line(stringResource(R.string.ms_automation_adb)) {
                            copy("adb shell am broadcast -a ${action.action} -n $component --es $extra $secret",
                                sensitive = true)
                        }
                        Rule()
                        Line(stringResource(R.string.ms_automation_rotate)) {
                            token = ServiceAutomation.rotate(this@AutomationActivity)
                        }
                    }
                }
            }
            if (enabled && chooseAction) {
                Dialog(onDismissRequest = { chooseAction = false }) {
                    val entrance = rememberDialogEntrance()
                    GlassDialogPanel(Modifier.dialogEntrance(entrance)) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Label(stringResource(R.string.ms_automation_choose_action), 22, weight = FontWeight.Bold)
                            ChoiceOptions(ServiceAction.entries, action, { stringResource(it.label) }) {
                                action = it
                                chooseAction = false
                            }
                            Action(stringResource(R.string.ms_close), Modifier.fillMaxWidth()) { chooseAction = false }
                        }
                    }
                }
            }
        }
    }

    private fun copy(text: String, sensitive: Boolean = false) {
        val clip = ClipData.newPlainText(getString(R.string.ms_automation), text)
        if (sensitive) clip.description.extras = PersistableBundle().apply {
            putBoolean("android.content.extra.IS_SENSITIVE", true)
        }
        getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    }
}
