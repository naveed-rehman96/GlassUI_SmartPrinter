package com.glassprint.scanner.app.presentation.pdfedit

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.core.content.ContextCompat
import com.glassprint.scanner.app.R
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Transparent layer on top of one rendered PDF page. It draws the page's pending annotations and,
 * when [interactive], lets the user create, select, move, resize and delete them.
 */
class AnnotationOverlayView(context: Context) : View(context) {

    var annotations: List<PdfAnnotation> = emptyList()
        set(value) { field = value; invalidate() }
    var tool: EditTool = EditTool.SELECT
    var interactive = false
    var drawColor = Color.RED
    var inkWidthNorm = 0.006f
    var selected: PdfAnnotation? = null
        set(value) { field = value; invalidate() }

    var onAdd: ((PdfAnnotation) -> Unit)? = null
    var onTextTap: ((Float, Float) -> Unit)? = null
    var onSignatureTap: ((Float, Float) -> Unit)? = null
    var onMoved: ((PdfAnnotation, Float, Float) -> Unit)? = null
    var onResized: ((PdfAnnotation, Float, Float) -> Unit)? = null
    var onDelete: ((PdfAnnotation) -> Unit)? = null
    var onSelectionChanged: ((PdfAnnotation?) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val accent = ContextCompat.getColor(context, R.color.colorPrimary)

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.SANS_SERIF }
    private val selectPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = accent; strokeWidth = 1.5f * density
        pathEffect = DashPathEffect(floatArrayOf(8f * density, 5f * density), 0f)
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
    private val handleRing = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val tmpPath = Path()

    // gesture state
    private enum class Mode { NONE, DRAW, MARK, MOVE, RESIZE }
    private var mode = Mode.NONE
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var movedTotalX = 0f
    private var movedTotalY = 0f
    private var resizeStart = 0f
    private var resizeStartDist = 1f
    private val livePoints = mutableListOf<PointF>()
    private val liveRect = RectF()

    // ---- drawing ----------------------------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        annotations.forEach { draw(canvas, it, w, h) }

        when (mode) {
            Mode.DRAW -> if (livePoints.size > 1) {
                strokePaint.color = drawColor
                strokePaint.strokeWidth = max(inkWidthNorm * w, 1f)
                tmpPath.reset()
                tmpPath.moveTo(livePoints[0].x * w, livePoints[0].y * h)
                livePoints.drop(1).forEach { tmpPath.lineTo(it.x * w, it.y * h) }
                canvas.drawPath(tmpPath, strokePaint)
            }
            Mode.MARK -> drawMarker(canvas, tool.toKind(), RectF(liveRect.left * w, liveRect.top * h, liveRect.right * w, liveRect.bottom * h), drawColor, w)
            else -> Unit
        }

        selected?.takeIf { it in annotations }?.let { a ->
            val r = selectionBounds(a, w, h)
            canvas.drawRect(r, selectPaint)
            // delete button (top-left) and resize handle (bottom-right, text / signature only)
            drawHandle(canvas, r.left, r.top, true)
            if (a is PdfAnnotation.Text || a is PdfAnnotation.Signature) drawHandle(canvas, r.right, r.bottom, false)
        }
    }

    private fun drawHandle(canvas: Canvas, cx: Float, cy: Float, delete: Boolean) {
        val radius = HANDLE_DP * density / 2f
        canvas.drawCircle(cx, cy, radius + 2f * density, handleRing)
        handlePaint.color = if (delete) ContextCompat.getColor(context, R.color.colorError) else accent
        canvas.drawCircle(cx, cy, radius, handlePaint)
        strokePaint.color = Color.WHITE
        strokePaint.strokeWidth = 2f * density
        val d = radius * 0.45f
        if (delete) {
            canvas.drawLine(cx - d, cy - d, cx + d, cy + d, strokePaint)
            canvas.drawLine(cx - d, cy + d, cx + d, cy - d, strokePaint)
        } else {
            canvas.drawLine(cx - d, cy + d, cx + d, cy - d, strokePaint)
            canvas.drawLine(cx, cy + d, cx + d, cy, strokePaint)
        }
    }

    private fun draw(canvas: Canvas, a: PdfAnnotation, w: Float, h: Float) {
        when (a) {
            is PdfAnnotation.Ink -> {
                if (a.points.size < 2) return
                strokePaint.color = a.color
                strokePaint.strokeWidth = max(a.widthNorm * w, 1f)
                tmpPath.reset()
                tmpPath.moveTo(a.points[0].x * w, a.points[0].y * h)
                for (i in 1 until a.points.size) tmpPath.lineTo(a.points[i].x * w, a.points[i].y * h)
                canvas.drawPath(tmpPath, strokePaint)
            }
            is PdfAnnotation.Marker -> drawMarker(canvas, a.kind, RectF(a.rect.left * w, a.rect.top * h, a.rect.right * w, a.rect.bottom * h), a.color, w)
            is PdfAnnotation.Text -> {
                textPaint.color = a.color
                textPaint.textSize = a.sizeNorm * w
                a.text.split('\n').forEachIndexed { i, line ->
                    canvas.drawText(line, a.x * w, a.y * h + a.sizeNorm * w * (0.85f + 1.2f * i), textPaint)
                }
            }
            is PdfAnnotation.Signature -> {
                val r = pxBounds(a, w, h)
                canvas.drawBitmap(a.bitmap, null, r, bitmapPaint)
            }
        }
    }

    private fun drawMarker(canvas: Canvas, kind: PdfAnnotation.Marker.Kind, r: RectF, color: Int, w: Float) {
        when (kind) {
            PdfAnnotation.Marker.Kind.HIGHLIGHT -> {
                fillPaint.color = color
                fillPaint.alpha = 90
                canvas.drawRect(r, fillPaint)
            }
            else -> {
                strokePaint.color = color
                strokePaint.strokeWidth = max(w * 0.0026f, 1.5f)
                val y = if (kind == PdfAnnotation.Marker.Kind.UNDERLINE) r.bottom else r.centerY()
                canvas.drawLine(r.left, y, r.right, y, strokePaint)
            }
        }
    }

    private fun EditTool.toKind() = when (this) {
        EditTool.UNDERLINE -> PdfAnnotation.Marker.Kind.UNDERLINE
        EditTool.STRIKEOUT -> PdfAnnotation.Marker.Kind.STRIKEOUT
        else -> PdfAnnotation.Marker.Kind.HIGHLIGHT
    }

    /** Bounds in pixels, using real text measurement for [PdfAnnotation.Text]. */
    private fun pxBounds(a: PdfAnnotation, w: Float, h: Float): RectF = when (a) {
        is PdfAnnotation.Text -> {
            textPaint.textSize = a.sizeNorm * w
            val lines = a.text.split('\n')
            val width = lines.maxOf { textPaint.measureText(it) }
            RectF(a.x * w, a.y * h, a.x * w + width, a.y * h + a.sizeNorm * w * 1.2f * lines.size)
        }
        is PdfAnnotation.Signature -> {
            val bh = a.heightNorm(w / h)
            RectF(a.x * w, a.y * h, (a.x + a.widthNorm) * w, (a.y + bh) * h)
        }
        else -> a.bounds(w / h).let { RectF(it.left * w, it.top * h, it.right * w, it.bottom * h) }
    }

    /** Selection box in pixels with comfortable padding and minimum touch size so small text is easy to drag. */
    private fun selectionBounds(a: PdfAnnotation, w: Float, h: Float): RectF {
        val r = pxBounds(a, w, h)
        r.inset(-10f * density, -8f * density)
        val minW = 56f * density
        val minH = 40f * density
        if (r.width() < minW) {
            val extra = (minW - r.width()) / 2f
            r.left -= extra
            r.right += extra
        }
        if (r.height() < minH) {
            val extra = (minH - r.height()) / 2f
            r.top -= extra
            r.bottom += extra
        }
        return r
    }

    // ---- touch ------------------------------------------------------------------------------

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive || width == 0 || height == 0) return false
        val w = width.toFloat()
        val h = height.toFloat()
        val x = event.x
        val y = event.y

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x; downY = y; lastX = x; lastY = y
                movedTotalX = 0f; movedTotalY = 0f
                when (tool) {
                    EditTool.SELECT -> return startSelectGesture(x, y, w, h, clearOnMiss = true)
                    EditTool.TEXT, EditTool.SIGNATURE -> {
                        if (startSelectGesture(x, y, w, h, clearOnMiss = false)) {
                            return true
                        }
                        mode = Mode.NONE
                        return true
                    }
                    EditTool.DRAW -> {
                        mode = Mode.DRAW
                        livePoints.clear()
                        livePoints += PointF(x / w, y / h)
                    }
                    EditTool.HIGHLIGHT, EditTool.UNDERLINE, EditTool.STRIKEOUT -> {
                        mode = Mode.MARK
                        liveRect.set(x / w, y / h, x / w, y / h)
                    }
                }
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                when (mode) {
                    Mode.DRAW -> { livePoints += PointF((x / w).coerceIn(0f, 1f), (y / h).coerceIn(0f, 1f)); invalidate() }
                    Mode.MARK -> {
                        liveRect.set(min(downX, x) / w, min(downY, y) / h, max(downX, x) / w, max(downY, y) / h)
                        invalidate()
                    }
                    Mode.MOVE -> {
                        val a = selected ?: return true
                        val dx = (x - lastX) / w
                        val dy = (y - lastY) / h
                        a.moveBy(dx, dy)
                        movedTotalX += dx; movedTotalY += dy
                        invalidate()
                    }
                    Mode.RESIZE -> {
                        val a = selected ?: return true
                        val r = pxBounds(a, w, h)
                        val dist = hypot(x - r.left, y - r.top).coerceAtLeast(1f)
                        val factor = dist / resizeStartDist
                        when (a) {
                            is PdfAnnotation.Text -> a.sizeNorm = (resizeStart * factor).coerceIn(0.01f, 0.2f)
                            is PdfAnnotation.Signature -> a.widthNorm = (resizeStart * factor).coerceIn(0.05f, 0.95f)
                            else -> Unit
                        }
                        invalidate()
                    }
                    Mode.NONE -> Unit
                }
                lastX = x; lastY = y
                return true
            }
            MotionEvent.ACTION_UP -> {
                when (mode) {
                    Mode.DRAW -> {
                        if (livePoints.size == 1) livePoints += PointF(livePoints[0].x + 0.001f, livePoints[0].y)
                        onAdd?.invoke(PdfAnnotation.Ink(livePoints.toMutableList(), drawColor, inkWidthNorm))
                    }
                    Mode.MARK -> if (liveRect.width() * w > 6f * density) {
                        onAdd?.invoke(PdfAnnotation.Marker(tool.toKind(), RectF(liveRect), drawColor))
                    }
                    Mode.MOVE -> selected?.let { onMoved?.invoke(it, movedTotalX, movedTotalY) }
                    Mode.RESIZE -> selected?.let { a ->
                        val after = if (a is PdfAnnotation.Text) a.sizeNorm else (a as PdfAnnotation.Signature).widthNorm
                        onResized?.invoke(a, resizeStart, after)
                    }
                    Mode.NONE -> if (abs(x - downX) < touchSlop && abs(y - downY) < touchSlop) {
                        when (tool) {
                            EditTool.TEXT -> onTextTap?.invoke(x / w, y / h)
                            EditTool.SIGNATURE -> onSignatureTap?.invoke(x / w, y / h)
                            else -> Unit
                        }
                    }
                }
                mode = Mode.NONE
                livePoints.clear()
                invalidate()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                mode = Mode.NONE; livePoints.clear(); invalidate()
                return true
            }
        }
        return true
    }

    /** Returns false (letting the page list scroll) when the touch did not land on anything selectable. */
    private fun startSelectGesture(x: Float, y: Float, w: Float, h: Float, clearOnMiss: Boolean = true): Boolean {
        val sel = selected?.takeIf { it in annotations }
        if (sel != null) {
            val r = selectionBounds(sel, w, h)
            val reach = (HANDLE_DP * 0.6f) * density
            if (hypot(x - r.left, y - r.top) <= reach) {
                onDelete?.invoke(sel)
                selected = null
                onSelectionChanged?.invoke(null)
                return true.also { mode = Mode.NONE }
            }
            if ((sel is PdfAnnotation.Text || sel is PdfAnnotation.Signature) && hypot(x - r.right, y - r.bottom) <= reach) {
                mode = Mode.RESIZE
                resizeStart = if (sel is PdfAnnotation.Text) sel.sizeNorm else (sel as PdfAnnotation.Signature).widthNorm
                val b = pxBounds(sel, w, h)
                resizeStartDist = hypot(b.right - b.left, b.bottom - b.top).coerceAtLeast(1f)
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            if (r.contains(x, y)) {
                mode = Mode.MOVE
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
        }
        val hit = annotations.lastOrNull { hitTest(it, x, y, w, h) }
        if (hit == null) {
            if (clearOnMiss && selected != null) {
                selected = null
                onSelectionChanged?.invoke(null)
            }
            return false
        }
        selected = hit
        onSelectionChanged?.invoke(hit)
        mode = Mode.MOVE
        parent?.requestDisallowInterceptTouchEvent(true)
        return true
    }

    private fun hitTest(a: PdfAnnotation, x: Float, y: Float, w: Float, h: Float): Boolean {
        val slop = 14f * density
        return when (a) {
            is PdfAnnotation.Ink -> a.points.zipWithNext().any { (p, q) ->
                distToSegment(x, y, p.x * w, p.y * h, q.x * w, q.y * h) <= max(slop, a.widthNorm * w)
            }
            is PdfAnnotation.Text, is PdfAnnotation.Signature -> selectionBounds(a, w, h).contains(x, y)
            else -> pxBounds(a, w, h).also { it.inset(-slop / 2, -slop / 2) }.contains(x, y)
        }
    }

    private fun distToSegment(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val lenSq = dx * dx + dy * dy
        val t = if (lenSq == 0f) 0f else (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0f, 1f)
        return hypot(px - (ax + t * dx), py - (ay + t * dy))
    }

    companion object {
        private const val HANDLE_DP = 28f
    }
}
