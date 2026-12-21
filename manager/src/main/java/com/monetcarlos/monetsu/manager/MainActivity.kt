package com.monetcarlos.monetsu.manager

import android.content.*
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.lifecycleScope
import com.kyant.backdrop.backdrops.*
import com.monetcarlos.monetsu.MonetSU
import com.monetcarlos.monetsu.manager.adb.*
import com.monetcarlos.monetsu.manager.authorization.AuthorizationManager
import com.monetcarlos.monetsu.manager.glass.*
import com.monetcarlos.monetsu.manager.ktx.*
import com.monetcarlos.monetsu.manager.receiver.BootCompleteReceiver
import com.monetcarlos.monetsu.manager.shell.ShellTutorialActivity
import com.monetcarlos.monetsu.manager.starter.*
import com.monetcarlos.monetsu.manager.utils.AppIconCache
import kotlinx.coroutines.*

private data class Client(val name:String, val pkg:String, val uid:Int, val icon:ImageBitmap?, val granted:Boolean)
private val blue = Color(0xff007aff)
private val orange = Color(0xffff9226)

private enum class Appearance(val label: String, val nightMode: Int) {
    LIGHT("浅色", AppCompatDelegate.MODE_NIGHT_NO),
    DARK("深色", AppCompatDelegate.MODE_NIGHT_YES),
    SYSTEM("跟随系统", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
}

class MainActivity : ComponentActivity() {
    private var tab by mutableIntStateOf(0)
    private var appearance by mutableStateOf(Appearance.SYSTEM)
    private var sheet by mutableStateOf("")
    private var status by mutableStateOf("")
    private var clients by mutableStateOf<List<Client>>(emptyList())
    private var error by mutableStateOf("")
    private var query by mutableStateOf("")
    private var refreshJob:Job? = null
    private val connected = MonetSU.OnBinderReceivedListener { reload() }
    private val disconnected = MonetSU.OnBinderDeadListener { reload() }
    private val boot by lazy { ComponentName(this, BootCompleteReceiver::class.java) }
    private val hdr by lazy { GlassHdr(this) }

    private val superMonet = "com.monetcarlos.supermonet"
    private val releases = android.net.Uri.parse("https://gitee.com/monetcarlos/super-monet-catalog/releases")
    private var hasSuperMonet by mutableStateOf(false)

    private fun openWebLink(uri: android.net.Uri, label: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (_: ActivityNotFoundException) {
            getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText(label, uri.toString()))
            toast("未找到浏览器，已复制链接")
        }
    }

    private fun openSuperMonet() {
        val launch = packageManager.getLaunchIntentForPackage(superMonet)
        if (launch == null) {
            openWebLink(releases, "Gitee 发行页")
            return
        }
        try {
            startActivity(launch)
        } catch (_: ActivityNotFoundException) {
            toast("超级莫奈暂时无法打开")
        }
    }

    private fun toast(s:String) = Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
    private fun reload() {
        refreshJob?.cancel()
        refreshJob = lifecycleScope.launch {
            error = ""
            if (!MonetSU.pingBinder()) { status=""; clients=emptyList(); return@launch }
            try {
                val root = MonetSU.getUid()==0
                status = (if(root) "Root" else "ADB") + "  ·  API " + MonetSU.getVersion()
                MonetSUSettings.setLastLaunchMode(if(root) MonetSUSettings.LaunchMethod.ROOT else MonetSUSettings.LaunchMethod.ADB)
                clients = withContext(Dispatchers.IO) {
                    AuthorizationManager.getPackages().mapNotNull { pi ->
                        val ai = pi.applicationInfo ?: return@mapNotNull null
                        val icon = runCatching { AppIconCache.getOrLoadBitmap(this@MainActivity,ai,ai.uid/100000,120)?.asImageBitmap() }.getOrNull()
                        Client(ai.loadLabel(packageManager).toString(),pi.packageName,ai.uid,icon,AuthorizationManager.granted(ai.uid))
                    }.sortedBy { it.name.lowercase() }
                }
            } catch(e:CancellationException) { throw e }
            catch(e:Exception) { clients=emptyList(); error="暂时无法读取应用，点此重试" }
        }
    }

    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        tab = state?.getInt("tab") ?: 0
        appearance = Appearance.entries.first { it.nightMode == MonetSUSettings.getNightMode() }
        onBackPressedDispatcher.addCallback(this) {
            if(sheet.isNotEmpty()) sheet="" else if(tab!=0) tab=0 else finish()
        }
        setContentView(ComposeView(this).apply { setContent {
            CompositionLocalProvider(LocalGlassHdr provides hdr) { Screen() }
        } })
        MonetSU.addBinderReceivedListenerSticky(connected)
        MonetSU.addBinderDeadListener(disconnected)
    }
    override fun onSaveInstanceState(state:Bundle) { state.putInt("tab",tab); super.onSaveInstanceState(state) }
    override fun onResume() { super.onResume(); hasSuperMonet=packageManager.getLaunchIntentForPackage(superMonet)!=null; hdr.update(true,false); reload() }
    override fun onStop() { hdr.stop(); super.onStop() }
    override fun onDestroy() {
        MonetSU.removeBinderReceivedListener(connected)
        MonetSU.removeBinderDeadListener(disconnected)
        super.onDestroy()
    }

    @Composable private fun Screen() {
        val back = rememberLayerBackdrop()
        val scene = canvasColor()
        val lists = listOf(rememberLazyListState(),rememberLazyListState(),rememberLazyListState())
        Box(Modifier.fillMaxSize().background(scene).systemBarsPadding().imePadding()) {
            Box(Modifier.fillMaxSize().layerBackdrop(back).background(scene)) {
                Crossfade(tab,label="tabs") { page ->
                    LazyColumn(Modifier.fillMaxSize(),state=lists[page],
                        contentPadding=PaddingValues(17.dp,18.dp,17.dp,116.dp),
                        verticalArrangement=Arrangement.spacedBy(15.dp)) {
                        item {
                            Row(Modifier.fillMaxWidth().padding(start=4.dp,bottom=3.dp),
                                verticalAlignment=Alignment.CenterVertically) {
                                Label(listOf("MonetSU","应用授权","设置")[page],34,weight=FontWeight.Bold,modifier=Modifier.weight(1f))
                                if(page==1) LiquidIconButton(rememberCanvasBackdrop { drawRect(scene) },"刷新",
                                    isSystemInDarkTheme(),::reload) { Glyph("refresh") }
                            }
                        }
                        when(page) {
                            0 -> item { Home() }
                            1 -> apps()
                            2 -> item { Preferences() }
                        }
                    }
                }
            }
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(94.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent,scene.copy(alpha=.8f)))))
            Dock(tab,{tab=it},back,Modifier.align(Alignment.BottomCenter).padding(bottom=12.dp)
                .widthIn(max=344.dp).fillMaxWidth(.84f))
        }
        if(sheet.isNotEmpty()) Detail()
    }

    @Composable private fun Home() {
        val live=status.isNotEmpty()
        Column(verticalArrangement=Arrangement.spacedBy(16.dp)) {
            Block {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Label(if(live) "服务运行中" else "服务未启动",21,weight=FontWeight.SemiBold)
                        Label(if(live) status else "选择下方任一方式启动",14,muted())
                    }
                    if(live) Action("停止") { sheet="停止服务" }
                }
                Rule()
                Line("应用授权",if(live) "已授权 ${clients.count {it.granted}} 个应用" else "启动后管理应用权限") { tab=1 }
            }
            Block {
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(13.dp)) {
                    Label("无线调试", 19, weight = FontWeight.SemiBold)
                    Label("首次使用请先配对。重启手机后，重新打开无线调试即可再次启动。",15,muted())
                    Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        Action("配对",Modifier.weight(1f)) { startActivity(Intent(this@MainActivity,AdbPairingTutorialActivity::class.java)) }
                        Action(if(live) "重新启动" else "启动",Modifier.weight(1f),true) { sheet="无线启动" }
                    }
                }
            }
            Block {
                Line("电脑启动","复制 ADB 启动命令") { sheet="电脑启动" }
                Rule()
                Line("Root 启动","适用于已获取 Root 权限的设备") { sheet="Root 启动" }
                Rule()
                Line("终端工具","导出 rish 和运行文件") { startActivity(Intent(this@MainActivity,ShellTutorialActivity::class.java)) }
                Rule()
                Line("超级工具",if(hasSuperMonet) "打开超级莫奈" else "前往 Gitee 下载超级莫奈", click = ::openSuperMonet)
            }
        }
    }

    private fun LazyListScope.apps() {
        if(status.isBlank()) {
            item {
                Block {
                    Line("服务未启动", "返回首页选择启动方式", leading = { Tile("flash", orange) }) {
                        tab = 0
                    }
                }
            }
            return
        }
        item {
            Row(Modifier.fillMaxWidth().background(paper(),CircleShape).padding(14.dp),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                Glyph("search",muted(),20)
                BasicTextField(query,{query=it}, Modifier.weight(1f),singleLine=true,
                    textStyle=TextStyle(color=ink(),fontSize=16.sp),cursorBrush=SolidColor(accent()),
                    decorationBox={ inner -> if(query.isEmpty()) Label("搜索应用或包名",16,muted()); inner() })
                if(query.isNotEmpty()) Box(Modifier.clickable { query="" }) { Glyph("close",muted(),18) }
            }
        }
        val list = clients.filter { it.name.contains(query,true)||it.pkg.contains(query,true) }
        item { Label(error.ifEmpty { "已授权 ${clients.count{it.granted}} 个，共 ${clients.size} 个应用" },14,muted(),
            modifier=Modifier.clickable { reload() }.padding(start=6.dp)) }
        if(list.isEmpty() && error.isEmpty()) item { Label(if(query.isBlank())"尚未发现兼容应用" else "未找到匹配应用",16,muted(),modifier=Modifier.padding(8.dp)) }
        items(list,key={"${it.uid}/${it.pkg}"}) { c ->
            Row(Modifier.fillMaxWidth().background(paper(),cardShape).padding(16.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                if(c.icon!=null) Image(c.icon,null,Modifier.size(44.dp)) else Tile("app_grid",blue)
                Column(Modifier.weight(1f)) {
                    Label(c.name,17,weight=FontWeight.Medium,lines=1)
                    Label(c.pkg,12,muted(),lines=2)
                    if(c.uid/100000!=0) Label("用户 ${c.uid/100000}",12,accent())
                }
                Switch(c.granted,c.name) { enabled ->
                    lifecycleScope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                AuthorizationManager.setGranted(c.uid,enabled)
                            }
                        } catch(e:Exception) { toast("权限更新失败") }
                        reload()
                    }
                }
            }
        }
    }

    @Composable private fun Preferences() {
        var auto by remember { mutableStateOf(packageManager.isComponentEnabled(boot,false)) }
        Column(verticalArrangement=Arrangement.spacedBy(16.dp)) {
            Block {
                Line("外观", appearance.label) { sheet = "外观" }
            }
            Block {
                Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Label("开机自动启动",17,weight=FontWeight.Medium)
                        Label("尝试 Root 或打开无线调试，受系统限制",13,muted())
                    }
                    Switch(auto,"开机自动启动") { packageManager.setComponentEnabled(boot,it); auto=packageManager.isComponentEnabled(boot,false) }
                }
                Rule()
                Line("开发者选项","管理无线调试和 USB 调试") { developerOptions() }
            }
            Block {
                Line("关于 MonetSU",BuildConfig.VERSION_NAME) { sheet="关于 MonetSU" }
                Rule()
                Line("开源许可") { sheet="开源许可" }
            }
        }
    }

    @Composable
    private fun AppearanceOptions() {
        Column(Modifier.fillMaxWidth().selectableGroup()) {
            Appearance.entries.forEach { option ->
                val isSelected = option == appearance
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .selectable(isSelected, role = Role.RadioButton) {
                            sheet = ""
                            if (option != appearance) {
                                appearance = option
                                MonetSUSettings.setNightMode(this@MainActivity, option.nightMode)
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Label(option.label, modifier = Modifier.weight(1f))
                    if (isSelected) Glyph("check", accent(), 20)
                }
            }
        }
    }

    private fun developerOptions() {
        try { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).putExtra(":settings:fragment_args_key","toggle_adb_wireless")) }
        catch(e:ActivityNotFoundException) { toast("请先在系统设置中开启开发者选项") }
    }

    @Composable private fun Detail() {
        Dialog({sheet=""}) {
            Block {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(15.dp)) {
                    Label(sheet,22,weight=FontWeight.Bold)
                    when(sheet) {
                        "外观" -> AppearanceOptions()
                        "停止服务" -> {
                            Label("已授权应用将暂时无法调用 MonetSU，已有的授权记录会保留。",15,muted())
                            Action("停止",Modifier.fillMaxWidth(),danger=true) { sheet=""; runCatching { MonetSU.exit() }.onFailure { toast("停止失败") } }
                        }
                        "电脑启动" -> {
                            Label("开启 USB 调试，连接电脑并接受调试授权。在电脑终端运行以下命令。",15,muted())
                            Label(Starter.adbCommand,14,accent())
                            Action("复制命令",Modifier.fillMaxWidth(),true) {
                                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("MonetSU",Starter.adbCommand))
                                toast("已复制命令"); sheet=""
                            }
                        }
                        "Root 启动" -> {
                            Label("将请求超级用户权限并启动 MonetSU 服务。",15,muted())
                            Action("继续启动",Modifier.fillMaxWidth(),true) {
                                sheet=""
                                startActivity(Intent(this@MainActivity,StarterActivity::class.java).putExtra(StarterActivity.EXTRA_IS_ROOT,true))
                            }
                        }
                        "无线启动" -> {
                            Label("正在查找本机的无线调试服务。请确保已开启无线调试并完成配对。",15,muted())
                            Action("开发者选项",Modifier.fillMaxWidth(),true) { developerOptions() }
                            DisposableEffect(Unit) {
                                val scan = AdbMdns(this@MainActivity,AdbMdns.TLS_CONNECT) { port ->
                                    if(sheet=="无线启动" && port in 1..65535) {
                                        sheet=""
                                        startActivity(Intent(this@MainActivity,StarterActivity::class.java)
                                            .putExtra(StarterActivity.EXTRA_IS_ROOT,false).putExtra(StarterActivity.EXTRA_HOST,"127.0.0.1")
                                            .putExtra(StarterActivity.EXTRA_PORT,port))
                                    }
                                }
                                runCatching { scan.start() }.onFailure { toast("无法搜索无线调试服务") }
                                onDispose { runCatching { scan.stop() } }
                            }
                        }
                        "关于 MonetSU" -> {
                            Image(
                                painterResource(R.drawable.ic_launcher),
                                contentDescription = null,
                                modifier = Modifier.align(Alignment.CenterHorizontally).size(64.dp)
                            )
                            Label("MonetSU  ${BuildConfig.VERSION_NAME}\nMonetCarlos",17,accent())
                            Label("通过无线调试、电脑 ADB 或 Root 启动服务，按应用管理授权。请仅授权你信任的应用。",15,muted())
                            Action("GitHub 仓库", Modifier.fillMaxWidth()) {
                                openWebLink(
                                    android.net.Uri.parse("https://github.com/monetcarlos2026/MonetSU"),
                                    "MonetSU GitHub 仓库"
                                )
                            }
                        }
                        "开源许可" -> {
                            Label("基于 RikkaApps / Shizuku 与 Shizuku-API 修改，界面使用超级莫奈与 Kyant 的 AndroidLiquidGlass 控件。",15,muted())
                            listOf("NOTICE","Apache-2.0","API-MIT","AndroidLiquidGlass").forEach { id ->
                                Action(id,Modifier.fillMaxWidth()) { sheet=id }
                            }
                        }
                        else -> Label(remember(sheet) { assets.open("licenses/$sheet.txt").bufferedReader().use { it.readText() } },13)
                    }
                    Action("关闭",Modifier.fillMaxWidth()) { sheet="" }
                }
            }
        }
    }
}
