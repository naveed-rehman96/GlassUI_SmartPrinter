package com.glassprint.scanner.app.presentation.scanner.customViews

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.util.AttributeSet
import android.view.View
import org.opencv.core.Point
import java.util.concurrent.atomic.AtomicReference

class ScannerOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    // Immutable snapshot swapped atomically — onDraw (UI thread) always sees a
    // consistent state written by the analysis thread.
    private class OverlayState(
        val corners: Array<Point>?,
        val imgW: Int,
        val imgH: Int,
        val confidence: Float
    )
    private val state = AtomicReference(OverlayState(null, 1, 1, 0f))

    private val dp get() = resources.displayMetrics.density

    // Paints are reused across frames; colors are set per-draw from confidence.
    private val edgePaint  = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fillPaint  = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dotFill    = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Color.WHITE }
    private val dotRing    = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    // Traffic-light colour based on detection confidence.
    private fun edgeColor(confidence: Float): Int = when {
        confidence >= 0.65f -> Color.argb(230,  50, 220, 110)   // green
        confidence >= 0.40f -> Color.argb(230, 255, 215,   0)   // yellow
        else                -> Color.argb(230, 255, 140,   0)   // orange
    }

    /** Called from the analysis thread — atomically publishes corners then schedules redraw. */
    fun updateCorners(pts: Array<Point>?, imageWidth: Int, imageHeight: Int, confidence: Float = 0f) {
        state.set(OverlayState(
            corners    = pts,
            imgW       = if (imageWidth  > 0) imageWidth  else 1,
            imgH       = if (imageHeight > 0) imageHeight else 1,
            confidence = confidence
        ))
        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val snap = state.get()
        val pts  = snap.corners ?: return
        if (pts.size != 4) return

        // ── Coordinate transform ─────────────────────────────────────────────────
        // PreviewView is set to FIT_CENTER: scale uniformly by the SMALLER factor so the
        // full frame fits inside the view (letterbox), then center on both axes.
        // All detected corners are guaranteed to map to on-screen positions.
        val scale   = minOf(width.toFloat() / snap.imgW, height.toFloat() / snap.imgH)
        val offsetX = (width  - snap.imgW * scale) / 2f
        val offsetY = (height - snap.imgH * scale) / 2f
        val mapped  = pts.map {
            PointF(it.x.toFloat() * scale + offsetX, it.y.toFloat() * scale + offsetY)
        }

        val color = edgeColor(snap.confidence)
        val r = Color.red(color); val g = Color.green(color); val b = Color.blue(color)

        // ── Quad fill (FairScan-style: very subtle, just marks the interior) ─────
        fillPaint.color = Color.argb(45, r, g, b)
        val path = Path().apply {
            moveTo(mapped[0].x, mapped[0].y)
            lineTo(mapped[1].x, mapped[1].y)
            lineTo(mapped[2].x, mapped[2].y)
            lineTo(mapped[3].x, mapped[3].y)
            close()
        }
        canvas.drawPath(path, fillPaint)

        // ── Edge lines (FairScan QuadOverlay: drawLine for each of the 4 sides) ──
        edgePaint.color       = color
        edgePaint.strokeWidth = 4f * dp
        for (i in 0 until 4) {
            canvas.drawLine(
                mapped[i].x,           mapped[i].y,
                mapped[(i + 1) % 4].x, mapped[(i + 1) % 4].y,
                edgePaint
            )
        }

        // ── Corner handles (FairScan: drawCircle at each corner) ─────────────────
        // White filled disc + coloured ring — clearly visible on any background.
        val handleR = 16f * dp
        dotRing.color       = color
        dotRing.strokeWidth = 3f * dp
        mapped.forEach { p ->
            canvas.drawCircle(p.x, p.y, handleR, dotFill)
            canvas.drawCircle(p.x, p.y, handleR, dotRing)
        }
    }
}
