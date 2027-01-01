package com.glassprint.scanner.app.util.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.InsetDrawable
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.DialogAppBinding
import com.google.android.material.button.MaterialButton

/**
 * Friendly confirmation / error dialog: tinted icon, title, message and stacked buttons
 * (primary filled, optional tonal and text actions). Use instead of plain AlertDialogs.
 */
class AppDialog private constructor(private val context: Context) {

    private class Action(val label: String, val style: Int, val onClick: (() -> Unit)?)

    private var kind = FeedbackKind.INFO
    @DrawableRes private var iconRes = 0
    private var title: String? = null
    private var message: CharSequence? = null
    private var cancelable = true
    private val actions = mutableListOf<Action>()
    private var onDismiss: (() -> Unit)? = null

    fun kind(kind: FeedbackKind) = apply { this.kind = kind }
    fun icon(@DrawableRes icon: Int) = apply { iconRes = icon }
    fun title(text: String) = apply { title = text }
    fun title(@StringRes res: Int) = apply { title = context.getString(res) }
    fun message(text: CharSequence) = apply { message = text }
    fun message(@StringRes res: Int) = apply { message = context.getString(res) }
    fun cancelable(value: Boolean) = apply { cancelable = value }
    fun onDismiss(block: () -> Unit) = apply { onDismiss = block }

    /** Main filled button. [destructive] turns it red. */
    fun primary(label: String, destructive: Boolean = false, onClick: (() -> Unit)? = null) =
        apply { actions += Action(label, if (destructive) R.style.AppButton_Destructive else R.style.AppButton, onClick) }

    fun primary(@StringRes label: Int, destructive: Boolean = false, onClick: (() -> Unit)? = null) =
        primary(context.getString(label), destructive, onClick)

    fun tonal(label: String, onClick: (() -> Unit)? = null) =
        apply { actions += Action(label, R.style.AppButton_Tonal, onClick) }

    fun tonal(@StringRes label: Int, onClick: (() -> Unit)? = null) = tonal(context.getString(label), onClick)

    fun secondary(label: String, onClick: (() -> Unit)? = null) =
        apply { actions += Action(label, R.style.AppButton_Text, onClick) }

    fun secondary(@StringRes label: Int, onClick: (() -> Unit)? = null) = secondary(context.getString(label), onClick)

    fun show(): AlertDialog? {
        val activity = context.findActivity()
        if (activity == null || activity.isFinishing || activity.isDestroyed) return null

        val themed = ContextThemeWrapper(context, R.style.ThemeOverlay_App_Dialog)
        val binding = DialogAppBinding.inflate(LayoutInflater.from(themed))
        val dialog = AlertDialog.Builder(context).setView(binding.root).setCancelable(cancelable).create()

        val (circle, tint, defaultIcon) = when (kind) {
            FeedbackKind.SUCCESS -> Triple(R.drawable.bg_kind_circle_success, R.color.colorSuccess, R.drawable.ic_fb_success)
            FeedbackKind.ERROR -> Triple(R.drawable.bg_kind_circle_error, R.color.colorError, R.drawable.ic_fb_error)
            FeedbackKind.WARNING -> Triple(R.drawable.bg_kind_circle_warning, R.color.colorWarning, R.drawable.ic_fb_warning)
            FeedbackKind.INFO -> Triple(R.drawable.glass_icon_circle, R.color.colorPrimary, R.drawable.ic_fb_info)
        }
        binding.flIcon.setBackgroundResource(circle)
        binding.ivIcon.setImageResource(if (iconRes != 0) iconRes else defaultIcon)
        binding.ivIcon.setColorFilter(ContextCompat.getColor(context, tint))

        binding.tvTitle.text = title
        binding.tvTitle.visibility = if (title.isNullOrEmpty()) View.GONE else View.VISIBLE
        binding.tvMessage.text = message
        binding.tvMessage.visibility = if (message.isNullOrEmpty()) View.GONE else View.VISIBLE

        val gap = (8 * context.resources.displayMetrics.density).toInt()
        actions.forEachIndexed { index, action ->
            val button = appButton(context, action.style, action.label, if (index > 0) gap else 0) {
                dialog.dismiss()
                action.onClick?.invoke()
            }
            binding.llButtons.addView(button)
        }
        if (actions.isEmpty()) binding.llButtons.visibility = View.GONE

        dialog.window?.setBackgroundDrawable(
            InsetDrawable(ColorDrawable(Color.TRANSPARENT), (20 * context.resources.displayMetrics.density).toInt())
        )
        dialog.setOnDismissListener { onDismiss?.invoke() }
        dialog.show()
        return dialog
    }

    companion object {
        fun with(context: Context) = AppDialog(context)
    }
}
