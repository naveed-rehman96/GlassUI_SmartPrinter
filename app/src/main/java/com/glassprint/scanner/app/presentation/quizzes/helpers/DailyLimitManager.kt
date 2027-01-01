package com.glassprint.scanner.app.presentation.quizzes.helpers

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DailyLimitManager(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        const val MAX_DAILY_LIMIT = 3
        private const val PREFS_NAME = "quiz_daily_limit"
        private const val KEY_COUNT = "generation_count"
        private const val KEY_DATE = "generation_date"
    }

    fun getUsedCount(): Int {
        resetIfNewDay()
        return prefs.getInt(KEY_COUNT, 0)
    }

    fun getRemainingCount(): Int = (MAX_DAILY_LIMIT - getUsedCount()).coerceAtLeast(0)

    fun canGenerate(): Boolean = getRemainingCount() > 0

    fun recordGeneration() {
        resetIfNewDay()
        prefs.edit().putInt(KEY_COUNT, getUsedCount() + 1).apply()
    }

    private fun resetIfNewDay() {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        val savedDate = prefs.getString(KEY_DATE, "")
        if (savedDate != today) {
            prefs.edit()
                .putString(KEY_DATE, today)
                .putInt(KEY_COUNT, 0)
                .apply()
        }
    }
}
