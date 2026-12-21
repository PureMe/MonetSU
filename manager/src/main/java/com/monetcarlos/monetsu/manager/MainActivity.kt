package com.monetcarlos.monetsu.manager

import android.content.*
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.lifecycleScope
import com.kyant.backdrop.backdrops.*
import com.monetcarlos.monetsu.MonetSU
import com.monetcarlos.monetsu.MonetSUApiConstants
import com.monetcarlos.monetsu.manager.adb.*
import com.monetcarlos.monetsu.manager.authorization.AuthorizationManager
import com.monetcarlos.monetsu.RuntimeLog
import com.monetcarlos.monetsu.manager.diagnostics.CrashLogActivity
import com.monetcarlos.monetsu.manager.diagnostics.Diagnostics
import com.monetcarlos.monetsu.manager.diagnostics.RuntimeLogsActivity
import com.monetcarlos.monetsu.manager.glass.*
import com.monetcarlos.monetsu.manager.ktx.*
import com.monetcarlos.monetsu.manager.receiver.BootCompleteReceiver
import com.monetcarlos.monetsu.manager.shell.ShellTutorialActivity
import com.monetcarlos.monetsu.manager.starter.*
import com.monetcarlos.monetsu.manager.utils.AppIconCache
import kotlinx.coroutines.*

private data class Client(val name:String, val pkg:String, val uid:Int, val icon:ImageBitmap?, val granted:Boolean)
private val blue = Color(0xff007aff)

private enum class Appearance(@StringRes val label: Int, val nightMode: Int) {
    LIGHT(R.string.ms_light, AppCompatDelegate.MODE_NIGHT_NO),
    DARK(R.string.ms_dark, AppCompatDelegate.MODE_NIGHT_YES),
    SYSTEM(R.string.ms_follow_system, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
}

private enum class Sheet(@StringRes val title: Int) {
    APPEARANCE(R.string.ms_appearance),
    LANGUAGE(R.string.ms_language),
    STOP(R.string.ms_stop_service),
    COMPUTER(R.string.ms_computer_start),
    ROOT(R.string.ms_root_start),
    WIRELESS(R.string.ms_wireless_start),
    STARTUP_OPTIONS(R.string.ms_start_methods),
    ABOUT(R.string.ms_about),
    LICENSES(R.string.ms_licenses)
}

private data class RunningService(val uid: Int, val apiVersion: Int) {
    val launchMode: String
        get() = when (uid) {
            0 -> "Root"
            2000 -> "ADB"
            else -> "UID $uid"
        }
}

class MainActivity : LocalizedActivity() {
    private var tab by mutableIntStateOf(0)
    private var loggingEnabled by mutableStateOf(true)
    private var appearance by mutableStateOf(Appearance.SYSTEM)
    private var sheet by mutableStateOf<Sheet?>(null)
    private var licenseName by mutableStateOf<String?>(null)
    private var service by mutableStateOf<RunningService?>(null)
    private var clients by mutableStateOf<List<Client>>(emptyList())
    private var loadFailed by mutableStateOf(false)
    private var query by mutableStateOf("")
    private var refreshJob:Job? = null
    private val connected = MonetSU.OnBinderReceivedListener {
        RuntimeLog.add("Service connected")
        reload()
    }
    private val disconnected = MonetSU.OnBinderDeadListener {
        RuntimeLog.add("Service disconnected")
        reload()
    }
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
            toast(getString(R.string.ms_copied_link))
        }
    }

    private fun openSuperMonet() {
        val launch = packageManager.getLaunchIntentForPackage(superMonet)
        if (launch == null) {
            openWebLink(releases, getString(R.string.ms_gitee_releases))
            return
        }
        try {
            startActivity(launch)
        } catch (_: ActivityNotFoundException) {
            toast(getString(R.string.ms_super_open_failed))
        }
    }

    private fun toast(s:String) = Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
    private fun reload() {
        refreshJob?.cancel()
        refreshJob = lifecycleScope.launch {
            loadFailed = false
            if (!MonetSU.pingBinder()) { service = null; clients = emptyList(); return@launch }
            try {
                val current = RunningService(MonetSU.getUid(), MonetSU.getVersion())
                service = current
                val root = current.uid == 0
                MonetSUSettings.setLastLaunchMode(if(root) MonetSUSettings.LaunchMethod.ROOT else MonetSUSettings.LaunchMethod.ADB)
                clients = withContext(Dispatchers.IO) {
                    Diagnostics.readServiceLog()
                    AuthorizationManager.getPackages().mapNotNull { pi ->
                        val ai = pi.applicationInfo ?: return@mapNotNull null
                        val icon = runCatching { AppIconCache.getOrLoadBitmap(this@MainActivity,ai,ai.uid/100000,120)?.asImageBitmap() }.getOrNull()
                        Client(ai.loadLabel(packageManager).toString(),pi.packageName,ai.uid,icon,AuthorizationManager.granted(ai.uid))
                    }.sortedBy { it.name.lowercase() }
                }
            } catch(e:CancellationException) { throw e }
            catch(e:Exception) { clients = emptyList(); loadFailed = true }
        }
    }

    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        tab = state?.getInt("tab") ?: 0
        loggingEnabled = Diagnostics.isLoggingEnabled()
        appearance = Appearance.entries.first { it.nightMode == MonetSUSettings.getNightMode() }
        onBackPressedDispatcher.addCallback(this) {
            if(sheet != null) dismissSheet() else if(tab!=0) tab=0 else finish()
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
                                Label(stringResource(listOf(R.string.app_name, R.string.ms_authorization, R.string.ms_settings)[page]),34,weight=FontWeight.Bold,modifier=Modifier.weight(1f))
                                if(page==1) LiquidIconButton(rememberCanvasBackdrop { drawRect(scene) },stringResource(R.string.ms_refresh),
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
        sheet?.let { Detail(it) }
    }

    @Composable private fun Home() {
        val activeService = service
        Column(verticalArrangement=Arrangement.spacedBy(16.dp)) {
            Block {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Label(
                        stringResource(if (activeService != null) R.string.ms_running else R.string.ms_stopped),
                        21,
                        weight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    if (activeService != null) Action(stringResource(R.string.ms_stop)) { sheet = Sheet.STOP }
                }
                ServiceDetails(activeService)
                Rule()
                Line(stringResource(R.string.ms_authorization),if (activeService != null) stringResource(R.string.ms_authorized_count, clients.count { it.granted }) else stringResource(R.string.ms_manage_after_start)) { tab=1 }
            }
            if (activeService == null) {
                Block {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        WirelessStartup(serviceRunning = false)
                    }
                }
            } else {
                Block {
                    Line(stringResource(R.string.ms_start_methods), stringResource(R.string.ms_start_methods_detail)) {
                        sheet = Sheet.STARTUP_OPTIONS
                    }
                }
            }
            Block {
                if (activeService == null) {
                    ComputerAndRoot()
                    Rule()
                }
                Line(stringResource(R.string.ms_terminal),stringResource(R.string.ms_terminal_subtitle)) { startActivity(Intent(this@MainActivity,ShellTutorialActivity::class.java)) }
                Rule()
                Line(stringResource(R.string.ms_super_tools),if(hasSuperMonet) stringResource(R.string.ms_open_super) else stringResource(R.string.ms_download_super), click = ::openSuperMonet)
                if (loggingEnabled) {
                    Rule()
                    Line(stringResource(R.string.ms_live_log)) {
                        startActivity(Intent(this@MainActivity, RuntimeLogsActivity::class.java))
                    }
                }
            }
        }
    }

    @Composable
    private fun WirelessStartup(serviceRunning: Boolean) {
        Label(stringResource(R.string.ms_wireless_debugging), 19, weight = FontWeight.SemiBold)
        if (!serviceRunning) Label(stringResource(R.string.ms_wireless_hint), 15, muted())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Action(stringResource(R.string.ms_pair), Modifier.weight(1f)) {
                dismissSheet()
                startActivity(Intent(this@MainActivity, AdbPairingTutorialActivity::class.java))
            }
            val action = if (serviceRunning) R.string.ms_restart else R.string.ms_start
            Action(stringResource(action), Modifier.weight(1f), true) { sheet = Sheet.WIRELESS }
        }
    }

    @Composable
    private fun ComputerAndRoot() {
        Line(stringResource(R.string.ms_computer_start), stringResource(R.string.ms_computer_subtitle)) {
            sheet = Sheet.COMPUTER
        }
        Rule()
        Line(stringResource(R.string.ms_root_start), stringResource(R.string.ms_root_subtitle)) {
            sheet = Sheet.ROOT
        }
    }

    @Composable
    private fun ServiceDetails(activeService: RunningService?) {
        val official = (application as MonetSUApplication).signatureStatus == AppSignature.MONETCARLOS
        val mode = if (activeService != null) {
            stringResource(R.string.ms_service_mode, activeService.launchMode)
        } else {
            when (MonetSUSettings.getLastLaunchMode()) {
                MonetSUSettings.LaunchMethod.ROOT -> stringResource(R.string.ms_service_mode_last, "Root")
                MonetSUSettings.LaunchMethod.ADB -> stringResource(R.string.ms_service_mode_last, "ADB")
                else -> stringResource(R.string.ms_service_mode_idle)
            }
        }
        val warningColor = if (isSystemInDarkTheme()) Color(0xFFFFB4A7) else Color(0xFF9F2E26)
        Column(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Label(stringResource(R.string.ms_app_version, BuildConfig.VERSION_NAME), 14, muted())
            Label(stringResource(R.string.ms_android_version, Build.VERSION.RELEASE, Build.VERSION.SDK_INT), 14, muted())
            Label(mode, 14, muted())
            val api = activeService?.apiVersion ?: MonetSUApiConstants.SERVER_VERSION
            Label(stringResource(R.string.ms_compat_api, api), 14, muted())
            Label(
                stringResource(if (official) R.string.ms_signature_safe else R.string.ms_signature_third_party),
                14,
                if (official) muted() else warningColor,
                FontWeight.Medium
            )
        }
    }

    private fun LazyListScope.apps() {
        if (service == null) {
            item {
                Block {
                    Line(stringResource(R.string.ms_stopped), stringResource(R.string.ms_return_choose_start)) {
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
                    decorationBox={ inner -> if(query.isEmpty()) Label(stringResource(R.string.ms_search_apps),16,muted()); inner() })
                if(query.isNotEmpty()) Box(Modifier.clickable { query="" }) { Glyph("close",muted(),18) }
            }
        }
        val list = clients.filter { it.name.contains(query,true)||it.pkg.contains(query,true) }
        item { Label(if (loadFailed) stringResource(R.string.ms_load_failed) else stringResource(R.string.ms_authorization_summary, clients.count { it.granted }, clients.size),14,muted(),
            modifier=Modifier.clickable { reload() }.padding(start=6.dp)) }
        if(list.isEmpty() && !loadFailed) item { Label(stringResource(if (query.isBlank()) R.string.ms_clients_empty else R.string.ms_search_empty),16,muted(),modifier=Modifier.padding(8.dp)) }
        items(list,key={"${it.uid}/${it.pkg}"}) { c ->
            Row(Modifier.fillMaxWidth().background(paper(),cardShape).padding(16.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                if(c.icon!=null) Image(c.icon,null,Modifier.size(44.dp)) else Tile("app_grid",blue)
                Column(Modifier.weight(1f)) {
                    Label(c.name,17,weight=FontWeight.Medium,lines=1)
                    Label(c.pkg,12,muted(),lines=2)
                    if(c.uid/100000!=0) Label(stringResource(R.string.ms_user_number, c.uid / 100000),12,accent())
                }
                Switch(c.granted,c.name) { enabled ->
                    lifecycleScope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                AuthorizationManager.setGranted(c.uid,enabled)
                            }
                        } catch(e:Exception) { toast(getString(R.string.ms_permission_update_failed)) }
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
                Line(stringResource(R.string.ms_appearance), stringResource(appearance.label)) { sheet = Sheet.APPEARANCE }
                Rule()
                val language = AppLanguage.current(this@MainActivity)
                Line(stringResource(R.string.ms_language), language.displayName(stringResource(R.string.ms_follow_system))) {
                    sheet = Sheet.LANGUAGE
                }
            }
            Block {
                Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Label(stringResource(R.string.ms_autostart),17,weight=FontWeight.Medium)
                        Label(stringResource(R.string.ms_autostart_hint),13,muted())
                    }
                    Switch(auto,stringResource(R.string.ms_autostart)) { packageManager.setComponentEnabled(boot,it); auto=packageManager.isComponentEnabled(boot,false) }
                }
                Rule()
                Line(stringResource(R.string.ms_developer_options),stringResource(R.string.ms_developer_hint)) { developerOptions() }
            }
            Block {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Label(stringResource(R.string.ms_live_log_toggle), 17, modifier = Modifier.weight(1f))
                    Switch(loggingEnabled, stringResource(R.string.ms_live_log_toggle)) { enabled ->
                        Diagnostics.setLoggingEnabled(enabled)
                        loggingEnabled = enabled
                        lifecycleScope.launch(Dispatchers.IO) { Diagnostics.readServiceLog() }
                    }
                }
                Rule()
                Line(stringResource(R.string.ms_crash_log)) {
                    startActivity(Intent(this@MainActivity, CrashLogActivity::class.java))
                }
            }
            Block {
                Line(stringResource(R.string.ms_about),BuildConfig.VERSION_NAME) { sheet = Sheet.ABOUT }
                Rule()
                Line(stringResource(R.string.ms_licenses)) { sheet = Sheet.LICENSES }
            }
        }
    }

    @Composable
    private fun <T> ChoiceOptions(
        options: List<T>,
        selected: T,
        label: @Composable (T) -> String,
        onSelect: (T) -> Unit
    ) {
        Column(Modifier.fillMaxWidth().selectableGroup()) {
            options.forEach { option ->
                val isSelected = option == selected
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .selectable(isSelected, role = Role.RadioButton) { onSelect(option) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Label(label(option), modifier = Modifier.weight(1f))
                    if (isSelected) Glyph("check", accent(), 20)
                }
            }
        }
    }

    private fun dismissSheet() {
        sheet = null
        licenseName = null
    }

    private fun developerOptions() {
        try { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).putExtra(":settings:fragment_args_key","toggle_adb_wireless")) }
        catch(e:ActivityNotFoundException) { toast(getString(R.string.ms_enable_developer)) }
    }

    @Composable private fun Detail(current: Sheet) {
        Dialog({dismissSheet()}) {
            Block {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(15.dp)) {
                    Label(licenseName ?: stringResource(current.title), 22, weight = FontWeight.Bold)
                    when(current) {
                        Sheet.APPEARANCE -> ChoiceOptions(
                            Appearance.entries, appearance,
                            label = { stringResource(it.label) }
                        ) { option ->
                            dismissSheet()
                            if (option != appearance) {
                                appearance = option
                                MonetSUSettings.setNightMode(this@MainActivity, option.nightMode)
                            }
                        }
                        Sheet.LANGUAGE -> {
                            val current = AppLanguage.current(this@MainActivity)
                            ChoiceOptions(AppLanguage.entries, current, { it.displayName(stringResource(R.string.ms_follow_system)) }) { option ->
                                dismissSheet()
                                if (option != current) option.applyTo(this@MainActivity)
                            }
                        }
                        Sheet.STOP -> {
                            Label(stringResource(R.string.ms_stop_hint),15,muted())
                            Action(stringResource(R.string.ms_stop),Modifier.fillMaxWidth(),danger=true) { dismissSheet(); runCatching { MonetSU.exit() }.onFailure { toast(getString(R.string.ms_stop_failed)) } }
                        }
                        Sheet.COMPUTER -> {
                            Label(stringResource(R.string.ms_computer_details),15,muted())
                            Label(Starter.adbCommand,14,accent())
                            Action(stringResource(R.string.ms_copy_command),Modifier.fillMaxWidth(),true) {
                                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("MonetSU",Starter.adbCommand))
                                toast(getString(R.string.ms_command_copied)); dismissSheet()
                            }
                        }
                        Sheet.ROOT -> {
                            Label(stringResource(R.string.ms_root_details),15,muted())
                            Action(stringResource(R.string.ms_continue_start),Modifier.fillMaxWidth(),true) {
                                dismissSheet()
                                startActivity(Intent(this@MainActivity,StarterActivity::class.java).putExtra(StarterActivity.EXTRA_IS_ROOT,true))
                            }
                        }
                        Sheet.STARTUP_OPTIONS -> {
                            WirelessStartup(serviceRunning = service != null)
                            Rule()
                            Block { ComputerAndRoot() }
                        }
                        Sheet.WIRELESS -> {
                            Label(stringResource(R.string.ms_wireless_discovery),15,muted())
                            Action(stringResource(R.string.ms_developer_options),Modifier.fillMaxWidth(),true) { developerOptions() }
                            DisposableEffect(Unit) {
                                val scan = AdbMdns(this@MainActivity,AdbMdns.TLS_CONNECT) { port ->
                                    if(sheet == Sheet.WIRELESS && port in 1..65535) {
                                        dismissSheet()
                                        startActivity(Intent(this@MainActivity,StarterActivity::class.java)
                                            .putExtra(StarterActivity.EXTRA_IS_ROOT,false).putExtra(StarterActivity.EXTRA_HOST,"127.0.0.1")
                                            .putExtra(StarterActivity.EXTRA_PORT,port))
                                    }
                                }
                                runCatching { scan.start() }.onFailure { toast(getString(R.string.ms_discovery_failed)) }
                                onDispose { runCatching { scan.stop() } }
                            }
                        }
                        Sheet.ABOUT -> {
                            Image(
                                painterResource(R.drawable.ic_launcher),
                                contentDescription = null,
                                modifier = Modifier.align(Alignment.CenterHorizontally).size(64.dp)
                            )
                            Label("MonetSU  ${BuildConfig.VERSION_NAME}", 17)
                            val author = stringResource(R.string.app_author)
                            Action(author, Modifier.fillMaxWidth()) {
                                openWebLink(android.net.Uri.parse("https://www.coolapk.com/u/9021855"), author)
                            }
                            Label(stringResource(R.string.ms_about_details),15,muted())
                            Action(stringResource(R.string.ms_github), Modifier.fillMaxWidth()) {
                                openWebLink(
                                    android.net.Uri.parse("https://github.com/monetcarlos2026/MonetSU"),
                                    getString(R.string.ms_github)
                                )
                            }
                        }
                        Sheet.LICENSES -> {
                            val document = licenseName
                            if (document == null) {
                                Label(stringResource(R.string.ms_license_intro), 15, muted())
                                listOf("NOTICE", "Apache-2.0", "API-MIT", "AndroidLiquidGlass").forEach { id ->
                                    Action(id, Modifier.fillMaxWidth()) { licenseName = id }
                                }
                            } else {
                                Label(remember(document) {
                                    assets.open("licenses/$document.txt").bufferedReader().use { it.readText() }
                                }, 13)
                            }
                        }
                    }
                    Action(stringResource(R.string.ms_close),Modifier.fillMaxWidth()) { dismissSheet() }
                }
            }
        }
    }
}
