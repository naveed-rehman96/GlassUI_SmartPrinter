package com.glassprint.scanner.app.presentation.crop

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/** Dims everything outside [frameRect] and draws a white border around it. */
class CropOverlayView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    var frameRect: RectF = RectF()
        set(value) {
            field = value
            invalidate()
        }

    private val dimPaint = Paint().apply { color = Color.argb(140, 0, 0, 0) }
    private val borderPaint = Paint().apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (frameRect.width() <= 0f || frameRect.height() <= 0f) return
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawRect(0f, 0f, w, frameRect.top, dimPaint)
        canvas.drawRect(0f, frameRect.bottom, w, h, dimPaint)
        canvas.drawRect(0f, frameRect.top, frameRect.left, frameRect.bottom, dimPaint)
        canvas.drawRect(frameRect.right, frameRect.top, w, frameRect.bottom, dimPaint)
        canvas.drawRect(frameRect, borderPaint)
    }
}
