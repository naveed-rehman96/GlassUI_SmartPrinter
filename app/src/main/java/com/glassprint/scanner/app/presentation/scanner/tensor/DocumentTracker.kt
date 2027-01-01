package com.glassprint.scanner.app.presentation.scanner.tensor

import com.glassprint.scanner.app.presentation.scanner.model.DetectionResult
import org.opencv.core.Point
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Tracks a rolling window of detection results and reports when the document
 * position is stable enough for a reliable auto-capture.
 *
 * Stability requires ALL of the following simultaneously for ≥ 500 ms:
 *   • Confidence       > 0.85
 *   • Corner movement  < 10 px between consecutive frames  (original bitmap space)
 *   • Area variation   < 5 %  across the last [MIN_STABLE_ENTRIES] frames
 */
class DocumentTracker {

    companion object {
        private const val HISTORY_SIZE        = 10
        private const val MIN_STABLE_ENTRIES  = 5
        private const val MIN_CONFIDENCE      = 0.85f
        private const val MAX_CORNER_MOVE_PX  = 10.0   // pixels (original bitmap coords)
        private const val MAX_AREA_VARIATION  = 0.05   // 5 % (max−min) / mean
        private const val STABLE_DURATION_MS  = 500L
    }

    private data class Entry(
        val corners:     Array<Point>,
        val quadArea:    Double,
        val confidence:  Float,
        val timestampMs: Long
    )

    private val history = ArrayDeque<Entry>(HISTORY_SIZE)
    private var stableSinceMs = -1L

    // ── public API ────────────────────────────────────────────────────────────

    /** Call every time a new [DetectionResult] is produced. */
    fun update(result: DetectionResult) {
        if (history.size >= HISTORY_SIZE) history.removeFirst()
        history.addLast(
            Entry(
                corners     = result.corners,
                quadArea    = polygonArea(result.corners),
                confidence  = result.confidence,
                timestampMs = System.currentTimeMillis()
            )
        )
        if (metricsPass()) {
            if (stableSinceMs < 0L) stableSinceMs = System.currentTimeMillis()
        } else {
            stableSinceMs = -1L
        }
    }

    /** Call when detection returns null (document lost) or on mode change. */
    fun reset() {
        history.clear()
        stableSinceMs = -1L
    }

    /**
     * True when all stability conditions are met AND have been held for ≥ 500 ms.
     * Use this as the single gate for auto-capture.
     */
    fun isStable(): Boolean =
        stableSinceMs >= 0L &&
        System.currentTimeMillis() - stableSinceMs >= STABLE_DURATION_MS

    /**
     * Returns 0.0–1.0 representing progress toward stable state.
     * Drives the countdown progress bar.
     */
    fun stabilityProgress(): Float {
        if (!metricsPass() || stableSinceMs < 0L) return 0f
        return ((System.currentTimeMillis() - stableSinceMs).toFloat() / STABLE_DURATION_MS)
            .coerceIn(0f, 1f)
    }

    // ── metric checks ─────────────────────────────────────────────────────────

    private fun metricsPass(): Boolean {
        if (history.size < MIN_STABLE_ENTRIES) return false
        val recent = history.toList().takeLast(MIN_STABLE_ENTRIES)

        // Confidence gate
        if (recent.any { it.confidence < MIN_CONFIDENCE }) return false

        // Corner movement: max displacement of any corner between consecutive frames
        for (i in 1 until recent.size) {
            if (maxCornerMovement(recent[i - 1].corners, recent[i].corners) > MAX_CORNER_MOVE_PX) {
                return false
            }
        }

        // Area variation: (max − min) / mean < 5 %
        val areas  = recent.map { it.quadArea }
        val mean   = areas.average()
        val spread = areas.max() - areas.min()
        if (mean > 0 && spread / mean > MAX_AREA_VARIATION) return false

        return true
    }

    /** Maximum L2 distance across all 4 corner pairs between two frames. */
    private fun maxCornerMovement(a: Array<Point>, b: Array<Point>): Double =
        a.indices.maxOf { i ->
            val dx = a[i].x - b[i].x
            val dy = a[i].y - b[i].y
            sqrt(dx * dx + dy * dy)
        }

    /** Shoelace formula for signed polygon area. */
    private fun polygonArea(pts: Array<Point>): Double {
        var area = 0.0
        val n = pts.size
        for (i in pts.indices) {
            val j = (i + 1) % n
            area += pts[i].x * pts[j].y - pts[j].x * pts[i].y
        }
        return abs(area) / 2.0
    }
}
