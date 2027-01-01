package com.glassprint.scanner.app.util

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

object LocaleHelper {

    private const val PREFS = "app_prefs"
    private const val KEY_LANGUAGE = "language_code"
    private const val KEY_LANGUAGE_SELECTED = "language_selected"

    data class Language(
        val code: String,
        val nativeName: String,
        val englishName: String,
        val flag: String
    )

    val languages = listOf(
        Language("en", "English", "English", "🇬🇧"),
        Language("es", "Español", "Spanish", "🇪🇸"),
        Language("ar", "العربية", "Arabic", "🇸🇦"),
        Language("fr", "Français", "French", "🇫🇷"),
        Language("de", "Deutsch", "German", "🇩🇪"),
        Language("hi", "हिन्दी", "Hindi", "🇮🇳")
    )

    fun apply(context: Context, languageCode: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_LANGUAGE, languageCode)
            .putBoolean(KEY_LANGUAGE_SELECTED, true)
            .apply()
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(languageCode))
    }

    fun getSavedCode(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LANGUAGE, "en") ?: "en"

    fun isFirstTime(context: Context): Boolean =
        !context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_LANGUAGE_SELECTED, false)

    fun markSelected(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_LANGUAGE_SELECTED, true)
            .apply()
    }
}
