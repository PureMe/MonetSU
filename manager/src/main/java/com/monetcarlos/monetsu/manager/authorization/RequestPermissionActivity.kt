// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.manager.authorization

import android.content.pm.ApplicationInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.monetcarlos.monetsu.MonetSU
import com.monetcarlos.monetsu.MonetSUApiConstants.*
import com.monetcarlos.monetsu.manager.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class RequestPermissionActivity : ComponentActivity() {
    private var sent = false
    private fun decide(allow:Boolean, once:Boolean=true) {
        if (sent) return
        sent = true
        val data = Bundle().apply {
            putBoolean(REQUEST_PERMISSION_REPLY_ALLOWED, allow)
            putBoolean(REQUEST_PERMISSION_REPLY_IS_ONETIME, once)
        }
        runCatching {
            MonetSU.dispatchPermissionConfirmationResult(intent.getIntExtra("uid",-1),
                intent.getIntExtra("pid",-1),intent.getIntExtra("requestCode",-1),data)
        }
        finish()
    }
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        val ai = intent.getParcelableExtra<ApplicationInfo>("applicationInfo")
        if(ai==null || ai.uid!=intent.getIntExtra("uid",-1) || intent.getIntExtra("pid",-1)<=0) { finish(); return }
        setFinishOnTouchOutside(false)
        onBackPressedDispatcher.addCallback(this) { decide(false) }
        lifecycleScope.launch {
            var attempts = 0
            while(!MonetSU.pingBinder() && attempts++<50) delay(100)
            if(!MonetSU.pingBinder()) { finish(); return@launch }
            val mode = runCatching { if (MonetSU.getUid()==0) "Root" else "ADB" }.getOrElse { finish(); return@launch }
            val name = runCatching { ai.loadLabel(packageManager).toString().lineSequence().first().take(60) }.getOrDefault(ai.packageName)
            setContentView(ComposeView(this@RequestPermissionActivity).apply {
                filterTouchesWhenObscured = true
                setContent {
                    Block {
                        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                            verticalArrangement=Arrangement.spacedBy(12.dp)) {
                            Label("MonetSU",15,accent(),FontWeight.SemiBold)
                            Label("允许「$name」使用服务？",21,weight=FontWeight.Bold,lines=3)
                            Label(ai.packageName,13,muted())
                            Label("此应用将能以 ${mode} 权限执行命令、读取数据和更改系统设置。请仅授权你信任的应用。",15)
                            Action("始终允许",Modifier.fillMaxWidth(),true) { decide(true,false) }
                            Action("仅本次允许",Modifier.fillMaxWidth()) { decide(true) }
                            Action("拒绝",Modifier.fillMaxWidth()) { decide(false) }
                        }
                    }
                }
            })
            window.setLayout((resources.displayMetrics.widthPixels*.9f).toInt().coerceAtMost((420*resources.displayMetrics.density).toInt()),-2)
        }
    }
}
