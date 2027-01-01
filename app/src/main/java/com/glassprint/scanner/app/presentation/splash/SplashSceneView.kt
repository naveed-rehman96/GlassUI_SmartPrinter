package com.glassprint.scanner.app.presentation.splash

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.provider.Settings
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.presentation.splash.SplashTimeline.part
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Full-screen animated splash scene: drifting sapphire aurora orbs, subtle radial blueprint dot
 * matrix, rising bokeh particles, rotating orbital tech rings, cascading Wi-Fi waves, and a
 * 3-act smart printer (Wireless Print -> Holographic Scan + OCR sparkles -> PDF Conversion).
 *
 * Owns the single ValueAnimator clock of the splash; all sibling views read from [onFrame].
 * The printer hero is authored in a 240 x 240 design space mapped onto [setPrinterBounds].
 * Zero allocations happen during [onDraw].
 */
class SplashSceneView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    /** Called every frame with total elapsed time and current loop time, both in ms. */
    var onFrame: ((elapsed: Float, loopTime: Float) -> Unit)? = null

    var elapsed = 0f
        private set
    private var time = 0f
    val loopTime get() = time

    /**
     * True once frames draw smoothly. Start-up work blocks the first frames, so the system splash
     * stays up until then and the animation starts cleanly from frame 0 when visible.
     */
    var ready = false
        private set
    private var lastPlayTime = -1L
    private var smoothFrames = 0

    /** False when the user turned animations off; the scene renders a finished still frame. */
    val animated =
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f

    private val density = resources.displayMetrics.density
    private val printer = RectF()

    private val clock = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = SplashTimeline.LOOP.toLong()
        interpolator = LinearInterpolator()
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener { nextFrame(it.currentPlayTime) }
    }

    // ---- paints & shaders (pre-allocated once) ------------------------------------------------

    private val background = Paint()
    private val orbPaint1 = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orbPaint2 = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orbPaint3 = Paint(Paint.ANTI_ALIAS_FLAG)
    private var orbRadius1 = 1f
    private var orbRadius2 = 1f
    private var orbRadius3 = 1f

    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shaded = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val dashedRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 1.4f
        pathEffect = DashPathEffect(floatArrayOf(9f, 9f), 0f)
    }
    private val badgeText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 13.5f
        letterSpacing = 0.05f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    private val bodyShade = vertical(BODY_TOP, BODY_BOTTOM, Color.WHITE, 0xFFE8F1FE.toInt())
    private val panelShade = vertical(PANEL_TOP, BODY_BOTTOM, 0xFFD9E8FB.toInt(), 0xFFC0D7F6.toInt())
    private val trayShade = vertical(42f, 84f, 0xFFD5E5FA.toInt(), 0xFFA6C5F0.toInt())
    private val slotShadow = vertical(0f, 14f, 0x54061242, 0x00061242)
    private val beamTrail = vertical(-40f, 0f, 0x0022D3EE, 0x8522D3EE.toInt())
    private val beamBloom = vertical(0f, 14f, 0x6622D3EE, 0x0022D3EE)
    private val stageDiscShade = RadialGradient(
        CX - 22f, 94f, 108f,
        intArrayOf(0x287DE8FF, 0x16FFFFFF, 0x080A1F6B),
        floatArrayOf(0f, 0.55f, 1f),
        Shader.TileMode.CLAMP
    )
    private val sheenShade = LinearGradient(
        -30f, 0f, 30f, 0f,
        intArrayOf(0x00FFFFFF, 0x787DE8FF, 0xCCFFFFFF.toInt(), 0x787DE8FF, 0x00FFFFFF),
        null,
        Shader.TileMode.CLAMP
    )

    private val rect = RectF()
    private val arcRect = RectF()
    private val body = RectF(BODY_LEFT, BODY_TOP, BODY_RIGHT, BODY_BOTTOM)
    private val pageClip = Path().apply {
        addRoundRect(RectF(0f, 0f, PAGE_W, PAGE_H), 5f, 5f, Path.Direction.CW)
    }
    private val brackets = Path()
    private val checkPath = Path().apply {
        moveTo(-4.2f, 0.2f)
        lineTo(-1.1f, 3.4f)
        lineTo(4.6f, -3.2f)
    }
    private val traySupport = Path().apply {
        moveTo(68f, 86f); lineTo(75f, 49f); quadTo(76f, 42f, 83f, 42f)
        lineTo(157f, 42f); quadTo(164f, 42f, 165f, 49f); lineTo(172f, 86f); close()
    }

    /**
     * Floating bokeh & sparkle particles:
     * [xFrac, yFrac, radiusDp, riseSpeed, phase, isCyan (0 or 1)]
     */
    private val particles = floatArrayOf(
        .08f, .16f, 2.0f, 0.000018f, 0.0f, 1f,
        .88f, .24f, 2.5f, 0.000014f, 1.2f, 1f,
        .18f, .44f, 1.5f, 0.000024f, 2.3f, 0f,
        .91f, .54f, 1.8f, 0.000020f, 3.1f, 1f,
        .07f, .70f, 2.3f, 0.000015f, 4.0f, 0f,
        .74f, .10f, 1.6f, 0.000022f, 5.1f, 1f,
        .82f, .80f, 2.0f, 0.000017f, 0.8f, 0f,
        .31f, .88f, 1.5f, 0.000021f, 3.6f, 1f,
        .28f, .08f, 1.9f, 0.000016f, 2.8f, 0f,
        .62f, .22f, 1.3f, 0.000026f, 1.9f, 1f,
        .45f, .75f, 1.4f, 0.000019f, 4.7f, 0f,
        .14f, .84f, 2.1f, 0.000015f, 5.6f, 1f,
        .94f, .38f, 1.4f, 0.000023f, 2.5f, 0f,
        .54f, .92f, 1.8f, 0.000018f, 0.4f, 1f
    )

    /** Angles (radians) and radii for the 6 micro-sparkles bursting around the PDF badge. */
    private val burstAngles = floatArrayOf(-2.55f, -1.75f, -0.95f, -0.20f, 0.65f, 2.25f)
    private val burstRadii = floatArrayOf(27f, 31f, 28f, 30f, 25f, 24f)

    private fun vertical(from: Float, to: Float, start: Int, end: Int) =
        LinearGradient(0f, from, 0f, to, start, end, Shader.TileMode.CLAMP)

    // ---- lifecycle ----------------------------------------------------------------------------

    /** Where the printer hero stage sits, in this view's coordinates. */
    fun setPrinterBounds(left: Float, top: Float, right: Float, bottom: Float) {
        if (printer.left == left && printer.top == top && printer.right == right && printer.bottom == bottom) return
        printer.set(left, top, right, bottom)
        glow.shader = RadialGradient(
            printer.centerX(), printer.centerY(), max(printer.width(), 1f) * 1.05f,
            intArrayOf(0x664FB3FF, 0x2622D3EE, 0x004FB3FF),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val fw = max(w, 1).toFloat()
        val fh = max(h, 1).toFloat()
        background.shader = LinearGradient(
            0f, 0f, fw, fh,
            intArrayOf(
                ContextCompat.getColor(context, R.color.splash_top),
                ContextCompat.getColor(context, R.color.splash_upper),
                ContextCompat.getColor(context, R.color.splash_lower),
                ContextCompat.getColor(context, R.color.splash_bottom)
            ),
            floatArrayOf(0f, 0.34f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )

        orbRadius1 = fw * 0.58f
        orbRadius2 = fw * 0.50f
        orbRadius3 = fw * 0.52f
        orbPaint1.shader = RadialGradient(0f, 0f, orbRadius1, 0x3860A5FA, 0x0060A5FA, Shader.TileMode.CLAMP)
        orbPaint2.shader = RadialGradient(0f, 0f, orbRadius2, 0x38A78BFA, 0x00A78BFA, Shader.TileMode.CLAMP)
        orbPaint3.shader = RadialGradient(0f, 0f, orbRadius3, 0x2E6366F1, 0x006366F1, Shader.TileMode.CLAMP)
    }

    // Runs only while the splash is visible, so it costs zero CPU/GPU behind other screens.
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        when {
            !animated -> showStill()
            visibility != VISIBLE -> clock.pause()
            clock.isStarted -> clock.resume()
            else -> clock.start()
        }
    }

    override fun onDetachedFromWindow() {
        clock.cancel()
        super.onDetachedFromWindow()
    }

    private fun nextFrame(playTime: Long) {
        val step = if (lastPlayTime < 0) 0L else playTime - lastPlayTime
        lastPlayTime = playTime
        if (!ready) {
            smoothFrames = if (step in 1..SMOOTH_FRAME_MS) smoothFrames + 1 else 0
            ready = smoothFrames >= 3 || playTime > MAX_HOLD_MS
        } else {
            // After a slow frame the animation continues smoothly instead of skipping ahead.
            elapsed += min(step, MAX_STEP_MS)
        }
        time = elapsed % SplashTimeline.LOOP
        onFrame?.invoke(elapsed, time)
        invalidate()
    }

    private fun showStill() {
        ready = true
        elapsed = SplashTimeline.LOOP
        time = SplashTimeline.STILL_FRAME
        onFrame?.invoke(elapsed, time)
        invalidate()
    }

    // ---- drawing ------------------------------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        drawBackground(canvas)
        if (printer.isEmpty) return
        drawDotMatrix(canvas)
        drawParticles(canvas)

        val alpha = SplashTimeline.printerAlpha(elapsed)
        if (alpha <= 0f) return
        val scale = min(printer.width(), printer.height()) / SIZE * SplashTimeline.printerScale(elapsed)
        val riseY = 14f * density * SplashTimeline.printerRise(elapsed)
        val layer = if (alpha < 1f) {
            canvas.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), (alpha * 255).toInt())
        } else canvas.save()

        canvas.translate(printer.centerX(), printer.centerY() + riseY)
        canvas.scale(scale, scale)
        canvas.translate(-SIZE / 2f, -SIZE / 2f)

        drawHaloAndSignal(canvas)
        drawWifiWaves(canvas)
        drawPrinterBack(canvas)
        drawBlankSheet(canvas)
        drawPrinterFront(canvas)
        drawPage(canvas)

        canvas.restoreToCount(layer)
    }

    private fun drawBackground(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawRect(0f, 0f, w, h, background)

        // Drifting ambient aurora orbs (continuous with elapsed so loop boundaries are invisible)
        val t = elapsed * 0.00045f
        drawOrb(canvas, w * 0.88f + w * 0.07f * sin(t), h * 0.12f + h * 0.04f * cos(t * 0.8f), orbRadius1, orbPaint1, 200 + (40 * sin(t * 1.3f)).toInt())
        drawOrb(canvas, w * 0.10f + w * 0.06f * cos(t * 0.9f), h * 0.50f + h * 0.05f * sin(t * 1.1f), orbRadius2, orbPaint2, 185 + (45 * cos(t)).toInt())
        drawOrb(canvas, w * 0.86f + w * 0.05f * sin(t * 1.2f + 1.5f), h * 0.90f + h * 0.04f * cos(t * 0.7f), orbRadius3, orbPaint3, 190 + (35 * sin(t * 0.9f + 2f)).toInt())

        if (printer.isEmpty) return
        // Slow breathing cyan-azure aura behind the printer stage
        glow.alpha = (175 + 65 * sin(elapsed * 0.0012f)).toInt()
        canvas.drawCircle(printer.centerX(), printer.centerY(), printer.width() * 1.05f, glow)
    }

    private fun drawOrb(canvas: Canvas, cx: Float, cy: Float, radius: Float, paint: Paint, alpha: Int) {
        paint.alpha = alpha.coerceIn(0, 255)
        canvas.save()
        canvas.translate(cx, cy)
        canvas.drawCircle(0f, 0f, radius, paint)
        canvas.restore()
    }

    /** Subtle blueprint dot-matrix radiating behind the hero stage for crisp technical depth. */
    private fun drawDotMatrix(canvas: Canvas) {
        val appear = part(elapsed, 120f, 800f)
        if (appear <= 0f) return
        val cx = printer.centerX()
        val cy = printer.centerY()
        val maxR = printer.width() * 0.88f
        val step = 18f * density
        val cols = (maxR / step).toInt().coerceAtMost(8)
        val dotR = 1.15f * density
        val breath = 0.75f + 0.25f * sin(elapsed * 0.0014f)

        fill.color = CYAN_LIGHT
        for (gx in -cols..cols) {
            val dx = gx * step
            for (gy in -cols..cols) {
                val dy = gy * step
                val d = hypot(dx, dy)
                if (d > maxR) continue
                val falloff = 1f - d / maxR
                val a = (appear * breath * falloff * falloff * 52f).toInt()
                if (a <= 2) continue
                fill.alpha = a
                canvas.drawCircle(cx + dx, cy + dy, dotR, fill)
            }
        }
    }

    /** Depth-layered bokeh and cyan motes rising smoothly with gentle sinusoidal sway. */
    private fun drawParticles(canvas: Canvas) {
        val appear = part(elapsed, 160f, 1100f)
        if (appear <= 0f) return
        var i = 0
        while (i < particles.size) {
            val baseX = particles[i]
            val baseY = particles[i + 1]
            val radius = particles[i + 2] * density
            val speed = particles[i + 3]
            val phase = particles[i + 4]
            val isCyan = particles[i + 5] > 0.5f

            val swing = elapsed * 0.00075f + phase
            // Continuously rise and wrap smoothly across the screen height
            val rawY = (baseY - elapsed * speed) % 1f
            val yFrac = if (rawY < 0f) rawY + 1f else rawY
            val edgeFade = min(1f, min(yFrac, 1f - yFrac) * 8f)
            val twinkle = 0.45f + 0.55f * sin(swing * 1.9f + phase)
            val px = width * baseX + 10f * density * sin(swing)
            val py = height * yFrac

            if (isCyan) {
                fill.color = CYAN
                fill.alpha = (appear * edgeFade * twinkle * 42f).toInt()
                canvas.drawCircle(px, py, radius * 2.5f, fill)
                fill.color = CYAN_LIGHT
                fill.alpha = (appear * edgeFade * (45f + 75f * twinkle)).toInt()
                canvas.drawCircle(px, py, radius, fill)
            } else {
                fill.color = Color.WHITE
                fill.alpha = (appear * edgeFade * (28f + 56f * twinkle)).toInt()
                canvas.drawCircle(px, py, radius, fill)
            }
            i += 6
        }
    }

    /**
     * Frosted glass medallion, counter-rotating dashed orbital tech rings with glowing satellites,
     * and triple wireless signal ripple waves pulsing outward when printing begins.
     */
    private fun drawHaloAndSignal(canvas: Canvas) {
        // Soft frosted circular backdrop medallion
        shaded.shader = stageDiscShade
        shaded.alpha = 255
        canvas.drawCircle(CX, STAGE_CY, 96f, shaded)

        // Crisp subtle rim around medallion
        stroke.color = CYAN_LIGHT
        stroke.alpha = 46
        stroke.strokeWidth = 1.2f
        canvas.drawCircle(CX, STAGE_CY, 96f, stroke)

        // Top-left specular highlight arc on the medallion
        arcRect.set(CX - 96f, STAGE_CY - 96f, CX + 96f, STAGE_CY + 96f)
        stroke.color = Color.WHITE
        stroke.alpha = 72
        stroke.strokeWidth = 1.6f
        canvas.drawArc(arcRect, 205f, 70f, false, stroke)

        // Outer rotating dashed tech ring
        val rotOuter = (elapsed * 0.009f) % 360f
        canvas.save()
        canvas.rotate(rotOuter, CX, STAGE_CY)
        dashedRing.color = CYAN_LIGHT
        dashedRing.alpha = 78
        canvas.drawCircle(CX, STAGE_CY, 108f, dashedRing)

        // 3 tiny glowing satellite nodes riding the outer ring
        for (s in 0..2) {
            val angle = s * (2f * PI.toFloat() / 3f)
            val sx = CX + 108f * cos(angle)
            val sy = STAGE_CY + 108f * sin(angle)
            fill.color = CYAN
            fill.alpha = 75
            canvas.drawCircle(sx, sy, 5.2f, fill)
            fill.color = Color.WHITE
            fill.alpha = 230
            canvas.drawCircle(sx, sy, 2.2f, fill)
        }
        canvas.restore()

        // Inner counter-rotating subtle accent arcs
        val rotInner = -(elapsed * 0.006f) % 360f
        canvas.save()
        canvas.rotate(rotInner, CX, STAGE_CY)
        arcRect.set(CX - 101f, STAGE_CY - 101f, CX + 101f, STAGE_CY + 101f)
        stroke.color = CYAN
        stroke.alpha = 52
        stroke.strokeWidth = 1.2f
        canvas.drawArc(arcRect, 18f, 44f, false, stroke)
        canvas.drawArc(arcRect, 198f, 44f, false, stroke)
        canvas.restore()

        // Triple expanding wireless ripple pulses when a print job arrives
        for (i in 0..2) {
            val p = part(time, PULSE_START + i * 240f, PULSE_START + 1120f + i * 240f)
            if (p <= 0f || p >= 1f) continue
            val ease = SplashTimeline.easeOut(p)
            stroke.color = if (i == 0) CYAN_LIGHT else Color.WHITE
            stroke.alpha = ((1f - p) * (1f - p) * 125f).toInt()
            stroke.strokeWidth = 1.8f - 0.6f * p
            canvas.drawCircle(CX, STAGE_CY, 90f + 54f * ease, stroke)
        }
    }

    /** Cascading wireless Wi-Fi arcs pulsing above the top tray as data streams into the printer. */
    private fun drawWifiWaves(canvas: Canvas) {
        val originY = 20f
        val dotStrength = SplashTimeline.wifiWave(time, 0)
        if (dotStrength > 0.01f) {
            fill.color = CYAN
            fill.alpha = (dotStrength * 90f).toInt()
            canvas.drawCircle(CX, originY, 4.6f, fill)
            fill.color = Color.WHITE
            fill.alpha = (dotStrength * 245f).toInt()
            canvas.drawCircle(CX, originY, 2.0f, fill)
        }

        for (i in 0..2) {
            val strength = SplashTimeline.wifiWave(time, i)
            if (strength <= 0.01f) continue
            val r = 7.5f + i * 6.5f
            arcRect.set(CX - r, originY - r, CX + r, originY + r)
            // Soft cyan bloom
            stroke.color = CYAN
            stroke.alpha = (strength * 75f).toInt()
            stroke.strokeWidth = 4.6f
            canvas.drawArc(arcRect, -132f, 84f, false, stroke)
            // Crisp bright arc
            stroke.color = CYAN_LIGHT
            stroke.alpha = (strength * 235f).toInt()
            stroke.strokeWidth = 2.0f
            canvas.drawArc(arcRect, -132f, 84f, false, stroke)
        }
    }

    private fun printing() = time > SplashTimeline.PRINT_START && time < SplashTimeline.PRINT_END

    /** Subtle tactile mechanical vibration that fades in and out during printing. */
    private fun shake(): Float {
        if (!printing()) return 0f
        return 0.52f * sin(time * 0.088f) *
            sin(part(time, SplashTimeline.PRINT_START, SplashTimeline.PRINT_END) * PI.toFloat())
    }

    private fun drawPrinterBack(canvas: Canvas) {
        canvas.save()
        canvas.translate(0f, shake())
        shaded.shader = trayShade
        shaded.alpha = 255
        canvas.drawPath(traySupport, shaded)
        stroke.color = 0x55FFFFFF
        stroke.strokeWidth = 1f
        canvas.drawPath(traySupport, stroke)
        canvas.restore()
    }

    /** Input sheet in the top tray: pulled in while printing, glides back in cleanly at reload. */
    private fun drawBlankSheet(canvas: Canvas) {
        val reloading = time >= SplashTimeline.RELOAD_START
        if (!reloading && time >= SplashTimeline.PRINT_END) return
        val settle = SplashTimeline.easeOut(part(time, SplashTimeline.RELOAD_START, SplashTimeline.LOOP))
        val top = if (reloading) SHEET_TOP - 18f * (1f - settle) else {
            SHEET_TOP + (BODY_TOP + 8f - SHEET_TOP) * SplashTimeline.paperFeed(time)
        }
        val alpha = if (reloading) (settle * 255).toInt() else 255
        canvas.save()
        canvas.clipRect(0f, -10f, SIZE, BODY_TOP + 8f)
        fill.color = Color.WHITE
        fill.alpha = alpha
        rect.set(82f, top, 158f, top + 78f)
        canvas.drawRoundRect(rect, 4f, 4f, fill)
        fill.color = 0xFFE2ECF8.toInt() // subtle top paper edge
        fill.alpha = alpha
        rect.set(82f, top, 158f, top + 3.2f)
        canvas.drawRoundRect(rect, 2f, 2f, fill)
        canvas.restore()
    }

    private fun drawPrinterFront(canvas: Canvas) {
        canvas.save()
        canvas.translate(0f, shake())

        // Ambient elevation shadow under printer
        fill.color = 0x42050E36
        rect.set(BODY_LEFT + 5f, BODY_TOP + 8f, BODY_RIGHT - 5f, BODY_BOTTOM + 10f)
        canvas.drawRoundRect(rect, 18f, 18f, fill)

        // Rubber feet
        fill.color = 0xFF8AB0E3.toInt()
        rect.set(60f, 142f, 78f, BODY_BOTTOM + 4f); canvas.drawRoundRect(rect, 3f, 3f, fill)
        rect.set(162f, 142f, 180f, BODY_BOTTOM + 4f); canvas.drawRoundRect(rect, 3f, 3f, fill)

        // Rear tray lip holding the input sheet
        fill.color = 0xFFB8D2F5.toInt()
        rect.set(66f, 70f, 174f, 92f)
        canvas.drawRoundRect(rect, 7f, 7f, fill)

        // Sculpted main body + lower beveled panel
        shaded.shader = bodyShade
        shaded.alpha = 255
        canvas.drawRoundRect(body, 18f, 18f, shaded)
        canvas.save()
        canvas.clipRect(BODY_LEFT, PANEL_TOP, BODY_RIGHT, BODY_BOTTOM)
        shaded.shader = panelShade
        canvas.drawRoundRect(body, 18f, 18f, shaded)
        canvas.restore()

        // Seam line & crisp top specular highlight
        fill.color = 0xFFBCD1EE.toInt()
        canvas.drawRect(BODY_LEFT, PANEL_TOP - 0.8f, BODY_RIGHT, PANEL_TOP, fill)
        fill.color = 0xCCFFFFFF.toInt()
        canvas.drawRect(BODY_LEFT, PANEL_TOP, BODY_RIGHT, PANEL_TOP + 1.1f, fill)
        rect.set(62f, BODY_TOP + 3f, 178f, BODY_TOP + 5.2f)
        canvas.drawRoundRect(rect, 1.1f, 1.1f, fill)

        drawControls(canvas)

        // Output slot bevel + dark interior
        fill.color = 0xFFACC6EC.toInt()
        rect.set(65f, SLOT_Y - 7f, 175f, SLOT_Y + 5f)
        canvas.drawRoundRect(rect, 6f, 6f, fill)
        fill.color = 0xFF07164D.toInt()
        rect.set(68f, SLOT_Y - 4.5f, 172f, SLOT_Y + 2.5f)
        canvas.drawRoundRect(rect, 3.5f, 3.5f, fill)

        // Sweeping cyan carriage / printhead glow inside the output slot while printing
        if (printing()) {
            val env = sin(part(time, SplashTimeline.PRINT_START, SplashTimeline.PRINT_END) * PI.toFloat())
            val headX = CX + 40f * sin(time * 0.0155f)
            fill.color = CYAN
            fill.alpha = (env * 145f).toInt()
            rect.set(headX - 13f, SLOT_Y - 3.5f, headX + 13f, SLOT_Y + 1.5f)
            canvas.drawRoundRect(rect, 2.5f, 2.5f, fill)
            fill.color = Color.WHITE
            fill.alpha = (env * 235f).toInt()
            rect.set(headX - 4.5f, SLOT_Y - 2.6f, headX + 4.5f, SLOT_Y + 0.6f)
            canvas.drawRoundRect(rect, 1.5f, 1.5f, fill)
        }

        canvas.restore()
    }

    private fun drawControls(canvas: Canvas) {
        // Recessed OLED status screen
        fill.color = 0xFF0D286B.toInt()
        rect.set(58f, 88f, 108f, 105f)
        canvas.drawRoundRect(rect, 4.5f, 4.5f, fill)

        // Screen progress track + live cyan fill
        fill.color = 0x3DFFFFFF
        rect.set(63f, 94.5f, 95f, 98.5f)
        canvas.drawRoundRect(rect, 2f, 2f, fill)
        val filled = SplashTimeline.paperFeed(time)
        val clear = part(time, SplashTimeline.RESET_START, SplashTimeline.RELOAD_START)
        if (filled > 0f && clear < 1f) {
            fill.color = CYAN
            fill.alpha = ((1f - clear) * 255).toInt()
            rect.right = 63f + max(4f, 32f * filled)
            canvas.drawRoundRect(rect, 2f, 2f, fill)
        }

        // Mini live equalizer bars inside the right edge of the OLED screen
        val activePrint = if (printing()) 1f else 0.25f
        for (b in 0..2) {
            val h = 2.2f + activePrint * (3.6f + 3.4f * sin(time * 0.018f + b * 1.4f))
            val bx = 98.5f + b * 2.6f
            fill.color = CYAN_LIGHT
            fill.alpha = (130 + 120 * activePrint).toInt()
            rect.set(bx, 100.5f - h, bx + 1.5f, 100.5f)
            canvas.drawRoundRect(rect, 0.75f, 0.75f, fill)
        }

        // Tactile hardware buttons
        fill.color = 0xFFC8DBF4.toInt()
        canvas.drawCircle(143f, 96.5f, 3.6f, fill)
        canvas.drawCircle(156f, 96.5f, 3.6f, fill)

        // Status LED: bright blinking cyan while printing, steady glowing emerald otherwise
        val cyan = part(time, SplashTimeline.PRINT_START, SplashTimeline.PRINT_START + 120f) -
            part(time, SplashTimeline.PRINT_END, SplashTimeline.PRINT_END + 100f)
        val blink = 0.5f + 0.5f * sin(time * 0.019f)
        val strength = 1f - cyan * 0.55f * blink
        val color = ColorUtils.blendARGB(0xFF22C55E.toInt(), 0xFF00D4FF.toInt(), cyan)
        fill.color = color
        fill.alpha = (strength * 55).toInt()
        canvas.drawCircle(176f, 96.5f, 10.5f, fill)
        fill.alpha = (strength * 105).toInt()
        canvas.drawCircle(176f, 96.5f, 7.2f, fill)
        fill.alpha = (strength * 255).toInt()
        canvas.drawCircle(176f, 96.5f, 4.4f, fill)
        fill.color = Color.WHITE
        fill.alpha = (strength * 165).toInt()
        canvas.drawCircle(174.9f, 95.3f, 1.4f, fill)
    }

    // ---- printed page, laser scan, OCR sparkles & PDF conversion --------------------------------

    private fun drawPage(canvas: Canvas) {
        if (time <= SplashTimeline.PRINT_START || time >= SplashTimeline.PAGE_GONE) return
        val leave = part(time, SplashTimeline.RESET_START + 100f, SplashTimeline.PAGE_GONE)
        val layer = if (leave > 0f) {
            canvas.saveLayerAlpha(0f, 0f, SIZE, SIZE + 64f, ((1f - leave) * 255).toInt())
        } else canvas.save()

        val feed = SplashTimeline.paperFeed(time)
        canvas.save()
        canvas.clipRect(0f, SLOT_Y, SIZE, SIZE + 64f)
        canvas.translate(PAGE_X, SLOT_Y - PAGE_H + PAGE_H * feed + 32f * leave * leave)
        drawPageContent(canvas)
        drawPdfSheen(canvas)
        canvas.restore()

        canvas.translate(PAGE_X, SLOT_Y)
        if (leave < 1f) { // cast shadow under the slot lip
            shaded.shader = slotShadow
            shaded.alpha = ((1f - leave) * 255).toInt()
            canvas.drawRect(0f, 0f, PAGE_W, min(14f, PAGE_H * feed), shaded)
            shaded.alpha = 255
        }
        drawScan(canvas)
        drawVerifiedCheck(canvas)
        drawBadge(canvas)
        canvas.restoreToCount(layer)
    }

    private fun drawPageContent(canvas: Canvas) {
        // Soft page elevation shadow
        fill.color = 0x36050E36
        rect.set(2.5f, 0f, PAGE_W + 3f, PAGE_H + 4f)
        canvas.drawRoundRect(rect, 5f, 5f, fill)

        // Crisp paper sheet
        fill.color = Color.WHITE
        rect.set(0f, 0f, PAGE_W, PAGE_H)
        canvas.drawRoundRect(rect, 5f, 5f, fill)

        // Header + document text bars
        bar(canvas, 12f, 13f, 40f, 7f, 0xFF1976D2.toInt())
        bar(canvas, 12f, 27f, 64f, 3.6f, LINE)
        bar(canvas, 12f, 34.5f, 64f, 3.6f, LINE)
        bar(canvas, 12f, 42f, 46f, 3.6f, LINE)

        // Mini bar chart card
        fill.color = 0xFFEAF2FD.toInt()
        rect.set(12f, 51f, 76f, 79f)
        canvas.drawRoundRect(rect, 3.5f, 3.5f, fill)
        bar(canvas, 23f, 65f, 9f, 10f, 0xFF90BDF2.toInt())
        bar(canvas, 39f, 60f, 9f, 15f, 0xFF4A97E8.toInt())
        bar(canvas, 55f, 55f, 9f, 20f, 0xFF1976D2.toInt())
        bar(canvas, 12f, 85f, 38f, 3.6f, LINE)
    }

    /** Diagonal glossy light sheen sweeping across the document as it converts to PDF. */
    private fun drawPdfSheen(canvas: Canvas) {
        val sheen = SplashTimeline.pdfSheen(time)
        if (sheen <= 0f || sheen >= 1f) return
        val sweep = -50f + (PAGE_W + PAGE_H + 100f) * SplashTimeline.easeInOut(sheen)
        canvas.save()
        canvas.clipPath(pageClip)
        canvas.translate(sweep, PAGE_H * 0.5f)
        canvas.rotate(-28f)
        shaded.shader = sheenShade
        shaded.alpha = (sin(sheen * PI.toFloat()) * 215f).toInt()
        canvas.drawRect(-30f, -PAGE_H, 30f, PAGE_H, shaded)
        shaded.alpha = 255
        canvas.restore()
    }

    private fun bar(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, color: Int) {
        fill.color = color
        rect.set(x, y, x + w, y + h)
        canvas.drawRoundRect(rect, 1.7f, 1.7f, fill)
    }

    /**
     * Precision cyan corner brackets lock onto the page, a glowing holographic laser beam sweeps
     * down it, and OCR highlight flashes + star sparkles twinkle over detected content.
     */
    private fun drawScan(canvas: Canvas) {
        val appear = SplashTimeline.easeOutBack(part(time, SplashTimeline.SCAN_START, SplashTimeline.SCAN_START + 280f))
        val visible = appear.coerceIn(0f, 1f) * (1f - part(time, SplashTimeline.PDF_START, SplashTimeline.PDF_START + 220f))
        if (visible <= 0f) return
        drawBrackets(canvas, 5.5f + 13f * (1f - appear), visible)

        val sweep = part(time, SplashTimeline.BEAM_START, SplashTimeline.PDF_START)
        if (sweep <= 0f || sweep >= 1f) return
        val y = PAGE_H * SplashTimeline.easeInOut(sweep)
        val strength = min(1f, min(sweep, 1f - sweep) * 9f)

        // OCR highlight flashes on the document lines as the beam crosses them
        drawOcrHighlight(canvas, y, 28.8f, 12f, 64f, 4.6f)
        drawOcrHighlight(canvas, y, 36.3f, 12f, 64f, 4.6f)
        drawOcrHighlight(canvas, y, 43.8f, 12f, 46f, 4.6f)
        drawOcrHighlight(canvas, y, 65f, 12f, 64f, 28f)

        canvas.save()
        canvas.clipRect(0f, 0f, PAGE_W, PAGE_H)
        canvas.translate(0f, y)
        shaded.alpha = (strength * 255).toInt()
        shaded.shader = beamTrail
        canvas.drawRect(0f, -40f, PAGE_W, 0f, shaded)
        shaded.shader = beamBloom
        canvas.drawRect(0f, 0f, PAGE_W, 14f, shaded)
        shaded.alpha = 255
        canvas.restore()

        // Outer cyan aura + bright laser core + edge flare dots
        stroke.color = CYAN
        stroke.alpha = (strength * 85).toInt()
        stroke.strokeWidth = 8f
        canvas.drawLine(-4f, y, PAGE_W + 4f, y, stroke)
        stroke.color = CYAN_LIGHT
        stroke.alpha = (strength * 255).toInt()
        stroke.strokeWidth = 2.6f
        canvas.drawLine(-5f, y, PAGE_W + 5f, y, stroke)
        stroke.color = Color.WHITE
        stroke.alpha = (strength * 230).toInt()
        stroke.strokeWidth = 1.2f
        canvas.drawLine(-2f, y, PAGE_W + 2f, y, stroke)

        // Tiny crisp 4-point scan sparkles dancing along the active beam
        val s1 = 0.5f + 0.5f * sin(time * 0.032f)
        val s2 = 0.5f + 0.5f * cos(time * 0.027f)
        drawStarSparkle(canvas, 18f + 50f * sweep, y, 3.6f * s1, strength * s1)
        drawStarSparkle(canvas, PAGE_W - 14f - 44f * sweep, y - 4f, 2.8f * s2, strength * s2)
    }

    private fun drawOcrHighlight(canvas: Canvas, beamY: Float, targetY: Float, x: Float, w: Float, h: Float) {
        val dist = beamY - targetY
        if (dist < -4f || dist > 20f) return
        val intensity = if (dist < 0f) 1f + dist / 4f else 1f - dist / 20f
        fill.color = CYAN
        fill.alpha = (intensity * 56f).toInt().coerceIn(0, 255)
        rect.set(x - 1f, targetY - h / 2f, x + w + 1f, targetY + h / 2f)
        canvas.drawRoundRect(rect, 2.5f, 2.5f, fill)
    }

    private fun drawStarSparkle(canvas: Canvas, x: Float, y: Float, size: Float, alpha: Float) {
        if (size <= 0.3f || alpha <= 0.05f) return
        stroke.color = Color.WHITE
        stroke.alpha = (alpha * 240f).toInt().coerceIn(0, 255)
        stroke.strokeWidth = 1.2f
        canvas.drawLine(x - size, y, x + size, y, stroke)
        canvas.drawLine(x, y - size, x, y + size, stroke)
    }

    private fun drawBrackets(canvas: Canvas, gap: Float, visible: Float) {
        val l = -gap; val t = 2f - gap * 0.4f; val r = PAGE_W + gap; val b = PAGE_H + gap
        val c = 13.5f
        brackets.rewind()
        brackets.moveTo(l, t + c); brackets.lineTo(l, t); brackets.lineTo(l + c, t)
        brackets.moveTo(r - c, t); brackets.lineTo(r, t); brackets.lineTo(r, t + c)
        brackets.moveTo(r, b - c); brackets.lineTo(r, b); brackets.lineTo(r - c, b)
        brackets.moveTo(l + c, b); brackets.lineTo(l, b); brackets.lineTo(l, b - c)
        // Outer glow stroke
        stroke.color = CYAN
        stroke.alpha = (visible * 75).toInt()
        stroke.strokeWidth = 6.5f
        canvas.drawPath(brackets, stroke)
        // Crisp inner bracket stroke
        stroke.color = CYAN_LIGHT
        stroke.alpha = (visible * 255).toInt()
        stroke.strokeWidth = 2.8f
        canvas.drawPath(brackets, stroke)
    }

    /** Crisp emerald verified check pill popping smoothly at the top-right corner of the page. */
    private fun drawVerifiedCheck(canvas: Canvas) {
        val grow = SplashTimeline.spring(part(time, SplashTimeline.PDF_START + 90f, SplashTimeline.BADGE_SETTLED + 140f))
        val shrink = SplashTimeline.easeInOut(part(time, SplashTimeline.RESET_START, SplashTimeline.RESET_START + 200f))
        val scale = grow * (1f - shrink)
        if (scale <= 0.01f) return

        canvas.save()
        canvas.translate(PAGE_W - 2f, 10f)
        canvas.scale(scale, scale)
        fill.color = 0x38050E36
        canvas.drawCircle(0f, 2f, 10.5f, fill)
        fill.color = 0xFF10B981.toInt()
        canvas.drawCircle(0f, 0f, 10f, fill)
        stroke.color = Color.WHITE
        stroke.alpha = 255
        stroke.strokeWidth = 2.1f
        canvas.drawPath(checkPath, stroke)
        canvas.restore()
    }

    /** Red 3D PDF badge with spring overshoot, confirmation ripple ring, and micro-sparkle burst. */
    private fun drawBadge(canvas: Canvas) {
        val grow = SplashTimeline.spring(part(time, SplashTimeline.PDF_START, SplashTimeline.BADGE_SETTLED + 100f))
        val shrink = SplashTimeline.easeInOut(part(time, SplashTimeline.RESET_START, SplashTimeline.RESET_START + 220f))
        val scale = grow * (1f - shrink)
        if (scale <= 0.01f) return

        val bx = PAGE_W - 5f
        val by = PAGE_H - 11f

        // Celebratory confirmation ring + radiating micro-sparkles
        val burst = SplashTimeline.pdfBurst(time)
        if (burst > 0f && burst < 1f) {
            val ease = SplashTimeline.easeOut(burst)
            val fade = 1f - burst
            stroke.color = CYAN_LIGHT
            stroke.alpha = (fade * fade * 190f).toInt()
            stroke.strokeWidth = 2f * fade + 0.5f
            canvas.drawCircle(bx, by, 14f + 24f * ease, stroke)

            for (i in burstAngles.indices) {
                val dist = 12f + burstRadii[i] * ease
                val sx = bx + dist * cos(burstAngles[i])
                val sy = by + dist * sin(burstAngles[i])
                fill.color = if (i % 2 == 0) CYAN_LIGHT else 0xFFFFD54F.toInt()
                fill.alpha = (fade * 245f).toInt()
                canvas.drawCircle(sx, sy, (2.4f - 1.2f * burst).coerceAtLeast(0.8f), fill)
            }
        }

        canvas.save()
        canvas.translate(bx, by)
        canvas.scale(scale, scale)
        // Drop shadow
        fill.color = 0x4A050E36
        rect.set(-22f, -10f, 22f, 15.5f)
        canvas.drawRoundRect(rect, 8f, 8f, fill)
        // Rich crimson pill body
        fill.color = 0xFFE53935.toInt()
        rect.set(-22f, -13f, 22f, 12.5f)
        canvas.drawRoundRect(rect, 8f, 8f, fill)
        // Subtle top gloss highlight
        fill.color = 0x3DFFFFFF
        rect.set(-18f, -11.5f, 18f, -4.5f)
        canvas.drawRoundRect(rect, 4f, 4f, fill)
        canvas.drawText("PDF", 0f, 4.6f, badgeText)
        canvas.restore()
    }

    private companion object {
        const val SMOOTH_FRAME_MS = 40L
        const val MAX_STEP_MS = 50L
        const val MAX_HOLD_MS = 1500L
        const val SIZE = 240f
        const val CX = 120f
        const val STAGE_CY = 120f
        const val BODY_LEFT = 44f
        const val BODY_RIGHT = 196f
        const val BODY_TOP = 78f
        const val BODY_BOTTOM = 146f
        const val PANEL_TOP = 112f
        const val SLOT_Y = 127f
        const val SHEET_TOP = 24f
        const val PAGE_W = 88f
        const val PAGE_H = 97f
        const val PAGE_X = CX - PAGE_W / 2f
        const val PULSE_START = 140f
        const val CYAN = 0xFF22D3EE.toInt()
        const val CYAN_LIGHT = 0xFF7DE8FF.toInt()
        const val LINE = 0xFFC6D1E0.toInt()
    }
}
