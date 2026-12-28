package kittoku.osc.ui.locale

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.Build
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.edit
import androidx.core.os.LocaleListCompat
import androidx.preference.PreferenceManager
import kittoku.osc.R
import java.util.Locale

private const val PREF_KEY_APP_LANGUAGE = "APP_LANGUAGE"

internal enum class AppLanguage(
    val tag: String,
    @StringRes val labelRes: Int,
) {
    SYSTEM("", R.string.language_system),
    ENGLISH("en", R.string.language_english),
    RUSSIAN("ru", R.string.language_russian);

    companion object {
        fun fromTag(tag: String?): AppLanguage {
            val normalized = tag?.trim()?.lowercase(Locale.ROOT).orEmpty()
            return when {
                normalized.startsWith("ru") -> RUSSIAN
                normalized.startsWith("en") -> ENGLISH
                else -> SYSTEM
            }
        }
    }
}

internal object AppLanguageManager {
    fun currentLanguage(context: Context): AppLanguage {
        val appLocales = AppCompatDelegate.getApplicationLocales()
        if (!appLocales.isEmpty) {
            return AppLanguage.fromTag(appLocales[0]?.toLanguageTag())
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            return AppLanguage.fromTag(prefs.getString(PREF_KEY_APP_LANGUAGE, ""))
        }
        return AppLanguage.SYSTEM
    }

    fun setLanguage(language: AppLanguage, prefs: SharedPreferences) {
        prefs.edit {
            putString(PREF_KEY_APP_LANGUAGE, language.tag)
        }
        val locales = if (language.tag.isEmpty()) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(language.tag)
        }
        AppCompatDelegate.setApplicationLocales(locales)
    }

    /**
     * Syncs a backed-up/restored language preference on API < 33 when AppCompat hasn't stored one yet.
     */
    fun syncRestoredPreferenceIfNeeded(prefs: SharedPreferences) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU &&
            AppCompatDelegate.getApplicationLocales().isEmpty
        ) {
            val saved = prefs.getString(PREF_KEY_APP_LANGUAGE, "").orEmpty()
            if (saved.isNotEmpty()) {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(saved))
            }
        }
    }

    /**
     * Returns a Context configured with the active app locale, useful for Services (e.g. VpnService
     * notifications) on Android 7–12 where AppCompatDelegate does not wrap Service contexts.
     */
    fun localizedContext(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return base
        }
        val lang = currentLanguage(base)
        if (lang == AppLanguage.SYSTEM) {
            return base
        }
        val locale = Locale.forLanguageTag(lang.tag)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }
}
