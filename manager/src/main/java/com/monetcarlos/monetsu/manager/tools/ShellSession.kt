package com.monetcarlos.monetsu.manager.tools

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.monetcarlos.monetsu.MonetSU
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.shizuku.server.IShizukuService
import java.io.ByteArrayOutputStream
import java.io.IOException

internal const val SHELL_UID = 2000

internal class ShellSession(private val scope: CoroutineScope) {
    data class Result(val output: String, val exitCode: Int?, val truncated: Boolean, val completed: Boolean = exitCode != null)

    var active by mutableStateOf(false)
        private set
    var result by mutableStateOf<Result?>(null)
        private set
    var failed by mutableStateOf(false)
        private set
    var stopped by mutableStateOf(false)
        private set
    private var job: Job? = null

    fun start(command: String): Boolean {
        val binder = MonetSU.getBinder() ?: return false
        if (command.isBlank()) return false
        return start { runShell(IShizukuService.Stub.asInterface(binder), command) }
    }

    fun start(execute: suspend () -> Result): Boolean {
        if (active) return false
        active = true
        result = null
        failed = false
        stopped = false
        job = scope.launch {
            try {
                result = execute()
            } catch (cancelled: CancellationException) {
                stopped = true
                throw cancelled
            } catch (_: Exception) {
                failed = true
            } finally {
                active = false
            }
        }
        return true
    }

    fun stop() {
        job?.cancel()
    }

    fun clear() {
        result = null
        failed = false
        stopped = false
    }
}

private const val MAX_OUTPUT = 64 * 1024
private const val EXECUTION_LIMIT_MS = 60_000L

internal suspend fun runShell(service: IShizukuService, command: String, allowRoot: Boolean = false): ShellSession.Result =
    withContext(Dispatchers.IO) {
        val uid = service.uid
        check(uid == SHELL_UID || allowRoot && uid == 0)
        val process = service.newProcess(
            arrayOf(
                "/system/bin/setsid", "/system/bin/sh", "-c",
                "exec 2>&1\nprintf '%s\\n' \"\$\$\"\nexec /system/bin/sh",
            ),
            null, null,
        )
        var group: Int? = null
        var completed = false
        val output = ByteArrayOutputStream()
        val header = ByteArrayOutputStream()
        val deadline = SystemClock.elapsedRealtime() + EXECUTION_LIMIT_MS
        var truncated = false
        try {
            val stdin = ParcelFileDescriptor.AutoCloseOutputStream(process.outputStream)
            launch {
                try {
                    stdin.use { it.write((command + "\n").toByteArray(Charsets.UTF_8)) }
                } catch (_: IOException) {
                    // A command can exit without reading the rest of its input.
                }
            }
            ParcelFileDescriptor.AutoCloseInputStream(process.inputStream).use { input ->
                val poll = StructPollfd().apply {
                    fd = input.fd
                    events = OsConstants.POLLIN.toShort()
                }
                val descriptors = arrayOf(poll)
                val buffer = ByteArray(8192)
                while (SystemClock.elapsedRealtime() < deadline) {
                    ensureActive()
                    if (Os.poll(descriptors, 200) == 0) continue
                    val size = input.read(buffer)
                    if (size < 0) break
                    var offset = 0
                    if (group == null) {
                        while (offset < size && buffer[offset] != '\n'.code.toByte()) {
                            check(header.size() < 12)
                            header.write(buffer[offset++].toInt())
                        }
                        if (offset == size) continue
                        group = checkNotNull(header.toString().toIntOrNull()).also { check(it > 1) }
                        offset++
                    }
                    val remaining = size - offset
                    val retained = minOf(remaining, MAX_OUTPUT - output.size())
                    output.write(buffer, offset, retained)
                    truncated = truncated || retained < remaining
                }
            }
            while (SystemClock.elapsedRealtime() < deadline) {
                ensureActive()
                if (process.waitForTimeout(200, "MILLISECONDS")) {
                    completed = true
                    break
                }
            }
            ShellSession.Result(output.toString(Charsets.UTF_8.name()), if (completed) process.exitValue() else null, truncated)
        } finally {
            if (!completed) {
                group?.let { pid ->
                    runCatching {
                        service.newProcess(arrayOf("/system/bin/kill", "-KILL", "--", "-$pid"), null, null)
                    }
                }
                runCatching { process.destroy() }
            }
        }
    }
