package com.glassprint.scanner.app.util.ui

import android.app.Activity
import android.content.Context
import android.util.Log
import com.google.android.play.core.ktx.launchReview
import com.google.android.play.core.ktx.requestReview
import com.google.android.play.core.review.ReviewManagerFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * Asks for a Play Store review at a happy moment only: after the user has printed successfully a
 * couple of times, at most [MAX_PROMPTS] times, and never more than once per [MIN_DAYS_BETWEEN].
 * Google may still decide not to show the sheet; that is fine.
 */
object ReviewPrompter {

    private const val PREFS = "review_prefs"
    private const val MIN_SUCCESSES = 2
    private const val MIN_DAYS_BETWEEN = 30L
    private const val MAX_PROMPTS = 3

    fun recordSuccess(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.edit().putInt("successes", p.getInt("successes", 0) + 1).apply()
    }

    /** Call from a natural breakpoint (e.g. the user tapped "Done"), never from an error path. */
    fun maybeAsk(activity: Activity) {
        val p = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val successes = p.getInt("successes", 0)
        val asked = p.getInt("asked", 0)
        val last = p.getLong("last_asked", 0L)
        val daysSince = TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - last)
        if (successes < MIN_SUCCESSES || asked >= MAX_PROMPTS || (last != 0L && daysSince < MIN_DAYS_BETWEEN)) return

        p.edit().putInt("asked", asked + 1).putLong("last_asked", System.currentTimeMillis()).apply()
        CoroutineScope(Dispatchers.Main).launch {
            try {
                val manager = ReviewManagerFactory.create(activity)
                val info = manager.requestReview()
                if (!activity.isFinishing && !activity.isDestroyed) manager.launchReview(activity, info)
            } catch (e: Exception) {
                Log.w("ReviewPrompter", "Review flow unavailable", e)
            }
        }
    }
}
