package com.glassprint.scanner.app.util.ui

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo

/** Phone = portrait-first; tablets and foldables (smallest width >= 600dp) may rotate. */
object ScreenUtil {

    private const val LARGE_SCREEN_DP = 600

    fun isLargeScreen(context: Context) =
        context.resources.configuration.smallestScreenWidthDp >= LARGE_SCREEN_DP

    fun applyOrientationPolicy(activity: Activity) {
        activity.requestedOrientation =
            if (isLargeScreen(activity)) ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

    /** How many columns of at least [minItemDp] fit in the current width (always >= 1). */
    fun spanCount(context: Context, minItemDp: Int = 360): Int =
        (context.resources.configuration.screenWidthDp / minItemDp).coerceAtLeast(1)
}
