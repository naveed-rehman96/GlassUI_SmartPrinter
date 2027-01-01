package com.glassprint.scanner.app.util.ui

import android.app.Activity
import android.os.Handler
import android.os.Looper
import androidx.annotation.StringRes
import com.glassprint.scanner.app.App

/** One-time hint shown the first time a screen is used; remembered per [key]. */
object CoachMark {

    fun showOnce(activity: Activity, key: String, @StringRes message: Int) {
        val prefKey = "coach_$key"
        if (App.preferenceSingleton.getRatingPrefrences(prefKey)) return
        App.preferenceSingleton.saveRatingPrefrences(prefKey, true)
        // Let the screen settle before the hint appears.
        Handler(Looper.getMainLooper()).postDelayed({
            if (!activity.isFinishing && !activity.isDestroyed) {
                UiFeedback.show(activity, message, FeedbackKind.INFO, long = true)
            }
        }, 700)
    }
}
