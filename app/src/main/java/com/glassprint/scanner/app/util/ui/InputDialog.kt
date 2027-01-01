package com.glassprint.scanner.app.util.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.InsetDrawable
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.core.widget.doAfterTextChanged
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.DialogInputBinding
import com.google.android.material.button.MaterialButton

/** One-line text input dialog with inline validation (used for renaming). */
object InputDialog {

    /**
     * @param validate returns a string resource describing what is wrong, or null when [text] is fine.
     */
    fun show(
        context: Context,
        @StringRes title: Int,
        @StringRes hint: Int,
        initial: String,
        @StringRes confirmLabel: Int,
        validate: (String) -> Int?,
        onConfirm: (String) -> Unit
    ): AlertDialog? {
        val activity = context.findActivity() ?: return null
        if (activity.isFinishing || activity.isDestroyed) return null

        val themed = ContextThemeWrapper(context, R.style.ThemeOverlay_App_Dialog)
        val binding = DialogInputBinding.inflate(LayoutInflater.from(themed))
        val dialog = AlertDialog.Builder(context).setView(binding.root).create()

        binding.tvTitle.setText(title)
        binding.til.hint = context.getString(hint)
        binding.et.setText(initial)
        binding.et.setSelection(initial.length)

        fun submit() {
            val value = binding.et.text?.toString()?.trim().orEmpty()
            val problem = validate(value)
            if (problem != null) {
                binding.til.error = context.getString(problem)
                return
            }
            dialog.dismiss()
            onConfirm(value)
        }

        val gap = (8 * context.resources.displayMetrics.density).toInt()
        binding.llButtons.addView(appButton(context, R.style.AppButton, context.getString(confirmLabel)) { submit() })
        binding.llButtons.addView(appButton(context, R.style.AppButton_Text, context.getString(R.string.btn_cancel), gap) { dialog.dismiss() })

        binding.et.doAfterTextChanged { binding.til.error = null }
        binding.et.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) { submit(); true } else false
        }

        dialog.window?.apply {
            setBackgroundDrawable(InsetDrawable(ColorDrawable(Color.TRANSPARENT), (20 * context.resources.displayMetrics.density).toInt()))
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        }
        dialog.show()
        return dialog
    }
}
