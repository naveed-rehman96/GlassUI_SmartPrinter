package com.glassprint.scanner.app.util.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.InsetDrawable
import android.view.LayoutInflater
import android.view.View
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.DialogProgressBinding

/**
 * Staged progress dialog for long operations: title, stage text ("Adding image 2 of 5"), a
 * determinate bar once [setProgress] is called, and an optional Cancel button.
 * Drop-in for the old spinner dialogs: `show()` / `dismiss()` behave the same.
 */
class AppProgress private constructor(
    private val context: Context,
    title: String,
    onCancel: (() -> Unit)?
) {
    private val binding = DialogProgressBinding.inflate(LayoutInflater.from(context))
    private val dialog: AlertDialog = AlertDialog.Builder(context).setView(binding.root).setCancelable(false).create()

    val isShowing: Boolean get() = dialog.isShowing

    init {
        binding.tvTitle.text = title
        if (onCancel != null) {
            binding.btnCancel.visibility = View.VISIBLE
            binding.btnCancel.setOnClickListener {
                dismiss()
                onCancel()
            }
        }
        dialog.window?.setBackgroundDrawable(
            InsetDrawable(ColorDrawable(Color.TRANSPARENT), (24 * context.resources.displayMetrics.density).toInt())
        )
    }

    fun show(): AppProgress {
        val activity = context.findActivity()
        if (activity != null && !activity.isFinishing && !activity.isDestroyed && !dialog.isShowing) dialog.show()
        return this
    }

    fun setStage(text: String) {
        binding.tvStage.text = text
        binding.tvStage.visibility = View.VISIBLE
    }

    /** Switches from the spinner to a determinate bar, e.g. page 2 of 5. */
    fun setProgress(current: Int, total: Int, stage: String? = null) {
        if (total <= 0) return
        binding.bar.visibility = View.VISIBLE
        binding.bar.max = total
        binding.bar.setProgressCompat(current.coerceIn(0, total), true)
        binding.tvCount.visibility = View.VISIBLE
        binding.tvCount.text = context.getString(R.string.progress_count, current.coerceIn(0, total), total)
        if (stage != null) setStage(stage)
    }

    fun dismiss() {
        try {
            if (dialog.isShowing) dialog.dismiss()
        } catch (_: IllegalArgumentException) {
            // window already gone (activity destroyed)
        }
    }

    companion object {
        fun create(context: Context, @StringRes title: Int, onCancel: (() -> Unit)? = null) =
            AppProgress(context, context.getString(title), onCancel)

        fun create(context: Context, title: String, onCancel: (() -> Unit)? = null) =
            AppProgress(context, title, onCancel)
    }
}
