package com.glassprint.scanner.app.util.ui.glass

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Application
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.annotation.RequiresApi
import com.glassprint.scanner.app.R

/**
 * Frosts whatever lies behind an open dialog or bottom sheet (Android 12+).
 *
 * `windowBlurBehind` is not used: many phones (Samsung A series among them) ship with cross-window
 * blur disabled and silently ignore it. Blurring our own windows works on all of them.
 */
object GlassWindowBlur {

    fun install(app: Application) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) app.registerActivityLifecycleCallbacks(Watcher())
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private class Watcher : Application.ActivityLifecycleCallbacks {

        override fun onActivityResumed(activity: Activity) {
            watch(activity.window.decorView)
        }

        /** Opening or closing a dialog always moves the window focus. */
        private fun watch(root: View) {
            if (root.getTag(R.id.glass_focus_watcher) != null) return
            val listener = ViewTreeObserver.OnWindowFocusChangeListener { update(root) }
            root.setTag(R.id.glass_focus_watcher, listener)
            root.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        }

        private fun update(changed: View) {
            val token = changed.windowParams()?.token ?: return
            // In the order they were opened: the activity first, then its dialogs.
            val windows = WindowInspector.getGlobalWindowViews().filter { it.windowParams()?.token == token }
            val top = windows.indexOfLast { it.isDialog() }
            windows.forEachIndexed { i, root ->
                if (root.isDialog()) watch(root)
                val isScreen = root.isDialog() ||
                    root.windowParams()?.type == WindowManager.LayoutParams.TYPE_BASE_APPLICATION
                if (isScreen) root.findViewById<View>(android.R.id.content)?.frost(i < top)
            }
        }

        private fun View.frost(on: Boolean) {
            if ((getTag(R.id.glass_frosted) == true) == on) return
            setTag(R.id.glass_frosted, on)
            (getTag(R.id.glass_frost_animator) as? ValueAnimator)?.cancel()
            if (!on) {
                setRenderEffect(null)
                return
            }
            val radius = resources.getDimension(R.dimen.glass_blur_behind)
            setTag(R.id.glass_frost_animator, ValueAnimator.ofFloat(radius / 6, radius).apply {
                duration = 180
                addUpdateListener {
                    val r = it.animatedValue as Float
                    setRenderEffect(RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP))
                }
                start()
            })
        }

        private fun View.windowParams() = layoutParams as? WindowManager.LayoutParams

        /** Dimming tells dialogs and sheets apart from popup menus and tooltips. */
        private fun View.isDialog(): Boolean {
            val params = windowParams() ?: return false
            return params.type == WindowManager.LayoutParams.TYPE_APPLICATION &&
                params.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
        override fun onActivityStarted(activity: Activity) {}
        override fun onActivityPaused(activity: Activity) {}
        override fun onActivityStopped(activity: Activity) {}
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
        override fun onActivityDestroyed(activity: Activity) {}
    }
}
