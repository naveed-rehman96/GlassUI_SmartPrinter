package com.glassprint.scanner.app.util.ui

import android.view.HapticFeedbackConstants
import android.os.Build
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import com.glassprint.scanner.app.R
import com.google.android.material.color.MaterialColors
import com.google.android.material.snackbar.Snackbar

enum class FeedbackKind { INFO, SUCCESS, ERROR, WARNING }

/**
 * App-wide replacement for Toasts: a rounded, icon-led Snackbar with an optional action
 * ("Undo", "Open", "Retry"). Falls back to a Toast when the context is not an Activity.
 */
object UiFeedback {

    private const val ACTION_DURATION_MS = 5000

    fun show(
        context: Context,
        @StringRes message: Int,
        kind: FeedbackKind = FeedbackKind.INFO,
        long: Boolean = false,
        @StringRes actionLabel: Int = 0,
        action: (() -> Unit)? = null
    ) = show(
        context, context.getString(message), kind, long,
        if (actionLabel != 0) context.getString(actionLabel) else null, action
    )

    fun show(
        context: Context,
        message: String,
        kind: FeedbackKind = FeedbackKind.INFO,
        long: Boolean = false,
        actionLabel: String? = null,
        action: (() -> Unit)? = null
    ) {
        val activity = context.findActivity()
        val root = activity?.findViewById<View>(android.R.id.content)
        if (activity == null || activity.isFinishing || activity.isDestroyed || root == null) {
            Toast.makeText(context, message, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
            return
        }

        val duration = when {
            action != null -> ACTION_DURATION_MS // long enough to read the message and reach "Undo"
            long || kind == FeedbackKind.ERROR -> Snackbar.LENGTH_LONG
            else -> Snackbar.LENGTH_SHORT
        }
        val snackbar = Snackbar.make(root, message, duration)
        val view = snackbar.view
        val density = view.resources.displayMetrics.density

        val (background, textColor) = when (kind) {
            FeedbackKind.SUCCESS -> color(context, R.color.fbSuccess) to Color.WHITE
            FeedbackKind.ERROR -> color(context, R.color.fbError) to Color.WHITE
            FeedbackKind.WARNING -> color(context, R.color.fbWarning) to Color.WHITE
            FeedbackKind.INFO -> MaterialColors.getColor(view, com.google.android.material.R.attr.colorSurfaceInverse, Color.DKGRAY) to
                MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnSurfaceInverse, Color.WHITE)
        }
        view.background = GradientDrawable().apply {
            cornerRadius = 16 * density
            setColor(background)
        }
        (view.layoutParams as? ViewGroup.MarginLayoutParams)?.let {
            val margin = (16 * density).toInt()
            it.setMargins(margin, margin, margin, margin)
            view.layoutParams = it
        }
        view.elevation = 6 * density

        view.findViewById<TextView>(com.google.android.material.R.id.snackbar_text)?.apply {
            setTextColor(textColor)
            maxLines = 4
            textSize = 14.5f
            compoundDrawablePadding = (12 * density).toInt()
            val icon = ContextCompat.getDrawable(context, iconFor(kind))?.mutate()?.apply { setTint(textColor) }
            icon?.setBounds(0, 0, (22 * density).toInt(), (22 * density).toInt())
            setCompoundDrawablesRelative(icon, null, null, null)
        }

        if (actionLabel != null && action != null) {
            snackbar.setActionTextColor(if (kind == FeedbackKind.INFO) MaterialColors.getColor(view, androidx.appcompat.R.attr.colorPrimary, Color.WHITE) else Color.WHITE)
            snackbar.setAction(actionLabel) { action() }
        }
        // Sit above the bottom navigation on the main screen.
        activity.findViewById<View>(R.id.bottom_nav)?.takeIf { it.visibility == View.VISIBLE }?.let { snackbar.anchorView = it }
        when (kind) {
            FeedbackKind.SUCCESS -> root.performHapticFeedback(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK
            )
            FeedbackKind.ERROR -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) root.performHapticFeedback(HapticFeedbackConstants.REJECT)
            else -> Unit
        }
        snackbar.show()
    }

    fun success(context: Context, @StringRes message: Int) = show(context, message, FeedbackKind.SUCCESS)
    fun error(context: Context, @StringRes message: Int) = show(context, message, FeedbackKind.ERROR)
    fun warning(context: Context, @StringRes message: Int) = show(context, message, FeedbackKind.WARNING)

    @DrawableRes
    private fun iconFor(kind: FeedbackKind) = when (kind) {
        FeedbackKind.SUCCESS -> R.drawable.ic_fb_success
        FeedbackKind.ERROR -> R.drawable.ic_fb_error
        FeedbackKind.WARNING -> R.drawable.ic_fb_warning
        FeedbackKind.INFO -> R.drawable.ic_fb_info
    }

    private fun color(context: Context, res: Int) = ContextCompat.getColor(context, res)
}

fun Context.findActivityOrNull(): Activity? = findActivity()

internal fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}
