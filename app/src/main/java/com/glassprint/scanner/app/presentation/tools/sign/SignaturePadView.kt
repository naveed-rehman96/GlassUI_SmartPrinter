package com.glassprint.scanner.app.presentation.tools.sign

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

class SignaturePadView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : View(context, attrs, defStyle) {

    private val paths = mutableListOf<Pair<Path, Paint>>()
    private val undoStack = mutableListOf<Pair<Path, Paint>>()
    private var currentPath = Path()
    private var currentPaint = buildPaint(Color.BLACK, 6f)

    var strokeColor: Int = Color.BLACK
        set(value) { field = value; currentPaint = buildPaint(value, currentPaint.strokeWidth) }

    var strokeWidth: Float = 6f
        set(value) { field = value; currentPaint = buildPaint(strokeColor, value) }

    private fun buildPaint(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        strokeWidth = width
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for ((path, paint) in paths) canvas.drawPath(path, paint)
        canvas.drawPath(currentPath, currentPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                currentPath = Path()
                currentPaint = buildPaint(strokeColor, strokeWidth)
                currentPath.moveTo(x, y)
            }
            MotionEvent.ACTION_MOVE -> {
                currentPath.lineTo(x, y)
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                currentPath.lineTo(x, y)
                paths.add(Pair(currentPath, currentPaint))
                invalidate()
            }
        }
        return true
    }

    fun undo() {
        if (paths.isNotEmpty()) {
            undoStack.add(paths.removeAt(paths.lastIndex))
            invalidate()
        }
    }

    fun clear() {
        paths.clear()
        undoStack.clear()
        currentPath = Path()
        invalidate()
    }

    fun isEmpty() = paths.isEmpty()

    fun getSignatureBitmap(): Bitmap {
        val bmp = Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        for ((path, paint) in paths) canvas.drawPath(path, paint)
        return bmp
    }
}
