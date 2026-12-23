package com.monetcarlos.monetsu.manager.tools

import android.content.Context
import android.net.Uri
import com.monetcarlos.monetsu.manager.AccentPreference
import com.monetcarlos.monetsu.manager.AppLanguage
import com.monetcarlos.monetsu.manager.DockTab
import com.monetcarlos.monetsu.manager.MonetSUSettings
import com.monetcarlos.monetsu.manager.UpdateChannel
import com.monetcarlos.monetsu.manager.UpdateFeed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

internal object SettingsBackup {
    private const val VERSION = 1
    private const val MAX_ZIP = 160L * 1024 * 1024
    private const val MAX_SETTINGS = 32L * 1024
    private const val MAX_MODULES = 32
    private const val DOCK_KEY = "hidden_dock_tabs"
    private const val GENDER_KEY = "service_subject_gender"
    private val boolKeys = setOf(
        MonetSUSettings.GLASS_HDR_HIGHLIGHTS, MonetSUSettings.HDR_OPTION_BACKGROUNDS,
        MonetSUSettings.HIDE_FROM_RECENTS, "runtime_logging_enabled", UpdateFeed.AUTO,
    )
    private val dockIds = DockTab.entries.filter { it != DockTab.SETTINGS }.map { it.name }.toSet()
    private val genders = setOf("FEMALE", "MALE", "INTERSEX", "OTHER", "UNSET")

    suspend fun export(context: Context, uri: Uri) = withContext(Dispatchers.IO) {
        val preferences = MonetSUSettings.getPreferences()
        val stores = AdbModuleStore(context).archives()
        require(stores.size <= MAX_MODULES && stores.sumOf { it.length() } <= MAX_ZIP - MAX_SETTINGS)
        val configuration = JSONObject().apply {
            put("version", VERSION)
            put(MonetSUSettings.NIGHT_MODE, MonetSUSettings.getNightMode())
            put(AccentPreference.KEY, preferences.getString(AccentPreference.KEY, "").orEmpty())
            put(MonetSUSettings.LANGUAGE, AppLanguage.current(context).tag)
            put(GENDER_KEY, preferences.getString(GENDER_KEY, "UNSET"))
            put(DOCK_KEY, JSONArray(preferences.getStringSet(DOCK_KEY, emptySet()).orEmpty().toList()))
            put(UpdateFeed.CHANNEL, UpdateFeed.channel().name)
            for (key in boolKeys) if (preferences.contains(key)) put(key, preferences.getBoolean(key, false))
        }
        checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { output ->
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry("settings.json"))
                zip.write(configuration.toString().toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                for (archive in stores) {
                    zip.putNextEntry(ZipEntry("modules/${archive.name}"))
                    archive.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
    }

    suspend fun restore(context: Context, uri: Uri): AppLanguage = withContext(Dispatchers.IO) {
        val backup = File.createTempFile("settings-restore-", ".tmp", context.cacheDir)
        val staged = mutableListOf<Pair<File, File>>()
        val installed = mutableListOf<File>()
        val store = AdbModuleStore(context)
        try {
            checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                backup.outputStream().use { input.copyBoundedTo(it, MAX_ZIP) }
            }
            val configuration = ZipFile(backup).use { zip ->
                require(zip.size() in 1..(MAX_MODULES + 1))
                val entries = zip.entries().toList()
                val config = entries.single { it.name == "settings.json" }
                require(config.size in 1..MAX_SETTINGS && !config.isDirectory)
                val settings = zip.getInputStream(config).use { stream ->
                    val data = java.io.ByteArrayOutputStream()
                    stream.copyBoundedTo(data, MAX_SETTINGS)
                    JSONObject(data.toString(Charsets.UTF_8.name()))
                }
                require(settings.getInt("version") == VERSION)
                val modules = entries.filter { it != config }
                require(modules.distinctBy { it.name }.size == modules.size)
                var size = 0L
                for (entry in modules) {
                    val name = entry.name.removePrefix("modules/")
                    require(entry.name == "modules/$name" && name.endsWith(".zip") && '/' !in name)
                    require(!entry.isDirectory && entry.size in 1..MAX_ZIP)
                    size += entry.size
                    require(size <= MAX_ZIP)
                    staged += zip.getInputStream(entry).use { store.stageArchive(it, name) }
                }
                settings
            }

            val language = AppLanguage.entries.single { it.tag == configuration.getString(MonetSUSettings.LANGUAGE) }
            val night = configuration.getInt(MonetSUSettings.NIGHT_MODE)
            require(night in setOf(-1, 1, 2))
            val gender = configuration.getString(GENDER_KEY)
            require(gender in genders)
            val dock = configuration.getJSONArray(DOCK_KEY).let { array ->
                require(array.length() <= dockIds.size)
                (0 until array.length()).map { array.getString(it) }.toSet()
            }
            require(dockIds.containsAll(dock))
            val update = configuration.getString(UpdateFeed.CHANNEL)
            require(UpdateChannel.entries.any { it.name == update })
            val editor = MonetSUSettings.getPreferences().edit()
                .putInt(MonetSUSettings.NIGHT_MODE, night)
                .putString(MonetSUSettings.LANGUAGE, language.tag)
                .putString(GENDER_KEY, gender)
                .putStringSet(DOCK_KEY, dock)
                .putString(UpdateFeed.CHANNEL, update)
            if (configuration.has(AccentPreference.KEY)) {
                val hex = configuration.getString(AccentPreference.KEY)
                require(hex.isEmpty() || AccentPreference.parse(hex) != null)
                editor.putString(AccentPreference.KEY, hex.ifEmpty { null })
            }
            for (key in boolKeys) {
                if (configuration.has(key)) editor.putBoolean(key, configuration.getBoolean(key))
                else editor.remove(key)
            }
            for ((source, destination) in staged) {
                if (store.restoreArchive(source, destination)) installed += destination
            }
            check(editor.commit())
            language
        } catch (error: Exception) {
            installed.forEach { it.delete() }
            throw error
        } finally {
            staged.forEach { (source, _) -> source.delete() }
            backup.delete()
        }
    }
}

internal fun InputStream.copyBoundedTo(output: OutputStream, limit: Long) {
    val buffer = ByteArray(8192)
    var total = 0L
    while (true) {
        val count = read(buffer)
        if (count < 0) return
        total += count
        require(total <= limit)
        output.write(buffer, 0, count)
    }
}
