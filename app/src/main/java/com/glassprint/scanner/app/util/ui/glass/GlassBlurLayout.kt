package com.glassprint.scanner.app.util.ui.glass

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Outline
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.glassprint.scanner.app.R

/**
 * Floating frosted-glass panel. On Android 12+ it blurs the [GlassBackdropLayout] named by
 * `app:glassBackdrop`; elsewhere (and on software canvases) it draws a nearly opaque glass surface.
 * Meant for single floating bars, not for list items.
 */
class GlassBlurLayout @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val backdropId: Int
    private val cornerRadius: Float
    private var backdrop: GlassBackdropLayout? = null
    private val overlay = ContextCompat.getDrawable(context, R.drawable.glass_nav_overlay)!!
    private val fallback = ContextCompat.getDrawable(context, R.drawable.glass_nav_overlay_fallback)!!
    private val blur: Blur? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Blur() else null

    /** The content below moved: what we blur is different now. */
    private val onScroll = ViewTreeObserver.OnScrollChangedListener { invalidate() }

    init {
        val a = context.obtainStyledAttributes(attrs, R.styleable.GlassBlurLayout)
        try {
            backdropId = a.getResourceId(R.styleable.GlassBlurLayout_glassBackdrop, 0)
            cornerRadius = a.getDimension(R.styleable.GlassBlurLayout_glassCornerRadius, 0f)
        } finally {
            a.recycle() // TypedArray is only AutoCloseable from API 31
        }
        setWillNotDraw(false)
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) =
                outline.setRoundRect(0, 0, view.width, view.height, cornerRadius)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        backdrop = if (backdropId != 0) rootView.findViewById(backdropId) else null
        if (blur != null && backdrop != null) viewTreeObserver.addOnScrollChangedListener(onScroll)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnScrollChangedListener(onScroll)
        backdrop = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val source = backdrop
        val blurred = blur != null && source != null && canvas.isHardwareAccelerated &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blur.draw(canvas, source)
        val surface = if (blurred) overlay else fallback
        surface.setBounds(0, 0, width, height)
        surface.draw(canvas)
        super.onDraw(canvas)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private inner class Blur {
        private val node = RenderNode("glass-blur").apply {
            val radius = resources.getDimension(R.dimen.glass_blur_bar)
            // Colours are boosted before blurring, as frosting alone washes them out to grey.
            val vivid = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.7f) })
            setRenderEffect(
                RenderEffect.createBlurEffect(
                    radius, radius, RenderEffect.createColorFilterEffect(vivid), Shader.TileMode.CLAMP
                )
            )
        }
        private val gradient = ContextCompat.getDrawable(context, R.drawable.gradient_background)!!
        private val mine = IntArray(2)
        private val theirs = IntArray(2)

        fun draw(canvas: Canvas, source: GlassBackdropLayout): Boolean {
            getLocationInWindow(mine)
            source.getLocationInWindow(theirs)
            node.setPosition(0, 0, width, height)
            val recording = node.beginRecording(width, height)
            val drawn: Boolean
            try {
                // The window gradient first: the content itself is transparent.
                recording.translate(-mine[0].toFloat(), -mine[1].toFloat())
                gradient.setBounds(0, 0, rootView.width, rootView.height)
                gradient.draw(recording)
                recording.translate(theirs[0].toFloat(), theirs[1].toFloat())
                drawn = source.drawContent(recording)
            } finally {
                node.endRecording()
            }
            if (drawn) canvas.drawRenderNode(node)
            return drawn
        }
    }
}
