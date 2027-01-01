package com.glassprint.scanner.app.util.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.provider.Settings
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import com.glassprint.scanner.app.R

/**
 * Rounded skeleton block with a moving highlight. Use several in a layout as a loading
 * placeholder; the sweep stops when the view is detached or the system "remove animations" is on.
 */
class ShimmerView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val base = ContextCompat.getColor(context, R.color.colorShimmerBase)
    private val highlight = ContextCompat.getColor(context, R.color.colorShimmerHighlight)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val matrix = Matrix()
    private var radius = 10f * resources.displayMetrics.density
    private var shader: LinearGradient? = null
    private var progress = 0f
    private var animator: ValueAnimator? = null

    init {
        val a = context.obtainStyledAttributes(attrs, R.styleable.ShimmerView)
        try {
            radius = a.getDimension(R.styleable.ShimmerView_shimmerRadius, radius)
        } finally {
            a.recycle() // TypedArray is only AutoCloseable from API 31
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        shader = LinearGradient(0f, 0f, w.toFloat(), 0f, intArrayOf(base, highlight, base), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        paint.shader = shader
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val animationsOff = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        if (animationsOff) return
        animator = ValueAnimator.ofFloat(-1f, 1f).apply {
            duration = 1200
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        matrix.setTranslate(progress * width, 0f)
        shader?.setLocalMatrix(matrix)
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(rect, radius, radius, paint)
    }
}
