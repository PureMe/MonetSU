// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.manager.adb

import android.app.NotificationManager
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.monetcarlos.monetsu.manager.*

class AdbPairingTutorialActivity : ComponentActivity() {
    private var ready by mutableStateOf(false)
    private var searching by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(ComposeView(this).apply { setContent {
            Page("无线配对",::finish) {
                Block {
                    Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(13.dp)) {
                        if (!ready) {
                            Label("允许发送通知",19,weight=FontWeight.SemiBold)
                            Label("配对时需要在 MonetSU 通知中输入系统显示的六位配对码。",15,muted())
                            Action("打开通知设置",Modifier.fillMaxWidth(),true) {
                                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName))
                            }
                        } else {
                            Label(if(searching) "正在等待配对码" else "准备配对",19,weight=FontWeight.SemiBold)
                            Label("1  连接 Wi-Fi，在开发者选项中打开无线调试。")
                            Label("2  选择「使用配对码配对设备」，保持弹窗开启。")
                            Label("3  下拉通知栏，在 MonetSU 通知中输入六位配对码。配对成功后，回到首页点「启动」。")
                            Action("打开开发者选项",Modifier.fillMaxWidth(),true) {
                                runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                                    .putExtra(":settings:fragment_args_key","toggle_adb_wireless")) }
                                    .onFailure { Toast.makeText(context,"请先开启开发者选项",Toast.LENGTH_SHORT).show() }
                            }
                            Action("重新搜索",Modifier.fillMaxWidth()) { search() }
                        }
                    }
                }
            }
        } })
    }
    private fun search() {
        searching = runCatching { startForegroundService(AdbPairingService.startIntent(this))!=null }.getOrDefault(false)
        if(!searching) Toast.makeText(this,"无法启动配对，请检查后台运行权限",Toast.LENGTH_LONG).show()
    }
    override fun onResume() {
        super.onResume()
        val nm = getSystemService(NotificationManager::class.java)
        val channel = nm.getNotificationChannel(AdbPairingService.notificationChannel)
        ready = nm.areNotificationsEnabled() && channel?.importance != NotificationManager.IMPORTANCE_NONE
        if (ready && !searching) search()
    }
}
