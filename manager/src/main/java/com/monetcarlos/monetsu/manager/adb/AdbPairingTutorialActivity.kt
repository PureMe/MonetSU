// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.manager.adb

import android.app.NotificationManager
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.monetcarlos.monetsu.manager.R
import com.monetcarlos.monetsu.manager.*

class AdbPairingTutorialActivity : LocalizedActivity() {
    private var ready by mutableStateOf(false)


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(ComposeView(this).apply { setContent {
            val stage by PairingStatus.phase.collectAsState()
            Page(stringResource(R.string.ms_pair_title),::finish) {
                Block {
                    Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(13.dp)) {
                        if (stage == PairingStatus.Phase.PAIRED) {
                            Label(stringResource(R.string.notification_adb_pairing_succeed_title), 19, weight = FontWeight.SemiBold)
                            Label(stringResource(R.string.notification_adb_pairing_succeed_text), 15, muted())
                            Action(stringResource(R.string.ms_return_home), Modifier.fillMaxWidth(), true) { finish() }
                            Action(stringResource(R.string.ms_pair_again), Modifier.fillMaxWidth()) { search() }
                        } else if (!ready) {
                            Label(stringResource(R.string.ms_allow_notifications),19,weight=FontWeight.SemiBold)
                            Label(stringResource(R.string.ms_notification_hint),15,muted())
                            Action(stringResource(R.string.ms_notification_settings),Modifier.fillMaxWidth(),true) {
                                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName))
                            }
                        } else {
                            val title = when (stage) {
                                PairingStatus.Phase.SEARCHING -> R.string.ms_pair_waiting
                                PairingStatus.Phase.CODE_FOUND -> R.string.notification_adb_pairing_service_found_title
                                PairingStatus.Phase.CONNECTING -> R.string.notification_adb_pairing_working_title
                                PairingStatus.Phase.FAILED -> R.string.notification_adb_pairing_failed_title
                                else -> R.string.ms_pair_ready
                            }
                            Label(stringResource(title), 19, weight = FontWeight.SemiBold)
                            Label(stringResource(R.string.ms_pair_step_wifi))
                            Label(stringResource(R.string.ms_pair_step_code))
                            Label(stringResource(R.string.ms_pair_step_submit))
                            Action(stringResource(R.string.ms_open_developer),Modifier.fillMaxWidth(),true) {
                                runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                                    .putExtra(":settings:fragment_args_key","toggle_adb_wireless")) }
                                    .onFailure { Toast.makeText(context,getString(R.string.ms_enable_developer),Toast.LENGTH_SHORT).show() }
                            }
                            if (stage != PairingStatus.Phase.CONNECTING && stage != PairingStatus.Phase.CODE_FOUND) {
                                Action(stringResource(R.string.ms_scan_again), Modifier.fillMaxWidth()) { search() }
                            }
                        }
                    }
                }
            }
        } })
    }
    private fun search() {
        val started = runCatching { startForegroundService(AdbPairingService.startIntent(this)) != null }.getOrDefault(false)
        if (!started) Toast.makeText(this, R.string.ms_pair_start_failed, Toast.LENGTH_LONG).show()
    }
    override fun onResume() {
        super.onResume()
        val nm = getSystemService(NotificationManager::class.java)
        val channel = nm.getNotificationChannel(AdbPairingService.notificationChannel)
        ready = nm.areNotificationsEnabled() && channel?.importance != NotificationManager.IMPORTANCE_NONE
        if (ready && PairingStatus.phase.value == PairingStatus.Phase.READY) search()
    }
}
