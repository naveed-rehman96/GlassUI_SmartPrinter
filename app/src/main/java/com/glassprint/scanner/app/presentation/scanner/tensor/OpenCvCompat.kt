package com.glassprint.scanner.app.presentation.scanner.tensor

import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Replacements for Imgproc functions removed/moved in OpenCV 5.0.
 * contourArea  — Shoelace (Green's theorem)
 * arcLength    — sum of Euclidean segment lengths
 * approxPolyDP — Ramer-Douglas-Peucker (open + closed curves)
 * getPerspectiveTransform — 8×8 Gauss-Jordan on the DLT system
 */
object OpenCvCompat {

    fun contourArea(contour: MatOfPoint): Double {
        val pts = contour.toArray()
        val n = pts.size
        if (n < 3) return 0.0
        var sum = 0.0
        for (i in 0 until n) {
            val j = (i + 1) % n
            sum += pts[i].x * pts[j].y - pts[j].x * pts[i].y
        }
        return abs(sum) / 2.0
    }

    fun arcLength(curve: MatOfPoint2f, closed: Boolean): Double {
        val pts = curve.toArray()
        val n = pts.size
        if (n < 2) return 0.0
        var len = 0.0
        val limit = if (closed) n else n - 1
        for (i in 0 until limit) {
            val a = pts[i]; val b = pts[(i + 1) % n]
            len += hypot(b.x - a.x, b.y - a.y)
        }
        return len
    }

    fun approxPolyDP(
        curve: MatOfPoint2f, approxCurve: MatOfPoint2f,
        epsilon: Double, closed: Boolean
    ) {
        val pts = curve.toArray().toList()
        if (pts.size < 2) { approxCurve.fromArray(*pts.toTypedArray()); return }
        val result = if (closed) rdpClosed(pts, epsilon) else rdpOpen(pts, epsilon)
        approxCurve.fromArray(*result.toTypedArray())
    }

    fun getPerspectiveTransform(src: MatOfPoint2f, dst: MatOfPoint2f): Mat {
        val sp = src.toArray(); val dp = dst.toArray()
        // Augmented 8×9 matrix for the DLT system A·x = b
        val ab = Array(8) { i ->
            val half = i / 2; val row = i % 2
            val sx = sp[half].x; val sy = sp[half].y
            val dx = dp[half].x; val dy = dp[half].y
            if (row == 0)
                doubleArrayOf(sx, sy, 1.0, 0.0, 0.0, 0.0, -dx * sx, -dx * sy, dx)
            else
                doubleArrayOf(0.0, 0.0, 0.0, sx, sy, 1.0, -dy * sx, -dy * sy, dy)
        }
        gaussJordan(ab, 8)
        val M = Mat(3, 3, CvType.CV_64F)
        M.put(0, 0,
            ab[0][8], ab[1][8], ab[2][8],
            ab[3][8], ab[4][8], ab[5][8],
            ab[6][8], ab[7][8], 1.0)
        return M
    }

    // ── RDP ────────────────────────────────────────────────────────────────────

    private fun rdpOpen(pts: List<Point>, eps: Double): List<Point> {
        if (pts.size <= 2) return pts.toList()
        val first = pts.first(); val last = pts.last()
        var maxDist = 0.0; var maxIdx = 1
        for (i in 1 until pts.size - 1) {
            val d = perpDist(pts[i], first, last)
            if (d > maxDist) { maxDist = d; maxIdx = i }
        }
        return if (maxDist > eps) {
            rdpOpen(pts.subList(0, maxIdx + 1), eps).dropLast(1) +
            rdpOpen(pts.subList(maxIdx, pts.size), eps)
        } else {
            listOf(first, last)
        }
    }

    private fun rdpClosed(pts: List<Point>, eps: Double): List<Point> {
        val n = pts.size
        if (n <= 3) return pts.toList()
        // Split at the point farthest from pts[0] — for rectangles this is the opposite corner
        val p0 = pts[0]
        var maxD = 0.0; var splitIdx = n / 2
        for (i in 1 until n) {
            val d = hypot(pts[i].x - p0.x, pts[i].y - p0.y)
            if (d > maxD) { maxD = d; splitIdx = i }
        }
        val r1 = rdpOpen(pts.subList(0, splitIdx + 1), eps)
        val r2 = rdpOpen(pts.subList(splitIdx, n) + listOf(pts[0]), eps)
        return r1.dropLast(1) + r2.dropLast(1)
    }

    private fun perpDist(p: Point, a: Point, b: Point): Double {
        val dx = b.x - a.x; val dy = b.y - a.y
        val len = hypot(dx, dy)
        if (len < 1e-10) return hypot(p.x - a.x, p.y - a.y)
        return abs((p.x - a.x) * dy - (p.y - a.y) * dx) / len
    }

    // ── Gauss-Jordan elimination (in-place, augmented matrix) ──────────────────

    private fun gaussJordan(ab: Array<DoubleArray>, n: Int) {
        for (col in 0 until n) {
            var maxRow = col
            for (row in col + 1 until n) {
                if (abs(ab[row][col]) > abs(ab[maxRow][col])) maxRow = row
            }
            val tmp = ab[col]; ab[col] = ab[maxRow]; ab[maxRow] = tmp
            val pivot = ab[col][col]
            if (abs(pivot) < 1e-12) continue
            for (j in col..n) ab[col][j] /= pivot
            for (row in 0 until n) {
                if (row == col) continue
                val f = ab[row][col]
                if (abs(f) < 1e-15) continue
                for (j in col..n) ab[row][j] -= f * ab[col][j]
            }
        }
    }
}
