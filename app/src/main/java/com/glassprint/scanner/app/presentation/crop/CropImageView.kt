package com.glassprint.scanner.app.presentation.crop

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.appcompat.widget.AppCompatImageView
import kotlin.math.max

/**
 * Pan/zoom image view used by [PhotoCropActivity]. The bitmap is moved under a fixed
 * [frameRect] via a plain Matrix (scaleType = MATRIX); [getCroppedBitmap] renders exactly
 * what is visible inside that frame, independent of how the user panned/zoomed.
 */
class CropImageView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : AppCompatImageView(context, attrs) {

    private var sourceBitmap: Bitmap? = null
    private val matrixValues = FloatArray(9)
    private var minScale = 1f
    private var maxScale = 1f
    private var lastX = 0f
    private var lastY = 0f

    var frameRect: RectF = RectF()

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val current = currentScale()
                val targetScale = (current * detector.scaleFactor).coerceIn(minScale, maxScale)
                val factor = if (current == 0f) 1f else targetScale / current
                imageMatrix = Matrix(imageMatrix).apply {
                    postScale(factor, factor, detector.focusX, detector.focusY)
                }
                constrainToFrame()
                return true
            }
        }
    )

    init {
        scaleType = ScaleType.MATRIX
    }

    fun setBitmap(bitmap: Bitmap, frame: RectF) {
        sourceBitmap = bitmap
        frameRect = frame
        setImageBitmap(bitmap)
        post { resetMatrix() }
    }

    /** Switches the crop frame (e.g. a new aspect ratio) and re-fits the image into it. */
    fun setFrame(frame: RectF) {
        frameRect = frame
        if (sourceBitmap != null) resetMatrix()
    }

    /** Re-fits the current bitmap into [frameRect], discarding pan/zoom/rotation. */
    fun reset() = resetMatrix()

    fun flipHorizontal() {
        imageMatrix = Matrix(imageMatrix).apply { postScale(-1f, 1f, frameRect.centerX(), frameRect.centerY()) }
        constrainToFrame()
    }

    fun flipVertical() {
        imageMatrix = Matrix(imageMatrix).apply { postScale(1f, -1f, frameRect.centerX(), frameRect.centerY()) }
        constrainToFrame()
    }

    /** Rotates by an arbitrary angle (used by both the 90° button and the straighten slider). */
    fun rotateBy(degrees: Float) {
        if (degrees == 0f) return
        val bmp = sourceBitmap ?: return
        val centerX = frameRect.centerX()
        val centerY = frameRect.centerY()
        imageMatrix = Matrix(imageMatrix).apply { postRotate(degrees, centerX, centerY) }
        val mapped = RectF(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat())
        imageMatrix.mapRect(mapped)
        if (mapped.width() < frameRect.width() || mapped.height() < frameRect.height()) {
            val extra = max(frameRect.width() / mapped.width(), frameRect.height() / mapped.height())
            imageMatrix = Matrix(imageMatrix).apply { postScale(extra, extra, centerX, centerY) }
        }
        constrainToFrame()
    }

    private fun resetMatrix() {
        val bmp = sourceBitmap ?: return
        if (frameRect.width() <= 0f || frameRect.height() <= 0f) return
        val scale = max(frameRect.width() / bmp.width, frameRect.height() / bmp.height)
        minScale = scale
        maxScale = scale * 6f
        val dx = frameRect.left + (frameRect.width() - bmp.width * scale) / 2f
        val dy = frameRect.top + (frameRect.height() - bmp.height * scale) / 2f
        imageMatrix = Matrix().apply {
            postScale(scale, scale)
            postTranslate(dx, dy)
        }
    }

    private fun currentScale(): Float {
        imageMatrix.getValues(matrixValues)
        return matrixValues[Matrix.MSCALE_X]
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x; lastY = event.y
            }
            MotionEvent.ACTION_MOVE -> {
                if (!scaleDetector.isInProgress && event.pointerCount == 1) {
                    val dx = event.x - lastX
                    val dy = event.y - lastY
                    imageMatrix = Matrix(imageMatrix).apply { postTranslate(dx, dy) }
                    constrainToFrame()
                }
                lastX = event.x; lastY = event.y
            }
        }
        return true
    }

    /** Pulls the bitmap back so it always fully covers [frameRect] after a pan or zoom. */
    private fun constrainToFrame() {
        val bmp = sourceBitmap ?: return
        val mapped = RectF(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat())
        imageMatrix.mapRect(mapped)

        var dx = 0f
        var dy = 0f
        if (mapped.left > frameRect.left) dx = frameRect.left - mapped.left
        if (mapped.right < frameRect.right) dx = frameRect.right - mapped.right
        if (mapped.top > frameRect.top) dy = frameRect.top - mapped.top
        if (mapped.bottom < frameRect.bottom) dy = frameRect.bottom - mapped.bottom

        if (dx != 0f || dy != 0f) {
            imageMatrix = Matrix(imageMatrix).apply { postTranslate(dx, dy) }
        }
    }

    fun rotate90() = rotateBy(90f)

    /** Renders exactly what's visible inside [frameRect] into a same-size bitmap. */
    fun getCroppedBitmap(): Bitmap? {
        val bmp = sourceBitmap ?: return null
        val w = frameRect.width().toInt().coerceAtLeast(1)
        val h = frameRect.height().toInt().coerceAtLeast(1)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        val m = Matrix(imageMatrix).apply { postTranslate(-frameRect.left, -frameRect.top) }
        canvas.drawBitmap(bmp, m, null)
        return out
    }
}
