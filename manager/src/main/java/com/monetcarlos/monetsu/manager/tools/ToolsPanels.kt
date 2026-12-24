package com.monetcarlos.monetsu.manager.tools

import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.monetcarlos.monetsu.manager.*
import com.monetcarlos.monetsu.manager.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal class ToolsPanels(private val context: LocalizedActivity, private val scope: CoroutineScope) {
    private enum class TerminalMode(val label: String) { SHELL("Shell"), ADB("ADB") }

    private val terminal = ShellSession(scope)
    private val moduleProcess = ShellSession(scope)
    private val store = AdbModuleStore(context)
    private var terminalMode by mutableStateOf(TerminalMode.SHELL)
    private val commands = mutableStateMapOf<TerminalMode, String>()
    private var modules by mutableStateOf(emptyList<AdbModuleStore.Module>())
    private var moduleId by mutableStateOf<String?>(null)
    private var busy by mutableStateOf(false)
    private var selectedModule by mutableStateOf<AdbModuleStore.Module?>(null)

    init {
        scope.launch { modules = store.list() }
    }

    @Composable
    fun Terminal(shellAvailable: Boolean) {
        val adb = terminalMode == TerminalMode.ADB
        val command = commands[terminalMode].orEmpty()
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SegmentedOptions(TerminalMode.entries, terminalMode, { it.label }) {
                if (!terminal.active) {
                    terminalMode = it
                    terminal.clear()
                }
            }
            if (adb) Label(stringResource(R.string.ms_tools_local_adb_hint), 14, muted())
            else if (!shellAvailable) Label(stringResource(R.string.ms_tools_need_adb), 14, muted())
            Block {
                Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Label(stringResource(R.string.ms_tools_command), 16, weight = FontWeight.SemiBold)
                    BasicTextField(
                        value = command,
                        onValueChange = { commands[terminalMode] = it.take(8192) },
                        modifier = Modifier.fillMaxWidth().background(canvasColor(), RoundedCornerShape(13.dp)).padding(12.dp),
                        textStyle = TextStyle(color = ink(), fontSize = 15.sp, fontFamily = FontFamily.Monospace),
                        cursorBrush = SolidColor(accent()),
                        minLines = 2,
                        maxLines = 5,
                    )
                    val examples = if (adb) listOf("adb devices", "adb get-state", "adb shell id")
                        else listOf("id", "dumpsys battery")
                    FilterOptions(examples, command, { it }) { commands[terminalMode] = it }
                    if (terminal.active) {
                        Action(stringResource(R.string.ms_stop), Modifier.fillMaxWidth(), danger = true, click = terminal::stop)
                    } else if ((adb || shellAvailable) && command.isNotBlank()) {
                        Action(stringResource(R.string.ms_tools_run), Modifier.fillMaxWidth(), primary = true) {
                            context.identity.run {
                                if (adb) {
                                    val parsed = LocalAdbCommand.parse(command)
                                    if (parsed == null) showMessage(R.string.ms_tools_local_adb_hint)
                                    else terminal.start { parsed.execute() }
                                } else if (!terminal.start(command)) showMessage(R.string.ms_tools_need_adb)
                            }
                        }
                    }
                }
            }
            OutputPanel(terminal)
        }
    }

    fun LazyListScope.Modules(shellAvailable: Boolean, serviceRunning: Boolean, openPicker: () -> Unit) {
        item {
            Block {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Image(
                        painterResource(R.drawable.ic_launcher),
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val title = when {
                            shellAvailable -> R.string.ms_tools_module_ready
                            serviceRunning -> R.string.ms_tools_module_waiting_adb
                            else -> R.string.ms_stopped
                        }
                        Label(stringResource(title), 17, weight = FontWeight.SemiBold)
                        Label(stringResource(R.string.ms_tools_module_count, modules.size), 14, muted())
                        if (!shellAvailable) Label(stringResource(R.string.ms_tools_need_adb), 13, muted())
                    }
                }
            }
        }
        item {
            if (modules.isEmpty()) {
                Block {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Label(stringResource(R.string.ms_tools_modules_empty), 17, weight = FontWeight.SemiBold)
                        Label(stringResource(R.string.ms_tools_modules_hint), 14, muted())
                        if (!busy) {
                            Action(stringResource(R.string.ms_tools_import_zip), Modifier.fillMaxWidth(),
                                primary = true, click = openPicker)
                        }
                    }
                }
            } else if (!busy) {
                Action(stringResource(R.string.ms_tools_import_zip), Modifier.fillMaxWidth(),
                    primary = true, click = openPicker)
            }
        }
        items(modules, key = { it.id }) { module ->
            val running = moduleId == module.id && moduleProcess.active
            Block {
                Row(
                    Modifier.fillMaxWidth().clip(cardShape).clickable { selectedModule = module }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Label(module.name, 17, weight = FontWeight.SemiBold, lines = 1)
                        val details = moduleMetadata(module, running)
                        if (details.isNotEmpty()) Label(details, 13, muted(), lines = 2)
                        if (module.description.isNotEmpty()) Label(module.description, 13, muted(), lines = 2)
                    }
                    Glyph("chevron", muted(), 15)
                }
            }
        }
    }

    @Composable
    fun ModuleDetails(shellAvailable: Boolean) {
        val module = selectedModule ?: return
        var remove by remember(module.id) { mutableStateOf(false) }
        var script by remember(module.id) { mutableStateOf<String?>(null) }
        var codeFiles by remember(module.id) { mutableStateOf<List<String>?>(null) }
        var currentCode by remember(module.id) { mutableStateOf<Pair<String, String>?>(null) }
        val isRunning = moduleId == module.id && moduleProcess.active
        when {
            remove -> ModuleDialog(stringResource(R.string.ms_tools_remove_title, module.name), { remove = false }) {
                Action(stringResource(R.string.ms_tools_uninstall), Modifier.fillMaxWidth(), danger = true) {
                    context.identity.run {
                        remove = false
                        changeModules {
                            check(store.uninstall(module))
                            if (moduleId == module.id) {
                                moduleId = null
                                moduleProcess.clear()
                            }
                            modules = store.list()
                            selectedModule = null
                        }
                    }
                }
            }
            script != null -> ModuleDialog(module.name, { script = null }) {
                Label(stringResource(R.string.ms_tools_script_confirm), 14, muted())
                ConsoleText(checkNotNull(script), 160)
                Action(stringResource(R.string.ms_start), Modifier.fillMaxWidth(), primary = true) {
                    context.identity.run {
                        val command = script ?: return@run
                        script = null
                        if (moduleProcess.start(command)) moduleId = module.id else showMessage(R.string.ms_tools_need_adb)
                    }
                }
            }
            currentCode != null -> {
                val (path, source) = checkNotNull(currentCode)
                ModuleDialog(path, { currentCode = null }) {
                    ConsoleText(source, 340)
                    Action(stringResource(R.string.ms_tools_copy_code), Modifier.fillMaxWidth()) {
                        copyToClipboard(source)
                    }
                }
            }
            codeFiles != null -> ModuleDialog(stringResource(R.string.ms_tools_view_code), { codeFiles = null }) {
                Column {
                    checkNotNull(codeFiles).forEach { path ->
                        Line(path) { changeModules { currentCode = path to store.source(module, path) } }
                    }
                }
            }
            else -> ModuleDialog(module.name, { selectedModule = null }) {
                Label(module.id, 13, muted())
                val details = moduleMetadata(module)
                if (details.isNotEmpty()) Label(details, 13, muted())
                if (module.description.isNotBlank()) Label(module.description, 14, muted())
                if (!busy) {
                    Action(stringResource(R.string.ms_tools_view_code), Modifier.fillMaxWidth()) {
                        changeModules { codeFiles = store.codeFiles(module) }
                    }
                }
                if (isRunning) {
                    Action(stringResource(R.string.ms_stop), Modifier.fillMaxWidth(), danger = true, click = moduleProcess::stop)
                } else if (module.entry != null && shellAvailable && !busy && !moduleProcess.active) {
                    Action(stringResource(R.string.ms_start), Modifier.fillMaxWidth(), primary = true) {
                        changeModules { script = store.script(module) }
                    }
                }
                if (!isRunning && !busy) {
                    Action(stringResource(R.string.ms_tools_uninstall), Modifier.fillMaxWidth()) { remove = true }
                }
                if (moduleId == module.id) OutputPanel(moduleProcess)
            }
        }
    }

    fun importModules(uris: List<Uri>) = changeModules {
        var failed = false
        for (uri in uris.distinct()) {
            try {
                store.install(uri)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failed = true
            }
        }
        modules = store.list()
        if (failed) showMessage(R.string.ms_tools_module_failed)
    }

    private fun changeModules(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                showMessage(R.string.ms_tools_module_failed)
            } finally {
                busy = false
            }
        }
    }

    private fun showMessage(message: Int) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    private fun copyToClipboard(value: String) {
        context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("MonetSU", value))
    }

    @Composable
    private fun OutputPanel(session: ShellSession) {
        Block {
            Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Label(stringResource(R.string.ms_tools_output), 16, weight = FontWeight.SemiBold)
                when {
                    session.active -> Label(stringResource(R.string.ms_tools_running), 14, muted())
                    session.failed -> Label(stringResource(R.string.ms_tools_run_failed), 14, muted())
                    session.stopped -> Label(stringResource(R.string.ms_tools_ended), 14, muted())
                    else -> session.result?.let { result ->
                        if (result.output.isNotEmpty()) ConsoleText(result.output, 240)
                        val code = result.exitCode
                        val status = when {
                            code != null -> stringResource(R.string.ms_tools_exit, code)
                            result.completed -> stringResource(R.string.ms_tools_completed)
                            else -> stringResource(R.string.ms_tools_timeout)
                        }
                        Label(status, 13, muted())
                        if (result.truncated) Label(stringResource(R.string.ms_tools_truncated), 13, muted())
                        if (result.output.isNotEmpty()) {
                            Action(stringResource(R.string.ms_tools_copy), Modifier.fillMaxWidth()) {
                                copyToClipboard(result.output)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun moduleMetadata(module: AdbModuleStore.Module, running: Boolean = false): String =
    buildList {
        if (module.author.isNotEmpty()) add(stringResource(R.string.ms_tools_module_author, module.author))
        if (module.version.isNotEmpty()) add(stringResource(R.string.ms_tools_module_version, module.version))
        if (running) add(stringResource(R.string.ms_tools_running))
    }.joinToString(" · ")

@Composable
private fun ConsoleText(value: String, height: Int) {
    BasicText(
        value,
        Modifier.fillMaxWidth().heightIn(max = height.dp)
            .background(canvasColor(), RoundedCornerShape(12.dp))
            .verticalScroll(rememberScrollState()).padding(10.dp),
        style = TextStyle(color = ink(), fontSize = 13.sp, lineHeight = 18.sp, fontFamily = FontFamily.Monospace),
    )
}

@Composable
private fun ModuleDialog(title: String, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = dismiss) {
        val entrance = rememberDialogEntrance()
        GlassDialogPanel(Modifier.dialogEntrance(entrance)) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Label(title, 20, weight = FontWeight.Bold)
                content()
                Action(stringResource(R.string.ms_close), Modifier.fillMaxWidth(), click = dismiss)
            }
        }
    }
}
