package com.vislupus.bulgariana1.config

import android.content.Context
import android.content.SharedPreferences

/**
 * User preferences (framework SharedPreferences, file "settings.xml").
 * Precedence: valid stored value -> AppConfig default. Unknown or damaged values fall back to defaults.
 */
class AppSettings(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    var language: AppLanguage
        get() = AppLanguage.fromTag(prefs.all[KEY_LANGUAGE] as? String) ?: AppConfig.DEFAULT_LANGUAGE
        set(value) = prefs.edit().putString(KEY_LANGUAGE, value.tag).apply()

    var themeMode: ThemeMode
        get() = ThemeMode.fromKey(prefs.all[KEY_THEME] as? String) ?: AppConfig.DEFAULT_THEME
        set(value) = prefs.edit().putString(KEY_THEME, value.key).apply()

    /** Lesson text size in percent, always inside the configured range and on a step. */
    var textScalePercent: Int
        get() = normalizeTextScale((prefs.all[KEY_TEXT_SCALE] as? Int) ?: AppConfig.TEXT_SCALE_DEFAULT)
        set(value) = prefs.edit().putInt(KEY_TEXT_SCALE, normalizeTextScale(value)).apply()

    var showStressMarks: Boolean
        get() = (prefs.all[KEY_STRESS] as? Boolean) ?: AppConfig.SHOW_STRESS_MARKS_DEFAULT
        set(value) = prefs.edit().putBoolean(KEY_STRESS, value).apply()

    fun resetToDefaults() {
        prefs.edit().clear().apply()
    }

    companion object {
        const val FILE = "settings"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_THEME = "theme"
        private const val KEY_TEXT_SCALE = "text_scale_percent"
        private const val KEY_STRESS = "show_stress_marks"

        fun normalizeTextScale(value: Int): Int {
            val clamped = value.coerceIn(AppConfig.TEXT_SCALE_MIN, AppConfig.TEXT_SCALE_MAX)
            val steps = Math.round((clamped - AppConfig.TEXT_SCALE_MIN).toFloat() / AppConfig.TEXT_SCALE_STEP)
            return AppConfig.TEXT_SCALE_MIN + steps * AppConfig.TEXT_SCALE_STEP
        }
    }
}
