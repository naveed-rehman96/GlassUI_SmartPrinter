package com.glassprint.scanner.app.util.ui.glass

import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.AttributeSet
import androidx.annotation.Keep
import com.glassprint.scanner.app.R
import org.xmlpull.v1.XmlPullParser

/**
 * A pane of glass: translucent body, light falling on its upper part, a rim that is bright where the
 * light hits (top left, bottom right) and fades in between, and a soft shadow outside the pane only,
 * so the shadow never muddies the see-through body. `<shape>` strokes cannot carry a gradient.
 *
 * Used from XML as `<drawable class="…GlassDrawable" app:glassFillStart="…" … />`.
 */
@Keep
class GlassDrawable : Drawable() {

    private var fillStart = 0
    private var fillEnd = 0
    private var sheen = 0
    private var rimBright = 0
    private var rimDim = 0
    private var shadow = 0
    private var radius = 0f
    private var rimWidth = 0f
    private var shadowSize = 0f
    private var topCornersOnly = false
    private var drawableAlpha = 255
    private val state = State()

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val light = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val body = RectF()
    private val bodyPath = Path()
    private val rimPath = Path()
    private val scratch = RectF()

    override fun inflate(r: Resources, parser: XmlPullParser, attrs: AttributeSet, theme: Resources.Theme?) {
        super.inflate(r, parser, attrs, theme)
        val a = theme?.obtainStyledAttributes(attrs, R.styleable.GlassDrawable, 0, 0)
            ?: r.obtainAttributes(attrs, R.styleable.GlassDrawable)
        try {
            fillStart = a.getColor(R.styleable.GlassDrawable_glassFillStart, 0)
            fillEnd = a.getColor(R.styleable.GlassDrawable_glassFillEnd, fillStart)
            sheen = a.getColor(R.styleable.GlassDrawable_glassSheen, 0)
            rimBright = a.getColor(R.styleable.GlassDrawable_glassRimBright, 0)
            rimDim = a.getColor(R.styleable.GlassDrawable_glassRimDim, rimBright)
            shadow = a.getColor(R.styleable.GlassDrawable_glassShadow, 0)
            radius = a.getDimension(R.styleable.GlassDrawable_glassRadius, 0f)
            rimWidth = a.getDimension(R.styleable.GlassDrawable_glassRimWidth, r.getDimension(R.dimen.glass_rim))
            shadowSize = a.getDimension(R.styleable.GlassDrawable_glassShadowSize, 0f)
            topCornersOnly = a.getBoolean(R.styleable.GlassDrawable_glassTopCornersOnly, false)
            // Light and dark colours differ: cached copies must be dropped when the theme changes.
            state.configurations = changingConfigurations or a.changingConfigurations
        } finally {
            a.recycle()
        }
    }

    override fun onBoundsChange(bounds: Rect) {
        // Light comes from above, so the shadow needs room mostly below.
        body.set(bounds)
        body.left += shadowSize / 2
        body.right -= shadowSize / 2
        body.bottom -= shadowSize
        if (body.width() <= 0f || body.height() <= 0f) {
            body.setEmpty()
            return
        }
        bodyPath.setPane(body, 0f)
        rimPath.setPane(body, rimWidth / 2)
        rim.strokeWidth = rimWidth

        fill.shader = LinearGradient(
            body.left, body.top, body.right, body.bottom, fillStart, fillEnd, Shader.TileMode.CLAMP
        )
        // Fixed reach: on a tall card the highlight stays at its top edge.
        val reach = minOf(body.height() * 0.6f, radius.coerceAtMost(body.height()) * 2.5f).coerceAtLeast(1f)
        light.shader = LinearGradient(
            0f, body.top, 0f, body.top + reach, sheen, sheen and 0x00FFFFFF, Shader.TileMode.CLAMP
        )
        rim.shader = LinearGradient(
            body.left, body.top, body.right, body.bottom,
            intArrayOf(rimBright, rimDim, rimDim, rimBright), floatArrayOf(0f, 0.35f, 0.7f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    private fun Path.setPane(rect: RectF, inset: Float) {
        scratch.set(rect)
        scratch.inset(inset, inset)
        val corner = (minOf(radius, rect.width() / 2, rect.height() / 2) - inset).coerceAtLeast(0f)
        reset()
        if (topCornersOnly) {
            addRoundRect(
                scratch, floatArrayOf(corner, corner, corner, corner, 0f, 0f, 0f, 0f), Path.Direction.CW
            )
        } else {
            addRoundRect(scratch, corner, corner, Path.Direction.CW)
        }
    }

    override fun draw(canvas: Canvas) {
        if (body.isEmpty) return
        if (shadowSize > 0f && Color.alpha(shadow) > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            drawShadow(canvas)
        }
        canvas.drawPath(bodyPath, fill)
        if (Color.alpha(sheen) > 0) canvas.drawPath(bodyPath, light)
        canvas.drawPath(rimPath, rim)
    }

    private fun drawShadow(canvas: Canvas) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val save = canvas.save()
        canvas.clipOutPath(bodyPath)
        shade.color = shadow
        shade.alpha = Color.alpha(shadow) * drawableAlpha / 255 / SHADOW_STEPS
        val corner = minOf(radius, body.width() / 2, body.height() / 2)
        for (i in 1..SHADOW_STEPS) {
            val spread = shadowSize / 2 * i / SHADOW_STEPS
            scratch.set(body)
            scratch.inset(-spread, -spread)
            scratch.offset(0f, shadowSize / 2)
            canvas.drawRoundRect(scratch, corner + spread, corner + spread, shade)
        }
        canvas.restoreToCount(save)
    }

    override fun getOutline(outline: Outline) {
        if (body.isEmpty) return
        scratch.set(body)
        outline.setRoundRect(
            scratch.left.toInt(), scratch.top.toInt(), scratch.right.toInt(), scratch.bottom.toInt(),
            minOf(radius, body.width() / 2, body.height() / 2)
        )
        outline.alpha = 0f // see-through: an elevation shadow would show inside the pane
    }

    override fun setAlpha(alpha: Int) {
        drawableAlpha = alpha
        fill.alpha = alpha
        light.alpha = alpha
        rim.alpha = alpha
        invalidateSelf()
    }

    override fun getAlpha(): Int = drawableAlpha

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fill.colorFilter = colorFilter
        light.colorFilter = colorFilter
        rim.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun getConstantState(): ConstantState = state

    /** Ripple and layer drawables copy their children through this. */
    private inner class State : ConstantState() {
        var configurations = 0

        override fun getChangingConfigurations(): Int = configurations

        override fun newDrawable(): Drawable {
            val source = this@GlassDrawable
            return GlassDrawable().apply {
                fillStart = source.fillStart
                fillEnd = source.fillEnd
                sheen = source.sheen
                rimBright = source.rimBright
                rimDim = source.rimDim
                shadow = source.shadow
                radius = source.radius
                rimWidth = source.rimWidth
                shadowSize = source.shadowSize
                topCornersOnly = source.topCornersOnly
                state.configurations = source.state.configurations
            }
        }
    }

    private companion object {
        const val SHADOW_STEPS = 4
    }
}
