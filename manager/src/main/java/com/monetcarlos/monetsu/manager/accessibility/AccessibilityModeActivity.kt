package com.monetcarlos.monetsu.manager.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.os.Bundle
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.monetcarlos.monetsu.manager.*
import com.monetcarlos.monetsu.manager.R

class AccessibilityModeActivity : SubpageActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showSubpage {
            val service by MonetSUAccessibilityService.connection.collectAsState()
            Page(stringResource(R.string.ms_accessibility_mode), ::returnToParent) {
                Label(stringResource(if (service == null) R.string.ms_accessibility_disabled
                    else R.string.ms_running), 19)
                Label(stringResource(R.string.ms_accessibility_mode_description), 15, muted())
                Label(stringResource(R.string.ms_accessibility_mode_scope), 15, muted())
                if (service == null) {
                    Action(stringResource(R.string.ms_accessibility_settings), Modifier.fillMaxWidth(), primary = true) {
                        openAccessibilitySettings(ComponentName(this@AccessibilityModeActivity,
                            MonetSUAccessibilityService::class.java))
                    }
                } else {
                    Block {
                        Line(stringResource(R.string.ms_accessibility_recents)) {
                            runAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
                        }
                        Rule()
                        Line(stringResource(R.string.ms_accessibility_notifications)) {
                            runAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
                        }
                        Rule()
                        Line(stringResource(R.string.ms_accessibility_quick_settings)) {
                            runAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
                        }
                    }
                    Action(stringResource(R.string.ms_stop_service), Modifier.fillMaxWidth(), danger = true) {
                        MonetSUAccessibilityService.connection.value?.disableSelf()
                    }
                }
            }
        }
    }

    private fun runAction(action: Int) {
        val handled = MonetSUAccessibilityService.connection.value?.performGlobalAction(action) == true
        if (!handled) Toast.makeText(this, R.string.ms_accessibility_action_unavailable, Toast.LENGTH_SHORT).show()
    }
}
