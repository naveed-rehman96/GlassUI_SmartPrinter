package com.glassprint.scanner.app

import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.glassprint.scanner.app.presentation.splash.SplashActivity
import com.glassprint.scanner.app.util.PreferenceManager
import com.glassprint.scanner.app.util.ThemeManager
import com.glassprint.scanner.app.util.ui.glass.GlassWindowBlur
import com.google.firebase.Firebase
import com.google.firebase.initialize

class App : Application() {

    override fun onCreate() {
        super.onCreate()
        context = this
        thisApp = this

        Firebase.initialize(this)
        preferenceSingleton.init(applicationContext)
        ThemeManager.applySaved()
        registerSystemBarsFitCallbacks()
        GlassWindowBlur.install(this)
    }

    /**
     * Disables edge-to-edge across all activities so every screen fits strictly between the
     * top status bar and the bottom system navigation buttons (including on Android 15/16
     * where targetSdk >= 36 forces edge-to-edge at the window level).
     */
    private fun registerSystemBarsFitCallbacks() {
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                applySystemBarsFit(activity)
            }

            override fun onActivityStarted(activity: Activity) {
                applySystemBarsFit(activity)
            }

            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    private fun applySystemBarsFit(activity: Activity) {
        val window = activity.window ?: return
        WindowCompat.setDecorFitsSystemWindows(window, true)

        val darkChrome = TypedValue().let {
            activity.theme.resolveAttribute(R.attr.glassDarkChrome, it, true) && it.data != 0
        }
        val isSplashStyled = activity is SplashActivity || darkChrome
        val isLightBars = if (isSplashStyled) {
            false
        } else {
            activity.resources.getBoolean(R.bool.isLightSystemBars)
        }
        // Transparent bars: the window's gradient continues behind them. Before Android 8 the
        // navigation buttons are always white, so they keep a dark bar.
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O || !isLightBars) Color.TRANSPARENT
            else ContextCompat.getColor(activity, R.color.editor_background)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false

        WindowInsetsControllerCompat(window, window.decorView).apply {
            show(WindowInsetsCompat.Type.systemBars())
            isAppearanceLightStatusBars = isLightBars
            isAppearanceLightNavigationBars = isLightBars
        }

        val contentView = activity.findViewById<View>(android.R.id.content) ?: return
        ViewCompat.setOnApplyWindowInsetsListener(contentView) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime()
            )
            val contentRootLp = (window.decorView as? ViewGroup)
                ?.getChildAt(0)
                ?.layoutParams as? ViewGroup.MarginLayoutParams

            val leftPad = (bars.left - (contentRootLp?.leftMargin ?: 0)).coerceAtLeast(0)
            val topPad = (bars.top - (contentRootLp?.topMargin ?: 0)).coerceAtLeast(0)
            val rightPad = (bars.right - (contentRootLp?.rightMargin ?: 0)).coerceAtLeast(0)
            val bottomPad = (bars.bottom - (contentRootLp?.bottomMargin ?: 0)).coerceAtLeast(0)

            v.setPadding(leftPad, topPad, rightPad, bottomPad)
            insets
        }
        ViewCompat.requestApplyInsets(contentView)
    }

    companion object {
        lateinit var context: Context
        var preferenceSingleton: PreferenceManager = PreferenceManager()
        lateinit var thisApp: App
    }
}