package com.glassprint.scanner.app.presentation.pdfedit

import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.RectF

enum class EditTool { SELECT, SIGNATURE, DRAW, HIGHLIGHT, UNDERLINE, STRIKEOUT, TEXT }

/**
 * Annotations live in normalized page coordinates: x and y are 0..1 of the page as it is *displayed*
 * (top-left origin), sizes are fractions of the page width. They are drawn live by
 * [AnnotationOverlayView] and burned into the PDF by [PdfEditOps.applyAnnotations].
 */
sealed class PdfAnnotation {

    /** Axis-aligned bounds in normalized coordinates (height is in page-width units converted by [aspect]). */
    abstract fun bounds(aspect: Float): RectF

    abstract fun moveBy(dx: Float, dy: Float)

    class Ink(val points: MutableList<PointF>, var color: Int, var widthNorm: Float) : PdfAnnotation() {
        override fun bounds(aspect: Float): RectF {
            val r = RectF(points.first().x, points.first().y, points.first().x, points.first().y)
            points.forEach { r.union(it.x, it.y) }
            val pad = widthNorm / 2f
            r.inset(-pad, -pad)
            return r
        }

        override fun moveBy(dx: Float, dy: Float) = points.forEach { it.offset(dx, dy) }
    }

    /** Highlight / underline / strikeout all share a dragged rectangle. */
    class Marker(val kind: Kind, val rect: RectF, var color: Int) : PdfAnnotation() {
        enum class Kind { HIGHLIGHT, UNDERLINE, STRIKEOUT }

        override fun bounds(aspect: Float) = RectF(rect)
        override fun moveBy(dx: Float, dy: Float) = rect.offset(dx, dy)
    }

    class Text(var x: Float, var y: Float, var text: String, var sizeNorm: Float, var color: Int) : PdfAnnotation() {
        override fun bounds(aspect: Float): RectF {
            val lines = text.split('\n')
            val widest = lines.maxOf { it.length }
            val w = sizeNorm * 0.55f * widest                    // width in page-width units
            val h = sizeNorm * 1.2f * lines.size * aspect        // line height is in width units -> y fraction
            return RectF(x, y, x + w, y + h)
        }

        override fun moveBy(dx: Float, dy: Float) { x += dx; y += dy }
    }

    class Signature(val bitmap: Bitmap, var x: Float, var y: Float, var widthNorm: Float) : PdfAnnotation() {
        private val ratio = bitmap.height.toFloat() / bitmap.width.toFloat()

        /** Height in page-width units, converted to page-height units with [aspect] (= pageWidth / pageHeight). */
        override fun bounds(aspect: Float) = RectF(x, y, x + widthNorm, y + widthNorm * ratio * aspect)

        override fun moveBy(dx: Float, dy: Float) { x += dx; y += dy }

        fun heightNorm(aspect: Float) = widthNorm * ratio * aspect
    }
}

/** All pending annotations of one editing session plus an undo / redo history. */
class AnnotationStore {

    private interface Step {
        fun undo()
        fun redo()
    }

    private val pages = HashMap<Int, MutableList<PdfAnnotation>>()
    private val undoStack = ArrayDeque<Step>()
    private val redoStack = ArrayDeque<Step>()

    var onChanged: (() -> Unit)? = null

    fun forPage(index: Int): MutableList<PdfAnnotation> = pages.getOrPut(index) { mutableListOf() }

    fun all(): Map<Int, List<PdfAnnotation>> = pages.filterValues { it.isNotEmpty() }

    fun hasAny() = pages.values.any { it.isNotEmpty() }
    val canUndo get() = undoStack.isNotEmpty()
    val canRedo get() = redoStack.isNotEmpty()

    fun add(page: Int, annotation: PdfAnnotation) {
        forPage(page).add(annotation)
        record(object : Step {
            override fun undo() { forPage(page).remove(annotation) }
            override fun redo() { forPage(page).add(annotation) }
        })
    }

    fun remove(page: Int, annotation: PdfAnnotation) {
        val list = forPage(page)
        val index = list.indexOf(annotation)
        if (index < 0) return
        list.removeAt(index)
        record(object : Step {
            override fun undo() { forPage(page).add(index.coerceAtMost(forPage(page).size), annotation) }
            override fun redo() { forPage(page).remove(annotation) }
        })
    }

    /** Record a move that has already been applied. */
    fun moved(annotation: PdfAnnotation, dx: Float, dy: Float) {
        if (dx == 0f && dy == 0f) return
        record(object : Step {
            override fun undo() = annotation.moveBy(-dx, -dy)
            override fun redo() = annotation.moveBy(dx, dy)
        })
    }

    /** Record a resize that has already been applied (text size or signature width). */
    fun resized(annotation: PdfAnnotation, before: Float, after: Float) {
        if (before == after) return
        record(object : Step {
            override fun undo() = setSize(annotation, before)
            override fun redo() = setSize(annotation, after)
        })
    }

    private fun setSize(a: PdfAnnotation, v: Float) {
        when (a) {
            is PdfAnnotation.Text -> a.sizeNorm = v
            is PdfAnnotation.Signature -> a.widthNorm = v
            else -> Unit
        }
    }

    fun undo(): Boolean {
        val step = undoStack.removeLastOrNull() ?: return false
        step.undo(); redoStack.addLast(step); onChanged?.invoke(); return true
    }

    fun redo(): Boolean {
        val step = redoStack.removeLastOrNull() ?: return false
        step.redo(); undoStack.addLast(step); onChanged?.invoke(); return true
    }

    fun clear() {
        pages.clear(); undoStack.clear(); redoStack.clear(); onChanged?.invoke()
    }

    private fun record(step: Step) {
        undoStack.addLast(step); redoStack.clear(); onChanged?.invoke()
    }
}
