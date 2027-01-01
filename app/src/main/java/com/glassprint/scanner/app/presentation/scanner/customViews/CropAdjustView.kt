package com.glassprint.scanner.app.presentation.scanner.customViews

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import org.opencv.core.Point
import kotlin.math.sqrt

/**
 * Touch-driven quad editor overlaid on a captured document image.
 *
 * Ported and adapted from FairScan (GPL-3.0):
 *   • Convexity guard on every drag step — from QuadEditingHandler.updateQuadCorner()
 *   • Lift-wiggle rollback on ACTION_UP — from CropScreenState.rollbackLastDragStepIfLikelyLiftWiggle()
 *   • Magnifying glass loupe with above/left/right placement — from MagnifyingGlass.kt + computeLoupeCenter()
 *
 * Usage:
 *   1. Call [setBitmap] with the captured image and [TL, TR, BR, BL] corners in bitmap pixels.
 *   2. User drags corner handles to adjust the crop boundary.
 *   3. Call [getCorners] to read the final positions before passing to [com.glassprint.scanner.app.presentation.scanner.tensor.PerspectiveTransformer].
 */
class CropAdjustView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    // ── constants ──────────────────────────────────────────────────────────────

    companion object {
        private const val CORNER_VISUAL_RADIUS_DP  = 14f
        private const val CORNER_TOUCH_RADIUS_DP   = 44f   // generous hit target
        private const val LOUPE_RADIUS_DP          = 60f
        private const val LOUPE_VERT_OFFSET_DP     = 40f   // gap between finger and loupe edge
        private const val LOUPE_SCREEN_MARGIN_DP   = 8f
        private const val LOUPE_ZOOM              = 3f    // magnification factor
        private const val LOUPE_BORDER_DP          = 3f

        // Lift-wiggle: undo the last drag step if it was tiny and just happened
        private const val LIFT_WIGGLE_MAX_DP       = 8f
        private const val LIFT_WIGGLE_WINDOW_MS    = 70L
    }

    // ── image state ────────────────────────────────────────────────────────────

    private var bitmap: Bitmap? = null
    private var bitmapW = 1
    private var bitmapH = 1

    /** Corners in [TL, TR, BR, BL] order, in original bitmap pixel coordinates. */
    private val corners = Array(4) { Point(0.0, 0.0) }

    // ── coordinate mapping ─────────────────────────────────────────────────────

    private var bitmapScale   = 1.0
    private var bitmapOffsetX = 0.0
    private var bitmapOffsetY = 0.0
    private val bitmapDstRect = RectF()

    // ── touch / drag state ─────────────────────────────────────────────────────

    private var dragIdx  = -1
    private var dragViewX = 0f
    private var dragViewY = 0f

    // Lift-wiggle rollback (FairScan: CropScreenState)
    private val cornersBeforeLastStep = Array(4) { Point(0.0, 0.0) }
    private var lastStepDistPx = Float.MAX_VALUE
    private var lastStepMs     = 0L

    // ── cached density-pixel sizes ─────────────────────────────────────────────

    private val dp get() = resources.displayMetrics.density
    private val cornerVisualPx  get() = CORNER_VISUAL_RADIUS_DP * dp
    private val cornerTouchPx   get() = CORNER_TOUCH_RADIUS_DP  * dp
    private val loupePx         get() = LOUPE_RADIUS_DP         * dp
    private val loupeVOffsetPx  get() = LOUPE_VERT_OFFSET_DP    * dp
    private val loupeMarginPx   get() = LOUPE_SCREEN_MARGIN_DP  * dp
    private val liftWiggleMaxPx get() = LIFT_WIGGLE_MAX_DP      * dp

    // ── paints ─────────────────────────────────────────────────────────────────

    private val maskPaint = Paint().apply {
        color = Color.argb(150, 0, 0, 0)
    }
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; strokeWidth = 2.5f; style = Paint.Style.STROKE
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(70, 255, 255, 255); strokeWidth = 1f; style = Paint.Style.STROKE
    }
    private val cornerFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.FILL
    }
    private val cornerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4FC3F7"); strokeWidth = 3f; style = Paint.Style.STROKE
    }
    private val loupeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4FC3F7")
        strokeWidth = LOUPE_BORDER_DP * resources.displayMetrics.density
        style = Paint.Style.STROKE
    }
    private val loupeLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(200, 79, 195, 247); strokeWidth = 3f; style = Paint.Style.STROKE
    }

    // ── public API ─────────────────────────────────────────────────────────────

    /**
     * Attaches [bmp] and positions the 4 handles at [initialCorners] ([TL, TR, BR, BL]
     * in bitmap pixel coordinates). Pass null to default to the full image rectangle.
     */
    fun setBitmap(bmp: Bitmap, initialCorners: Array<Point>?) {
        bitmap  = bmp
        bitmapW = bmp.width
        bitmapH = bmp.height
        if (initialCorners != null && initialCorners.size == 4) {
            for (i in 0..3) { corners[i].x = initialCorners[i].x; corners[i].y = initialCorners[i].y }
        } else {
            corners[0].x = 0.0;              corners[0].y = 0.0
            corners[1].x = bitmapW.toDouble(); corners[1].y = 0.0
            corners[2].x = bitmapW.toDouble(); corners[2].y = bitmapH.toDouble()
            corners[3].x = 0.0;              corners[3].y = bitmapH.toDouble()
        }
        updateScaleOffset()
        invalidate()
    }

    /** Returns a copy of the 4 corners in [TL, TR, BR, BL] order, in bitmap pixel coordinates. */
    fun getCorners(): Array<Point> = Array(4) { i -> Point(corners[i].x, corners[i].y) }

    // ── layout ─────────────────────────────────────────────────────────────────

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateScaleOffset()
    }

    private fun updateScaleOffset() {
        val vw  = width.toDouble().coerceAtLeast(1.0)
        val vh  = height.toDouble().coerceAtLeast(1.0)
        val pad = 24.0 * dp
        bitmapScale   = minOf((vw - pad * 2) / bitmapW, (vh - pad * 2) / bitmapH)
        bitmapOffsetX = (vw - bitmapW * bitmapScale) / 2
        bitmapOffsetY = (vh - bitmapH * bitmapScale) / 2
        bitmapDstRect.set(
            bitmapOffsetX.toFloat(),                          bitmapOffsetY.toFloat(),
            (bitmapOffsetX + bitmapW * bitmapScale).toFloat(), (bitmapOffsetY + bitmapH * bitmapScale).toFloat()
        )
    }

    // ── coordinate helpers ─────────────────────────────────────────────────────

    private fun toView(p: Point) = PointF(
        (p.x * bitmapScale + bitmapOffsetX).toFloat(),
        (p.y * bitmapScale + bitmapOffsetY).toFloat()
    )

    private fun toBitmap(vx: Float, vy: Float) = Point(
        ((vx - bitmapOffsetX) / bitmapScale).coerceIn(0.0, bitmapW.toDouble()),
        ((vy - bitmapOffsetY) / bitmapScale).coerceIn(0.0, bitmapH.toDouble())
    )

    // ── convexity guard (FairScan: QuadEditingHandler.updateQuadCorner) ────────

    /**
     * Verifies that [pts] (in [TL, TR, BR, BL] order) form a strictly convex polygon
     * with clockwise winding — cross product positive at every corner.
     * Mirrors Geometry.kt isConvex() from FairScan.
     */
    private fun isConvex(pts: Array<Point>): Boolean {
        for (i in 0..3) {
            val a = pts[i]; val b = pts[(i + 1) % 4]; val c = pts[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (cross <= 0.0) return false
        }
        return true
    }

    // ── drawing ────────────────────────────────────────────────────────────────

    override fun onDraw(canvas: Canvas) {
        val bmp = bitmap ?: return
        canvas.drawBitmap(bmp, null, bitmapDstRect, null)

        val vp = corners.map { toView(it) }

        // Dark mask outside the quad (even-odd fill: outer rect minus inner quad)
        val maskPath = Path().apply {
            fillType = Path.FillType.EVEN_ODD
            addRect(bitmapDstRect, Path.Direction.CW)
            moveTo(vp[0].x, vp[0].y); lineTo(vp[1].x, vp[1].y)
            lineTo(vp[2].x, vp[2].y); lineTo(vp[3].x, vp[3].y); close()
        }
        canvas.drawPath(maskPath, maskPaint)

        // Rule-of-thirds grid, clipped to quad interior
        val quadPath = Path().apply {
            moveTo(vp[0].x, vp[0].y); lineTo(vp[1].x, vp[1].y)
            lineTo(vp[2].x, vp[2].y); lineTo(vp[3].x, vp[3].y); close()
        }
        canvas.save()
        canvas.clipPath(quadPath)
        drawGrid(canvas, vp)
        canvas.restore()

        // Quad outline
        canvas.drawPath(quadPath, edgePaint)

        // Corner handles — white fill + blue ring
        val r = cornerVisualPx
        vp.forEach { p -> canvas.drawCircle(p.x, p.y, r, cornerFillPaint); canvas.drawCircle(p.x, p.y, r, cornerRingPaint) }

        // Magnifying glass loupe — only while a corner is actively dragged
        if (dragIdx >= 0) {
            val loupeCenter = computeLoupeCenter(dragViewX, dragViewY)
            drawLoupe(canvas, bmp, corners[dragIdx], loupeCenter)
        }
    }

    private fun lerp(a: PointF, b: PointF, t: Float) = PointF(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

    private fun drawGrid(canvas: Canvas, vp: List<PointF>) {
        for (t in listOf(1f / 3f, 2f / 3f)) {
            val l = lerp(vp[0], vp[3], t); val r = lerp(vp[1], vp[2], t)
            canvas.drawLine(l.x, l.y, r.x, r.y, gridPaint)
        }
        for (t in listOf(1f / 3f, 2f / 3f)) {
            val top = lerp(vp[0], vp[1], t); val bot = lerp(vp[3], vp[2], t)
            canvas.drawLine(top.x, top.y, bot.x, bot.y, gridPaint)
        }
    }

    // ── magnifying glass (FairScan: MagnifyingGlass.kt) ───────────────────────

    /**
     * Decides where to place the loupe centre.
     * Priority: above → left → right.
     * Ported from FairScan's computeLoupeCenter().
     */
    private fun computeLoupeCenter(fx: Float, fy: Float): PointF {
        val r = loupePx; val vo = loupeVOffsetPx; val m = loupeMarginPx

        val aboveY = fy - vo - r
        if (aboveY - r >= m) {
            return PointF(fx.coerceIn(m + r, width - m - r), aboveY)
        }
        val leftX = fx - vo - r
        if (leftX - r >= m) {
            return PointF(leftX, fy.coerceIn(m + r, Float.MAX_VALUE))
        }
        val rightX = (fx + vo + r).coerceAtMost(width - m - r)
        return PointF(rightX, fy.coerceIn(m + r, Float.MAX_VALUE))
    }

    /**
     * Draws a circular magnifying glass centred at [center] showing a [LOUPE_ZOOM]×
     * zoom of the [cornerBitmapPt] area. Quad edge lines are also drawn inside the loupe.
     *
     * Ported from FairScan's MagnifyingGlass composable.
     */
    private fun drawLoupe(canvas: Canvas, bmp: Bitmap, cornerBitmapPt: Point, center: PointF) {
        val r = loupePx

        // Half-width of the bitmap region that maps to the loupe diameter
        val regionHalf = r / (bitmapScale.toFloat() * LOUPE_ZOOM)

        val bx = cornerBitmapPt.x.toFloat()
        val by = cornerBitmapPt.y.toFloat()

        val srcLeft   = (bx - regionHalf).coerceAtLeast(0f)
        val srcTop    = (by - regionHalf).coerceAtLeast(0f)
        val srcRight  = (bx + regionHalf).coerceAtMost(bmp.width.toFloat())
        val srcBottom = (by + regionHalf).coerceAtMost(bmp.height.toFloat())
        val srcRect   = Rect(srcLeft.toInt(), srcTop.toInt(), srcRight.toInt(), srcBottom.toInt())

        // Clip canvas to the loupe circle
        val loupePath = Path().apply { addCircle(center.x, center.y, r, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(loupePath)
        canvas.drawColor(Color.BLACK)  // background for areas outside the image

        if (srcRect.width() > 0 && srcRect.height() > 0) {
            val diameter = r * 2
            // Shift dst to compensate when src was clamped at image edges (FairScan pattern)
            val dstOffX = ((srcLeft - (bx - regionHalf)) / (2 * regionHalf)) * diameter
            val dstOffY = ((srcTop  - (by - regionHalf)) / (2 * regionHalf)) * diameter
            val dstW = ((srcRect.width()  / (2 * regionHalf)) * diameter).toInt()
            val dstH = ((srcRect.height() / (2 * regionHalf)) * diameter).toInt()
            val dstRect = RectF(
                center.x - r + dstOffX, center.y - r + dstOffY,
                center.x - r + dstOffX + dstW, center.y - r + dstOffY + dstH
            )
            canvas.drawBitmap(bmp, srcRect, dstRect, null)
        }

        // Draw quad edge lines inside the loupe so the user sees where the boundary sits
        val originX = bx - regionHalf
        val originY = by - regionHalf
        val scale   = (r * 2) / (2 * regionHalf)
        for (i in 0..3) {
            val from = corners[i]; val to = corners[(i + 1) % 4]
            canvas.drawLine(
                center.x - r + ((from.x.toFloat() - originX) * scale),
                center.y - r + ((from.y.toFloat() - originY) * scale),
                center.x - r + ((to.x.toFloat()   - originX) * scale),
                center.y - r + ((to.y.toFloat()   - originY) * scale),
                loupeLinePaint
            )
        }

        canvas.restore()
        // Loupe border ring
        canvas.drawCircle(center.x, center.y, r - loupeBorderPaint.strokeWidth / 2f, loupeBorderPaint)
    }

    // ── touch handling ─────────────────────────────────────────────────────────

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val vp = corners.map { toView(it) }
                dragIdx = vp.indexOfFirst { p ->
                    val dx = p.x - event.x; val dy = p.y - event.y
                    sqrt(dx * dx + dy * dy) < cornerTouchPx
                }
                if (dragIdx < 0) return false
                dragViewX = event.x; dragViewY = event.y
                clearLiftWiggleState()
                parent?.requestDisallowInterceptTouchEvent(true)
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (dragIdx < 0) return true
                val newBitmapPt = toBitmap(event.x, event.y)

                // Save pre-step state for lift-wiggle rollback (FairScan: CropScreenState.recordDragStep)
                recordDragStep(event.x, event.y)

                // Build candidate quad and only apply if it remains strictly convex
                // (FairScan: QuadEditingHandler.updateQuadCorner — candidate.isConvex() guard)
                val candidate = Array(4) { i -> Point(corners[i].x, corners[i].y) }
                candidate[dragIdx].x = newBitmapPt.x; candidate[dragIdx].y = newBitmapPt.y
                if (isConvex(candidate)) {
                    corners[dragIdx].x = newBitmapPt.x; corners[dragIdx].y = newBitmapPt.y
                }
                dragViewX = event.x; dragViewY = event.y
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                // Rollback if last movement looks like a finger-lift artefact
                // (FairScan: CropScreenState.rollbackLastDragStepIfLikelyLiftWiggle)
                if (dragIdx >= 0) rollbackIfLiftWiggle()
                parent?.requestDisallowInterceptTouchEvent(false)
                dragIdx = -1
                invalidate()
                return true
            }
        }
        return false
    }

    // ── lift-wiggle helpers (FairScan: CropScreenState) ───────────────────────

    private fun recordDragStep(newViewX: Float, newViewY: Float) {
        // Snapshot corners BEFORE this step is applied
        for (i in 0..3) { cornersBeforeLastStep[i].x = corners[i].x; cornersBeforeLastStep[i].y = corners[i].y }
        val dx = newViewX - dragViewX; val dy = newViewY - dragViewY
        lastStepDistPx = sqrt(dx * dx + dy * dy)
        lastStepMs     = System.currentTimeMillis()
    }

    private fun rollbackIfLiftWiggle() {
        if (lastStepMs == 0L) return
        val isRecent = System.currentTimeMillis() - lastStepMs <= LIFT_WIGGLE_WINDOW_MS
        val isSmall  = lastStepDistPx <= liftWiggleMaxPx
        if (isRecent && isSmall) {
            for (i in 0..3) { corners[i].x = cornersBeforeLastStep[i].x; corners[i].y = cornersBeforeLastStep[i].y }
        }
    }

    private fun clearLiftWiggleState() {
        lastStepDistPx = Float.MAX_VALUE
        lastStepMs     = 0L
    }
}
