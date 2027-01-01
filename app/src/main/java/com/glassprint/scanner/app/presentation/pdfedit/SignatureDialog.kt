package com.glassprint.scanner.app.presentation.pdfedit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.InsetDrawable
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.annotation.StringRes
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.DialogSignaturePadBinding
import com.glassprint.scanner.app.util.ui.FeedbackKind
import com.glassprint.scanner.app.util.ui.appButton
import com.glassprint.scanner.app.util.ui.UiFeedback
import com.glassprint.scanner.app.util.ui.findActivityOrNull
import com.google.android.material.button.MaterialButton

/** Draw-your-signature dialog. Returns the ink cropped to its own bounds on a transparent background. */
object SignatureDialog {

    /** [onImport], when set, adds an "import from photo" button; the caller then delivers the picked image itself. */
    fun show(context: Context, previous: Bitmap?, onImport: (() -> Unit)? = null, onResult: (Bitmap) -> Unit) {
        val activity = context.findActivityOrNull() ?: return
        if (activity.isFinishing || activity.isDestroyed) return

        val themed = ContextThemeWrapper(context, R.style.ThemeOverlay_App_Dialog)
        val binding = DialogSignaturePadBinding.inflate(LayoutInflater.from(themed))
        val dialog = androidx.appcompat.app.AlertDialog.Builder(context).setView(binding.root).create()

        binding.pad.strokeColor = Color.parseColor("#0B2A6F")
        binding.pad.strokeWidth = 7f
        binding.pad.setOnTouchListener { v, event ->
            if (event.action == MotionEvent.ACTION_DOWN) binding.tvPadHint.visibility = android.view.View.GONE
            v.parent?.requestDisallowInterceptTouchEvent(true)
            false
        }

        val gap = (8 * context.resources.displayMetrics.density).toInt()
        binding.llButtons.addView(appButton(context, R.style.AppButton, context.getString(R.string.pe_sig_use)) {
            if (binding.pad.isEmpty()) {
                UiFeedback.show(context, R.string.pe_sig_empty, FeedbackKind.WARNING)
            } else {
                trim(binding.pad.getSignatureBitmap())?.let {
                    dialog.dismiss()
                    onResult(it)
                }
            }
        })
        if (previous != null) {
            binding.llButtons.addView(appButton(context, R.style.AppButton_Tonal, context.getString(R.string.pe_sig_use_previous), gap) {
                dialog.dismiss(); onResult(previous)
            })
        }
        if (onImport != null) {
            binding.llButtons.addView(appButton(context, R.style.AppButton_Tonal, context.getString(R.string.pe_sig_import), gap) {
                dialog.dismiss(); onImport()
            })
        }
        binding.llButtons.addView(appButton(context, R.style.AppButton_Text, context.getString(R.string.pe_sig_clear), gap) {
            binding.pad.clear()
            binding.tvPadHint.visibility = android.view.View.VISIBLE
        })

        dialog.window?.setBackgroundDrawable(
            InsetDrawable(ColorDrawable(Color.TRANSPARENT), (20 * context.resources.displayMetrics.density).toInt())
        )
        dialog.show()
    }

    /** Turns a photo of a signature on paper into ink on a transparent background, cropped to the ink. */
    fun fromPhoto(src: Bitmap): Bitmap? {
        val scale = minOf(1f, 1000f / maxOf(src.width, src.height))
        val bmp = if (scale < 1f) Bitmap.createScaledBitmap(src, (src.width * scale).toInt().coerceAtLeast(1), (src.height * scale).toInt().coerceAtLeast(1), true)
                  else src.copy(Bitmap.Config.ARGB_8888, true)
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        for (i in px.indices) {
            val c = px[i]
            val lum = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
            // Paper (bright) becomes transparent, darker strokes keep their strength.
            val alpha = ((215 - lum) * 255 / 120).coerceIn(0, 255)
            px[i] = Color.argb(alpha, 11, 42, 111)
        }
        val out = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        if (bmp !== src) bmp.recycle()
        return trim(out)
    }

    /** Crops fully transparent margins so the placed signature hugs the ink. */
    private fun trim(src: Bitmap): Bitmap? {
        var minX = src.width; var minY = src.height; var maxX = -1; var maxY = -1
        val row = IntArray(src.width)
        for (y in 0 until src.height) {
            src.getPixels(row, 0, src.width, 0, y, src.width, 1)
            for (x in 0 until src.width) if ((row[x] ushr 24) != 0) {
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
            }
        }
        if (maxX < 0) return null
        val pad = 6
        val l = (minX - pad).coerceAtLeast(0); val t = (minY - pad).coerceAtLeast(0)
        val r = (maxX + pad).coerceAtMost(src.width - 1); val b = (maxY + pad).coerceAtMost(src.height - 1)
        return Bitmap.createBitmap(src, l, t, r - l + 1, b - t + 1)
    }
}
