package com.vislupus.bulgariana1.ui

import android.app.Activity
import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import com.vislupus.bulgariana1.R

/**
 * Edge-to-edge handling. Android 11+ (and the edge-to-edge default of Android 15 for targetSdk 35):
 * the top bar is drawn behind the status bar and padded by the insets, the bottom area is padded
 * by the navigation bar, and the whole screen moves up above the keyboard. Android 8-10 keep the
 * classic layout with a coloured status bar and adjustResize.
 */
object SystemBars {

    fun apply(
        activity: Activity,
        root: View,
        topBar: View,
        bottomArea: View?,
        lightBackground: Boolean,
        onKeyboardVisible: ((Boolean) -> Unit)? = null,
    ) {
        val window = activity.window
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            @Suppress("DEPRECATION")
            window.statusBarColor = Color.TRANSPARENT
            @Suppress("DEPRECATION")
            window.navigationBarColor = Color.TRANSPARENT
            val topPadding = topBar.paddingTop
            val bottomPadding = bottomArea?.paddingBottom ?: 0
            var keyboardShown: Boolean? = null
            root.setOnApplyWindowInsetsListener { _, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                val keyboardVisible = insets.isVisible(WindowInsets.Type.ime())
                val ime = insets.getInsets(WindowInsets.Type.ime())
                root.setPadding(bars.left, 0, bars.right, if (keyboardVisible) ime.bottom else 0)
                topBar.setPadding(topBar.paddingLeft, topPadding + bars.top, topBar.paddingRight, topBar.paddingBottom)
                bottomArea?.setPadding(
                    bottomArea.paddingLeft,
                    bottomArea.paddingTop,
                    bottomArea.paddingRight,
                    bottomPadding + if (keyboardVisible) 0 else bars.bottom,
                )
                if (keyboardShown != keyboardVisible) {
                    keyboardShown = keyboardVisible
                    onKeyboardVisible?.invoke(keyboardVisible)
                }
                WindowInsets.CONSUMED
            }
            root.requestApplyInsets()
            val navigationAppearance = if (lightBackground) WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS else 0
            window.insetsController?.setSystemBarsAppearance(
                navigationAppearance,
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
            )
        } else {
            @Suppress("DEPRECATION")
            run {
                window.statusBarColor = activity.getColor(R.color.band)
                window.navigationBarColor = activity.getColor(R.color.bg)
                var flags = window.decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
                flags = if (lightBackground) {
                    flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                } else {
                    flags and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
                }
                window.decorView.systemUiVisibility = flags
            }
        }
    }
}
