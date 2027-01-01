package com.glassprint.scanner.app.presentation.scanner.tensor

import android.graphics.Bitmap
import com.glassprint.scanner.app.presentation.scanner.model.DetectionResult
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.acos
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

object DocumentDetector {

    // ── tuneable constants ────────────────────────────────────────────────────
    private const val TARGET_LONG_EDGE       = 960.0
    private const val MIN_AREA_RATIO         = 0.15
    private const val MAX_AREA_RATIO         = 0.95
    private const val MIN_ANGLE_DEG          = 70.0
    private const val MAX_ANGLE_DEG          = 110.0
    private const val MAX_CONTOURS_EVALUATED = 10

    // Morphological kernel — constant shape, created once
    private val morphKernel by lazy {
        Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0))
    }

    // ── public API ────────────────────────────────────────────────────────────

    fun detect(bitmap: Bitmap): DetectionResult? {
        val src = Mat()
        Utils.bitmapToMat(bitmap, src)

        // 1. Resize: long edge → 960 px keeps processing cost constant regardless of sensor resolution
        val longEdge = max(src.rows(), src.cols()).toDouble()
        val scale = if (longEdge > TARGET_LONG_EDGE) TARGET_LONG_EDGE / longEdge else 1.0
        // Avoid an unnecessary full-resolution copy when no resize is needed.
        val work: Mat
        if (scale < 1.0) {
            work = Mat()
            Imgproc.resize(src, work, Size(src.cols() * scale, src.rows() * scale))
            src.release()
        } else {
            work = src   // work IS src; released via work.release() below
        }

        val imgW    = work.cols().toDouble()
        val imgH    = work.rows().toDouble()
        val imgArea = imgW * imgH

        // 2. Grayscale
        val gray = Mat()
        Imgproc.cvtColor(work, gray, Imgproc.COLOR_RGBA2GRAY)
        work.release()

        // 3. Gaussian blur — reduces noise before edge detection
        Imgproc.GaussianBlur(gray, gray, Size(5.0, 5.0), 0.0)

        // 4a. Edge path 1: plain Canny — best for high-contrast boundaries (coloured docs)
        val edges1 = Mat()
        Imgproc.Canny(gray, edges1, 50.0, 150.0)

        // 4b. Edge path 2: adaptive threshold → Canny
        //     Handles: white paper on white desk, CNIC cards, receipts, low-light images
        val thresh = Mat()
        Imgproc.adaptiveThreshold(
            gray, thresh, 255.0,
            Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C, Imgproc.THRESH_BINARY, 11, 2.0
        )
        gray.release()
        val edges2 = Mat()
        Imgproc.Canny(thresh, edges2, 30.0, 100.0)
        thresh.release()

        // 5. Merge — union catches edges missed by either path alone
        val merged = Mat()
        Core.bitwise_or(edges1, edges2, merged)
        edges1.release()
        edges2.release()

        // 6. Morphological close — bridges small gaps in the document outline
        Imgproc.morphologyEx(merged, merged, Imgproc.MORPH_CLOSE, morphKernel)

        // 7. External contours only — ignores text/graphics printed inside the document
        val contours = mutableListOf<MatOfPoint>()
        val hierarchy = Mat()
        Imgproc.findContours(merged, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
        merged.release()
        hierarchy.release()

        // 8. Evaluate at most the top-10 contours by area
        contours.sortByDescending { OpenCvCompat.contourArea(it) }
        val result = evaluateContours(contours, imgArea, imgW, imgH, scale)

        contours.forEach { it.release() }
        return result
    }

    // ── contour evaluation ────────────────────────────────────────────────────

    private fun evaluateContours(
        contours: List<MatOfPoint>,
        imgArea: Double, imgW: Double, imgH: Double, scale: Double
    ): DetectionResult? {
        val minArea = imgArea * MIN_AREA_RATIO
        val maxArea = imgArea * MAX_AREA_RATIO
        var best: DetectionResult? = null

        for (contour in contours.take(MAX_CONTOURS_EVALUATED)) {
            val area = OpenCvCompat.contourArea(contour)
            if (area < minArea || area > maxArea) continue

            // Polygon approximation: ε proportional to perimeter for scale-invariance
            val c2f  = MatOfPoint2f(*contour.toArray())
            val peri = OpenCvCompat.arcLength(c2f, true)
            val approx = MatOfPoint2f()
            OpenCvCompat.approxPolyDP(c2f, approx, 0.02 * peri, true)
            c2f.release()

            if (approx.total() != 4L) { approx.release(); continue }

            val pts = approx.toArray()
            approx.release()

            // Rectangle validation: convexity + interior angles
            if (!isConvex(pts)) continue
            val angles = interiorAngles(pts)
            if (!angles.all { it in MIN_ANGLE_DEG..MAX_ANGLE_DEG }) continue

            // Confidence scoring: pick best confidence, not largest area
            val scores = computeScores(pts, area, angles, imgArea, imgW, imgH)
            if (scores.confidence > (best?.confidence ?: 0f)) {
                val finalCorners = if (scale < 1.0)
                    pts.map { Point(it.x / scale, it.y / scale) }.toTypedArray()
                else pts
                best = DetectionResult(
                    corners = sortCorners(finalCorners),
                    confidence = scores.confidence,
                    areaScore = scores.areaScore,
                    rectangularityScore = scores.rectangularityScore,
                    angleScore = scores.angleScore,
                    centerScore = scores.centerScore
                )
            }
        }
        return best
    }

    // ── rectangle validation helpers ──────────────────────────────────────────

    /**
     * Checks convexity via cross-product sign consistency — no Mat allocation.
     * All cross-products of consecutive edge pairs must share the same sign.
     */
    private fun isConvex(pts: Array<Point>): Boolean {
        val n = pts.size
        var sign = 0
        for (i in 0 until n) {
            val a = pts[i]; val b = pts[(i + 1) % n]; val c = pts[(i + 2) % n]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (abs(cross) < 1e-10) continue
            val s = if (cross > 0) 1 else -1
            if (sign == 0) sign = s else if (sign != s) return false
        }
        return true
    }

    /**
     * Interior angle at each of the 4 corners using the dot-product formula.
     * A perfect rectangle has all angles = 90°; valid range is [70°, 110°].
     */
    private fun interiorAngles(pts: Array<Point>): DoubleArray {
        val n = pts.size
        return DoubleArray(n) { i ->
            val prev = pts[(i - 1 + n) % n]
            val curr = pts[i]
            val next = pts[(i + 1) % n]
            val v1x = prev.x - curr.x;  val v1y = prev.y - curr.y
            val v2x = next.x - curr.x;  val v2y = next.y - curr.y
            val dot = v1x * v2x + v1y * v2y
            val mag = sqrt(v1x * v1x + v1y * v1y) * sqrt(v2x * v2x + v2y * v2y)
            if (mag < 1e-10) 90.0
            else Math.toDegrees(acos((dot / mag).coerceIn(-1.0, 1.0)))
        }
    }

    // ── confidence scoring ────────────────────────────────────────────────────

    private data class Scores(
        val confidence: Float,
        val areaScore: Float, val rectangularityScore: Float,
        val angleScore: Float, val centerScore: Float
    )

    /**
     * Weighted confidence score:
     *   area(0.35) + rectangularity(0.30) + angles(0.20) + center(0.15)
     */
    private fun computeScores(
        pts: Array<Point>, area: Double, angles: DoubleArray,
        imgArea: Double, imgW: Double, imgH: Double
    ): Scores {
        // Area score: reward documents that fill a useful portion of the frame
        val areaRatio = area / imgArea
        val areaScore = ((areaRatio - MIN_AREA_RATIO) / (MAX_AREA_RATIO - MIN_AREA_RATIO))
            .toFloat().coerceIn(0f, 1f)

        // Rectangularity: quad area vs axis-aligned bounding-box area — 1.0 = perfect rectangle
        val boundArea = (pts.maxOf { it.x } - pts.minOf { it.x }) *
                        (pts.maxOf { it.y } - pts.minOf { it.y })
        val rectScore = if (boundArea > 0) (area / boundArea).toFloat() else 0f

        // Angle score: average closeness of all 4 interior angles to 90°
        val angleScore = angles.map { angle ->
            (1.0 - Math.abs(angle - 90.0) / 90.0).coerceIn(0.0, 1.0)
        }.average().toFloat()

        // Center score: how close the quad centroid is to the image centre
        val cx      = pts.sumOf { it.x } / pts.size
        val cy      = pts.sumOf { it.y } / pts.size
        val maxDist = sqrt((imgW / 2.0).let { it * it } + (imgH / 2.0).let { it * it })
        val dist    = sqrt((cx - imgW / 2.0).let { it * it } + (cy - imgH / 2.0).let { it * it })
        val centScore = (1.0 - dist / maxDist).toFloat().coerceIn(0f, 1f)

        val confidence = (areaScore * 0.35f + rectScore * 0.30f +
                          angleScore * 0.20f + centScore * 0.15f).coerceIn(0f, 1f)

        return Scores(confidence, areaScore, rectScore, angleScore, centScore)
    }

    // ── centroid-based corner ordering ────────────────────────────────────────

    /**
     * Sorts 4 corners into [TL, TR, BR, BL] for any document orientation.
     *
     * Algorithm:
     *   1. Compute centroid of the 4 points.
     *   2. Compute atan2 angle of each corner relative to the centroid.
     *      In image coordinates (y-down), ascending atan2 naturally maps to
     *      TL → TR → BR → BL for upright documents (and is stable for any rotation).
     *   3. The corner with the most negative angle is image-space top-left → TL.
     *
     * Works for: rotated, upside-down, landscape, and perspective-distorted documents.
     */
    private fun sortCorners(pts: Array<Point>): Array<Point> {
        val cx = pts.sumOf { it.x } / pts.size
        val cy = pts.sumOf { it.y } / pts.size
        // ascending atan2 in image coords: TL(-135°) → TR(-45°) → BR(45°) → BL(135°)
        return pts.sortedBy { Math.atan2(it.y - cy, it.x - cx) }.toTypedArray()
    }
}
