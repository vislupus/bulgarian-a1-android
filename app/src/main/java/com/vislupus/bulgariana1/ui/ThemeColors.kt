package com.vislupus.bulgariana1.ui

import android.content.res.Resources
import com.vislupus.bulgariana1.R
import java.util.Locale

/**
 * Passes the palette from res/values(-night)/colors.xml to lesson pages as CSS variables,
 * so colours have a single source of truth. Names are listed explicitly (not looked up at runtime)
 * so release-build resource optimisation can never break them.
 */
object ThemeColors {
    private val lessonColors = listOf(
        R.color.bg to "--bg",
        R.color.text to "--text",
        R.color.text2 to "--text2",
        R.color.strong to "--strong",
        R.color.em to "--em",
        R.color.band to "--band",
        R.color.on_band to "--on-band",
        R.color.navy to "--navy",
        R.color.navy_line to "--navy-line",
        R.color.gold to "--gold",
        R.color.gold_text to "--gold-text",
        R.color.heading to "--heading",
        R.color.yellow to "--yellow",
        R.color.yellow_text to "--yellow-text",
        R.color.key_strong to "--key-strong",
        R.color.side to "--side",
        R.color.tab to "--tab",
        R.color.teal to "--teal",
        R.color.bullet to "--bullet",
        R.color.sky to "--sky",
        R.color.sky_strong to "--sky-strong",
        R.color.card to "--card",
        R.color.red to "--red",
        R.color.divider to "--divider",
        R.color.table_head to "--table-head",
        R.color.input_text to "--input-text",
        R.color.input_bg to "--input-bg",
        R.color.input_focus_bg to "--input-focus-bg",
        R.color.input_line to "--input-line",
        R.color.hot_bg to "--hot-bg",
        R.color.hot_line to "--hot-line",
        R.color.hot_text to "--hot-text",
        R.color.ok to "--ok",
        R.color.ok_bg to "--ok-bg",
        R.color.bad to "--bad",
        R.color.bad_bg to "--bad-bg",
    )

    fun cssVariables(resources: Resources, theme: Resources.Theme?): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        for ((id, name) in lessonColors) {
            result[name] = String.format(Locale.ROOT, "#%06x", 0xFFFFFF and resources.getColor(id, theme))
        }
        return result
    }
}
