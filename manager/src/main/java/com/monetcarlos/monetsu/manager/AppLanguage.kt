package com.monetcarlos.monetsu.manager

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.activity.ComponentActivity

internal enum class AppLanguage(val tag: String, private val nativeName: String = "") {
    SYSTEM(""),
    CHINESE_SIMPLIFIED("zh-Hans", "简体中文"),
    ENGLISH("en", "English"),
    CHINESE_TRADITIONAL("zh-Hant", "繁體中文"),
    TURKISH("tr", "Türkçe"),
    ARABIC("ar", "العربية"),
    INDONESIAN("id", "Bahasa Indonesia"),
    RUSSIAN("ru", "Русский");

    fun displayName(systemLabel: String): String = nativeName.ifEmpty { systemLabel }

    fun applyTo(activity: ComponentActivity) {
        val locales = LocaleList.forLanguageTags(tag)
        if (Build.VERSION.SDK_INT >= 33) {
            activity.getSystemService(LocaleManager::class.java).applicationLocales = locales
        } else {
            MonetSUSettings.getPreferences().edit().putString(MonetSUSettings.LANGUAGE, tag).apply()
            activity.recreate()
        }
    }

    companion object {
        fun current(context: Context): AppLanguage {
            return if (Build.VERSION.SDK_INT >= 33) {
                val locale = context.getSystemService(LocaleManager::class.java).applicationLocales[0]
                val directMatch = entries.firstOrNull { it.tag == locale?.toLanguageTag() }
                directMatch ?: when (locale?.language) {
                    "zh" -> if (locale.script == "Hant" || locale.country in setOf("TW", "HK", "MO")) {
                        CHINESE_TRADITIONAL
                    } else {
                        CHINESE_SIMPLIFIED
                    }
                    null -> SYSTEM
                    else -> entries.firstOrNull { it.tag == locale.language } ?: SYSTEM
                }
            } else {
                MonetSUSettings.initialize(context)
                val savedTag = MonetSUSettings.getPreferences().getString(MonetSUSettings.LANGUAGE, "")
                entries.firstOrNull { it.tag == savedTag } ?: SYSTEM
            }
        }

        fun localizedContext(context: Context): Context {
            if (Build.VERSION.SDK_INT >= 33) return context
            val language = current(context)
            if (language == SYSTEM) return context
            val override = Configuration().apply {
                fontScale = 0f
                setLocales(LocaleList.forLanguageTags(language.tag))
            }
            return context.createConfigurationContext(override)
        }
    }
}

open class LocalizedActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.localizedContext(newBase))
    }
}
