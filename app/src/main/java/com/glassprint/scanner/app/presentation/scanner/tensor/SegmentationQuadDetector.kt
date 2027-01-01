package com.glassprint.scanner.app.presentation.scanner.tensor

import com.glassprint.scanner.app.presentation.scanner.model.DetectionResult
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.*

/**
 * Detects the document quadrilateral from a [TFLiteSegmentationService.SegmentationMask].
 *
 * Ported from the FairScan project (GPL-3.0):
 *   • DocumentDetection.kt  — adaptive-threshold pipeline + contour refinement
 *   • ContourOrientation.kt — dominant-edge orientation → quad fitting
 *   • QuadScore.kt          — probmap-weighted quad scoring
 *   • MinAreaRect.kt        — convex-hull min-area-rect fallback
 *
 * All coordinates are in [Point] (Double x, y).
 * Public entry points return corners in **frame space** (original camera frame
 * dimensions), ordered [TL, TR, BR, BL] clockwise, ready to feed into
 * [DetectionResult].
 */
object SegmentationQuadDetector {

    // ── Public API ─────────────────────────────────────────────────────────────

    /**
     * Fast single-threshold pass for live preview (~6 fps).
     * Returns (ordered corners in frame space, confidence ∈ [0,1]) or null.
     */
    fun detectLive(
        mask: TFLiteSegmentationService.SegmentationMask,
        frameW: Int, frameH: Int
    ): DetectionResult? = runDetection(mask, frameW, frameH, isLive = true)

    /**
     * Multi-threshold search for capture frames (best accuracy).
     * Returns (ordered corners in frame space, confidence ∈ [0,1]) or null.
     */
    fun detectCapture(
        mask: TFLiteSegmentationService.SegmentationMask,
        frameW: Int, frameH: Int
    ): DetectionResult? = runDetection(mask, frameW, frameH, isLive = false)

    // ── Core pipeline ──────────────────────────────────────────────────────────

    private fun runDetection(
        mask: TFLiteSegmentationService.SegmentationMask,
        frameW: Int, frameH: Int,
        isLive: Boolean
    ): DetectionResult? {
        val mat = mask.toMat()
        val mW = mask.width; val mH = mask.height

        // Best thresholds from FairScan evaluation dataset
        val thresholds = if (isLive) listOf(0.9)
        else listOf(0.5, 0.7, 0.75, 0.8, 0.85, 0.9, 0.95)

        // Primary: orientation-based quad from adaptive threshold
        var maskCorners: List<Point>? =
            findQuadAdaptiveThreshold(mat, mW, mH, frameW, frameH, mask.probmap, thresholds)

        // Fallback for capture: min-area rect on biggest contour
        if (maskCorners == null && !isLive) {
            val contour = biggestContour(mat)
            if (contour != null) {
                maskCorners = minAreaRect(contour.toList(), mW, mH)
            }
        }

        mat.release()
        maskCorners ?: return null

        // Push corners outward to undo the inset introduced by MORPH_OPEN erosion
        // and the conservative probability threshold. 8 mask-pixels ≈ 3% of a 256-wide
        // mask; coerced so corners can't escape the mask bounds.
        val expanded = expandCorners(maskCorners, expandPx = 8.0)
            .map { Point(it.x.coerceIn(0.0, mW.toDouble()), it.y.coerceIn(0.0, mH.toDouble())) }

        // Scale corners from mask space → frame space
        val sx = frameW.toDouble() / mW
        val sy = frameH.toDouble() / mH
        val frameCorners = expanded.map { Point(it.x * sx, it.y * sy) }

        // Order as TL, TR, BR, BL (clockwise, atan2 sort)
        val ordered = orderCornersClockwise(frameCorners) ?: return null

        // Confidence = mean segmentation probability in the detected quad bounding box
        val confidence = computeConfidence(mask, expanded)

        return DetectionResult(ordered, confidence)
    }

    // ── Adaptive-threshold orientation search ──────────────────────────────────

    private fun findQuadAdaptiveThreshold(
        maskMat: Mat, mW: Int, mH: Int,
        frameW: Int, frameH: Int,
        probmap: FloatArray,
        thresholds: List<Double>
    ): List<Point>? {
        // Smooth the raw probability U8 image before thresholding
        val probU8 = Mat()
        maskMat.convertTo(probU8, CvType.CV_8U, 255.0)
        val smoothed = Mat()
        Imgproc.GaussianBlur(probU8, smoothed, Size(3.0, 3.0), 0.0)

        var best: List<Point>? = null
        var bestScore = 0.0

        for (thr in thresholds) {
            val bin = Mat()
            Imgproc.threshold(smoothed, bin, thr * 255.0, 255.0, Imgproc.THRESH_BINARY)
            val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(5.0, 5.0))
            Imgproc.morphologyEx(bin, bin, Imgproc.MORPH_CLOSE, kernel)

            val quad = findQuadFromOrientation(bin, mW, mH, frameW, frameH)
            if (quad != null && isValidQuad(quad, frameW, frameH)) {
                val score = scoreQuad(quad, probmap, mW, mH)
                if (score > bestScore) { bestScore = score; best = quad }
            }
            bin.release()
        }

        smoothed.release(); probU8.release()
        return best
    }

    /** Loose validation: no corner extrapolated to negative or far-off-screen. */
    private fun isValidQuad(quad: List<Point>, maxW: Int, maxH: Int) =
        quad.all { it.x >= 0 && it.x <= maxW && it.y >= 0 && it.y <= maxH }

    // ── Single binary mask → quad ──────────────────────────────────────────────

    private fun findQuadFromOrientation(
        bin: Mat, mW: Int, mH: Int, frameW: Int, frameH: Int
    ): List<Point>? {
        val contour = biggestContour(bin) ?: return null

        // Scale to frame space so the orientation algorithm sees natural aspect ratios
        val sx = frameW.toDouble() / mW
        val sy = frameH.toDouble() / mH
        val frameContour = contour.toList().map { Point(it.x * sx, it.y * sy) }

        val frameQuad = findQuadFromContourOrientation(frameContour) ?: return null

        // Scale back to mask space for consistent coordinate system
        return frameQuad.map { Point(it.x / sx, it.y / sy) }
    }

    // ── Probmap scoring ────────────────────────────────────────────────────────

    private fun scoreQuad(
        quad: List<Point>, probmap: FloatArray, mW: Int, mH: Int
    ): Double {
        val probMat = Mat(mH, mW, CvType.CV_32F)
        probMat.put(0, 0, probmap)

        val polyMask = Mat.zeros(Size(mW.toDouble(), mH.toDouble()), CvType.CV_8U)
        Imgproc.fillPoly(polyMask, listOf(MatOfPoint(*quad.toTypedArray())), Scalar(1.0))

        val polyFloat = Mat()
        polyMask.convertTo(polyFloat, CvType.CV_32F)
        val masked = Mat()
        Core.multiply(probMat, polyFloat, masked)

        val sumProb  = Core.sumElems(masked).`val`[0]
        val sumMask  = Core.sumElems(polyFloat).`val`[0]
        val areaRatio = sumMask / (mW * mH)

        probMat.release(); polyMask.release(); polyFloat.release(); masked.release()

        return if (areaRatio < 0.02 || sumMask == 0.0) 0.0
        else (sumProb / sumMask) * (0.7 + 0.3 * areaRatio)
    }

    // ── Confidence from probmap ────────────────────────────────────────────────

    private fun computeConfidence(
        mask: TFLiteSegmentationService.SegmentationMask,
        maskCorners: List<Point>
    ): Float {
        val x0 = maskCorners.minOf { it.x }.toInt()
        val y0 = maskCorners.minOf { it.y }.toInt()
        val x1 = maskCorners.maxOf { it.x }.toInt()
        val y1 = maskCorners.maxOf { it.y }.toInt()
        return mask.meanProbInBBox(x0, y0, x1, y1)
    }

    // ── Biggest contour from binary mask ──────────────────────────────────────

    fun biggestContour(mat: Mat): MatOfPoint? {
        val refined = refineMask(mat)
        val blurred = Mat()
        Imgproc.GaussianBlur(refined, blurred, Size(5.0, 5.0), 0.0)
        refined.release()

        val edges = Mat()
        Imgproc.Canny(blurred, edges, 75.0, 200.0)
        blurred.release()

        val contours = mutableListOf<MatOfPoint>()
        val hierarchy = Mat()
        Imgproc.findContours(edges, contours, hierarchy, Imgproc.RETR_LIST, Imgproc.CHAIN_APPROX_NONE)
        edges.release(); hierarchy.release()

        return contours.maxByOrNull { OpenCvCompat.contourArea(it) }
    }

    private fun refineMask(mat: Mat): Mat {
        val binary = Mat()
        Imgproc.threshold(mat, binary, 128.0, 255.0, Imgproc.THRESH_BINARY)
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(5.0, 5.0))
        val closed = Mat()
        Imgproc.morphologyEx(binary, closed, Imgproc.MORPH_CLOSE, kernel)
        binary.release()
        val opened = Mat()
        Imgproc.morphologyEx(closed, opened, Imgproc.MORPH_OPEN, kernel)
        closed.release()
        return opened
    }

    // ── ContourOrientation: dominant-edge fitting ──────────────────────────────
    // Ported from FairScan ContourOrientation.kt (GPL-3.0)
    // Instead of Douglas-Peucker corners, this detects four dominant edge
    // directions by segmenting the contour on stable angle windows, then
    // intersects fitted lines to recover the quadrilateral vertices.

    private fun findQuadFromContourOrientation(
        contour: List<Point>,
        smoothWindow: Int = 5,
        maxAngleVar: Double = Math.toRadians(5.0),
        mergeAngleThr: Double = Math.toRadians(7.0),
        minSideLengthRatio: Double = 0.02
    ): List<Point>? {
        if (contour.size < 20) return null

        val angles = computeSmoothedAngles(contour, smoothWindow)
        val perimeter = contour.zipWithNext { a, b -> hypot(b.x - a.x, b.y - a.y) }.sum()
        val minLen = perimeter * minSideLengthRatio

        val segs = extractSegments(contour, angles, maxAngleVar, minLen)
        val merged = mergeSegments(segs, mergeAngleThr)
        val dominant = selectDominantSegments(merged, 4, Math.toRadians(25.0))
        if (dominant.size != 4) return null

        val lines = dominant.map { seg ->
            val pts = if (seg.start < seg.end)
                contour.subList(seg.start, seg.end)
            else
                contour.subList(seg.start, contour.size) + contour.subList(0, seg.end)
            fitLine(pts)
        }

        val corners = mutableListOf<Point>()
        for (i in 0 until 4) {
            corners += intersectLines(lines[i], lines[(i + 1) % 4]) ?: return null
        }
        return corners
    }

    // ── Line fitting & intersection ────────────────────────────────────────────

    private data class OLine(val p: Point, val d: Point)

    private fun fitLine(pts: List<Point>): OLine {
        val cx = pts.sumOf { it.x } / pts.size
        val cy = pts.sumOf { it.y } / pts.size
        var xx = 0.0; var xy = 0.0; var yy = 0.0
        for (p in pts) {
            val dx = p.x - cx; val dy = p.y - cy
            xx += dx * dx; xy += dx * dy; yy += dy * dy
        }
        val theta = 0.5 * atan2(2 * xy, xx - yy)
        return OLine(Point(cx, cy), Point(cos(theta), sin(theta)))
    }

    private fun intersectLines(l1: OLine, l2: OLine): Point? {
        val x1 = l1.p.x; val y1 = l1.p.y; val x2 = x1 + l1.d.x; val y2 = y1 + l1.d.y
        val x3 = l2.p.x; val y3 = l2.p.y; val x4 = x3 + l2.d.x; val y4 = y3 + l2.d.y
        val denom = (x1 - x2) * (y3 - y4) - (y1 - y2) * (x3 - x4)
        if (abs(denom) < 1e-6) return null
        return Point(
            ((x1*y2 - y1*x2)*(x3 - x4) - (x1 - x2)*(x3*y4 - y3*x4)) / denom,
            ((x1*y2 - y1*x2)*(y3 - y4) - (y1 - y2)*(x3*y4 - y3*x4)) / denom
        )
    }

    // ── Contour segmentation ───────────────────────────────────────────────────

    private data class CSeg(val start: Int, val end: Int, val angle: Double, val length: Double)

    private fun extractSegments(
        contour: List<Point>, angles: DoubleArray,
        maxAngleVar: Double, minLen: Double
    ): List<CSeg> {
        val n = contour.size
        val result = mutableListOf<CSeg>()
        val s0 = findBestStartIndex(angles)
        var segStart = s0; var refAngle = angles[s0]

        fun segLen(from: Int, to: Int): Double {
            var len = 0.0; var i = from
            while (i != to) { val j = (i + 1) % n; len += hypot(contour[j].x - contour[i].x, contour[j].y - contour[i].y); i = j }
            return len
        }

        for (step in 1..n) {
            val idx = (s0 + step) % n
            if (step < n && angleDiff(angles[idx], refAngle) < maxAngleVar) {
                refAngle = angleMean(refAngle, angles[idx])
            } else {
                val len = segLen(segStart, idx)
                if (len >= minLen) result += CSeg(segStart, idx, refAngle, len)
                segStart = idx; refAngle = angles[idx]
            }
        }
        return result
    }

    private fun findBestStartIndex(angles: DoubleArray): Int {
        val n = angles.size
        var best = 0; var bestD = 0.0
        for (i in 0 until n) {
            val d = angleDiff(angles[i], angles[(i + 1) % n])
            if (d > bestD) { bestD = d; best = (i + 1) % n }
        }
        return best
    }

    private fun mergeSegments(segs: List<CSeg>, thr: Double): List<CSeg> {
        if (segs.size <= 4) return segs
        val out = mutableListOf<CSeg>()
        var cur = segs[0]
        for (i in 1 until segs.size) {
            val p = segs[i]
            cur = if (angleDiff(p.angle, cur.angle) < thr)
                CSeg(cur.start, p.end, angleMean(cur.angle, p.angle), cur.length + p.length)
            else { out += cur; p }
        }
        out += cur; return out
    }

    private fun selectDominantSegments(
        segs: List<CSeg>, maxCount: Int, minSep: Double
    ): List<CSeg> {
        val sel = mutableListOf<CSeg>()
        for (s in segs.sortedByDescending { it.length }) {
            if (sel.none { angleDiff(s.angle, it.angle) < minSep }) {
                sel += s; if (sel.size == maxCount) break
            }
        }
        return sel.sortedBy { it.start }
    }

    private fun computeSmoothedAngles(contour: List<Point>, w: Int): DoubleArray {
        val n = contour.size
        val raw = DoubleArray(n) { i ->
            val p0 = contour[(i - 1 + n) % n]; val p1 = contour[(i + 1) % n]
            atan2(p1.y - p0.y, p1.x - p0.x)
        }
        val cosA = DoubleArray(n) { cos(raw[it]) }
        val sinA = DoubleArray(n) { sin(raw[it]) }
        val out = DoubleArray(n)
        var sx = 0.0; var sy = 0.0
        for (k in -w..w) { val i = (k + n) % n; sx += cosA[i]; sy += sinA[i] }
        out[0] = atan2(sy, sx)
        for (i in 1 until n) {
            val o = (i - w - 1 + n) % n; val inn = (i + w) % n
            sx -= cosA[o]; sy -= sinA[o]; sx += cosA[inn]; sy += sinA[inn]
            out[i] = atan2(sy, sx)
        }
        return out
    }

    // ── MinAreaRect fallback ───────────────────────────────────────────────────

    private fun minAreaRect(contour: List<Point>, imgW: Int, imgH: Int): List<Point>? {
        if (contour.size < 3) return null
        val hull = convexHull(contour)
        if (hull.size < 3) return null

        var bestArea = Double.MAX_VALUE
        var bestRect: List<Point>? = null

        for (deg in 0 until 90) {
            val angle = Math.toRadians(deg.toDouble())
            val ca = cos(angle); val sa = sin(angle)
            val rotated = hull.map { Point(it.x * ca - it.y * sa, it.x * sa + it.y * ca) }
            val minX = rotated.minOf { it.x }; val maxX = rotated.maxOf { it.x }
            val minY = rotated.minOf { it.y }; val maxY = rotated.maxOf { it.y }
            val area = (maxX - minX) * (maxY - minY)
            if (area < bestArea) {
                bestArea = area
                val rect = listOf(Point(minX, minY), Point(maxX, minY), Point(maxX, maxY), Point(minX, maxY))
                bestRect = rect.map { Point(it.x * ca + it.y * sa, -it.x * sa + it.y * ca) }
            }
        }
        return bestRect?.map { Point(it.x.coerceIn(0.0, imgW.toDouble()), it.y.coerceIn(0.0, imgH.toDouble())) }
    }

    private fun convexHull(pts: List<Point>): List<Point> {
        val sorted = pts.distinctBy { it.x to it.y }.sortedWith(compareBy({ it.x }, { it.y }))
        if (sorted.size <= 3) return sorted
        fun cross(o: Point, a: Point, b: Point) = (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)
        val lower = mutableListOf<Point>()
        for (p in sorted) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower.last(), p) <= 0) lower.removeAt(lower.lastIndex)
            lower += p
        }
        val upper = mutableListOf<Point>()
        for (p in sorted.reversed()) {
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper.last(), p) <= 0) upper.removeAt(upper.lastIndex)
            upper += p
        }
        return lower.dropLast(1) + upper.dropLast(1)
    }

    // ── Corner ordering ────────────────────────────────────────────────────────

    /**
     * Sorts 4 corners into [TL, TR, BR, BL] clockwise order by atan2 from centroid.
     * In screen coordinates (y↓), atan2 sort gives: TL (-135°), TR (~-45°), BR (~45°), BL (~135°).
     */
    private fun orderCornersClockwise(pts: List<Point>): Array<Point>? {
        if (pts.size != 4) return null
        val cx = pts.sumOf { it.x } / 4
        val cy = pts.sumOf { it.y } / 4
        val sorted = pts.sortedBy { atan2(it.y - cy, it.x - cx) }
        return arrayOf(sorted[0], sorted[1], sorted[2], sorted[3])
    }

    // ── Corner expansion ──────────────────────────────────────────────────────

    /** Moves each corner [expandPx] pixels away from the quad's centroid. */
    private fun expandCorners(corners: List<Point>, expandPx: Double): List<Point> {
        val cx = corners.sumOf { it.x } / corners.size
        val cy = corners.sumOf { it.y } / corners.size
        return corners.map { pt ->
            val dx = pt.x - cx; val dy = pt.y - cy
            val dist = hypot(dx, dy)
            if (dist < 1e-6) pt else Point(pt.x + dx / dist * expandPx, pt.y + dy / dist * expandPx)
        }
    }

    // ── Angle math helpers ─────────────────────────────────────────────────────

    private fun normalizeAngle(a: Double): Double {
        var x = a
        while (x <= -PI) x += 2 * PI
        while (x > PI)  x -= 2 * PI
        return x
    }

    private fun angleDiff(a: Double, b: Double) = abs(normalizeAngle(a - b))

    private fun angleMean(a: Double, b: Double) = atan2(sin(a) + sin(b), cos(a) + cos(b))
}
