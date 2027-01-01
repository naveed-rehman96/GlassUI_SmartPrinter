package com.glassprint.scanner.app.util

import androidx.appcompat.app.AppCompatDelegate
import com.glassprint.scanner.app.App

/** Single place for the app-wide theme preference: follow the system, light or dark. */
object ThemeManager {

    const val MODE_SYSTEM = "system"
    const val MODE_LIGHT = "light"
    const val MODE_DARK = "dark"

    private const val KEY_THEME_MODE = "theme_mode"

    fun savedMode(): String =
        App.preferenceSingleton.getStringPrefrences(KEY_THEME_MODE).ifEmpty { MODE_SYSTEM }

    fun applySaved() = applyMode(savedMode())

    fun setMode(mode: String) {
        App.preferenceSingleton.saveStringPreferences(KEY_THEME_MODE, mode)
        applyMode(mode)
    }

    private fun applyMode(mode: String) {
        AppCompatDelegate.setDefaultNightMode(
            when (mode) {
                MODE_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                MODE_DARK -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
        )
    }
}
