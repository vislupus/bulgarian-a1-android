package com.vislupus.bulgariana1.ui

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import com.vislupus.bulgariana1.config.AppLanguage
import com.vislupus.bulgariana1.config.ThemeMode
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/**
 * Applies the in-app language and theme to a context. English stays the default even when the
 * phone's system language is Bulgarian, so the app sets its locale explicitly (the global system
 * locale is never changed).
 */
object Localization {

    fun wrap(base: Context, language: AppLanguage, theme: ThemeMode): Context {
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(Locale.forLanguageTag(language.tag)))
        val night = when (theme) {
            ThemeMode.LIGHT -> Configuration.UI_MODE_NIGHT_NO
            ThemeMode.DARK -> Configuration.UI_MODE_NIGHT_YES
            ThemeMode.SYSTEM -> null
        }
        if (night != null) {
            config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
        }
        return base.createConfigurationContext(config)
    }

    fun locale(resources: Resources): Locale = resources.configuration.locales[0]

    /** Course days start on Monday: day 1 = Monday, day 7 = Sunday, day 8 = Monday … */
    fun weekdayName(day: Int, locale: Locale): String =
        DayOfWeek.of((day - 1) % 7 + 1).getDisplayName(TextStyle.FULL, locale)
}
