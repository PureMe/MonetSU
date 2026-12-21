package com.monetcarlos.monetsu.manager.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Process
import android.util.AtomicFile
import com.monetcarlos.monetsu.manager.BuildConfig
import java.io.File
import java.time.Instant
import java.util.Collections
import java.util.IdentityHashMap

internal object CrashJournal {
    private const val CRASH_FILE = "monetsu-last-crash.txt"
    private const val MAX_CHARS = 32_768
    private const val CLEARED_THROUGH = "crashes_cleared_through"

    private data class Report(val timestamp: Long, val pid: Int, val text: String)

    fun install(context: Context) {
        val file = journal(context)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                record(file, error)
            } catch (_: Throwable) {
                // Keep Android's crash reporting available even if storage fails.
            } finally {
                if (previous != null) previous.uncaughtException(thread, error)
                else Process.killProcess(Process.myPid())
            }
        }
    }

    @Synchronized
    private fun record(file: AtomicFile, error: Throwable) {
        val now = System.currentTimeMillis()
        val report = buildString {
            appendLine("$now ${Process.myPid()}")
            appendLine(header(now))
            // Record exception types and stack frames. Exception messages may contain user data.
            val seen = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
            var cause: Throwable? = error
            while (cause != null && seen.add(cause) && length < MAX_CHARS) {
                if (cause !== error) append("Caused by: ")
                appendLine(cause.javaClass.name)
                for (frame in cause.stackTrace) {
                    appendLine("    at $frame")
                    if (length >= MAX_CHARS) break
                }
                cause = cause.cause
            }
        }.take(MAX_CHARS)
        val stream = file.startWrite()
        try {
            stream.write(report.toByteArray(Charsets.UTF_8))
            file.finishWrite(stream)
        } catch (failure: Throwable) {
            file.failWrite(stream)
            throw failure
        }
    }

    @Synchronized
    fun clear(context: Context): Boolean {
        val cutoff = System.currentTimeMillis()
        if (!preferences(context).edit().putLong(CLEARED_THROUGH, cutoff).commit()) return false
        journal(context).delete()
        File(context.cacheDir, "crash-shares").listFiles()?.forEach { it.delete() }
        return true
    }

    @Synchronized
    fun latest(context: Context): String? {
        val cutoff = preferences(context).getLong(CLEARED_THROUGH, 0)
        val stored = runCatching {
            journal(context).openRead().bufferedReader().use { reader ->
                val metadata = reader.readLine()?.split(' ') ?: return@use null
                val timestamp = metadata.getOrNull(0)?.toLongOrNull() ?: return@use null
                val pid = metadata.getOrNull(1)?.toIntOrNull() ?: return@use null
                Report(timestamp, pid, reader.readText().take(MAX_CHARS))
            }
        }.getOrNull()?.takeIf { it.timestamp > cutoff }
        val recent = runCatching {
            context.getSystemService(ActivityManager::class.java)
                .getHistoricalProcessExitReasons(context.packageName, 0, 12)
                .firstOrNull {
                    it.timestamp > cutoff && (
                        it.reason == ApplicationExitInfo.REASON_CRASH ||
                            it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE
                    )
                }
        }.getOrNull()
        if (stored != null) {
            val sameIncident = recent != null && recent.pid == stored.pid &&
                recent.reason == ApplicationExitInfo.REASON_CRASH &&
                recent.timestamp - stored.timestamp in 0L..30_000L
            if (recent == null || recent.timestamp <= stored.timestamp || sameIncident) return stored.text
        }
        return recent?.let {
            val type = if (it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE) "Native crash" else "Application crash"
            "${header(it.timestamp)}\n$type · OS status ${it.status}\n"
        }
    }

    private fun preferences(context: Context) =
        context.createDeviceProtectedStorageContext().getSharedPreferences("monet-diagnostics", Context.MODE_PRIVATE)

    private fun journal(context: Context): AtomicFile =
        AtomicFile(File(context.createDeviceProtectedStorageContext().noBackupFilesDir, CRASH_FILE))

    private fun header(timestamp: Long) =
        "MonetSU ${BuildConfig.VERSION_NAME} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n${Instant.ofEpochMilli(timestamp)}"
}
