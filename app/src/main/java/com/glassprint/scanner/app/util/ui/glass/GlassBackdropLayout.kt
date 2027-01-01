package com.glassprint.scanner.app.util.ui.glass

import android.content.Context
import android.graphics.Canvas
import android.graphics.RenderNode
import android.os.Build
import android.util.AttributeSet
import android.widget.FrameLayout
import androidx.annotation.RequiresApi

/**
 * Holds the content that a [GlassBlurLayout] floats over. On Android 12+ its children are drawn
 * through a shared [RenderNode], so the glass panel can redraw the same content blurred on the GPU:
 * no bitmaps, no copies. On older versions it is a plain FrameLayout.
 */
class GlassBackdropLayout @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val recorder: Recorder? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Recorder() else null

    override fun dispatchDraw(canvas: Canvas) {
        if (recorder != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && canvas.isHardwareAccelerated) {
            recorder.record(width, height) { super.dispatchDraw(it) }
            recorder.drawInto(canvas)
        } else {
            super.dispatchDraw(canvas)
        }
    }

    /** Draws the last recorded content; false when there is none yet. */
    @RequiresApi(Build.VERSION_CODES.S)
    internal fun drawContent(canvas: Canvas): Boolean = recorder?.drawInto(canvas) ?: false

    @RequiresApi(Build.VERSION_CODES.S)
    private class Recorder {
        private val node = RenderNode("glass-backdrop")

        inline fun record(width: Int, height: Int, draw: (Canvas) -> Unit) {
            node.setPosition(0, 0, width, height)
            val recording = node.beginRecording(width, height)
            try {
                draw(recording)
            } finally {
                node.endRecording()
            }
        }

        fun drawInto(canvas: Canvas): Boolean {
            if (!node.hasDisplayList()) return false
            canvas.drawRenderNode(node)
            return true
        }
    }
}
