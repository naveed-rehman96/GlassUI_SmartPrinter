package com.glassprint.scanner.app.presentation.scanner.tensor

import android.graphics.Bitmap
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.sqrt

/**
 * Applies a perspective warp to produce a flat, top-down document view.
 *
 * Expects corners in [TL, TR, BR, BL] order (as returned by [DocumentDetector]).
 * Output dimensions are derived from the maximum edge length of the input quad,
 * so the result approximately matches the real-world document aspect ratio.
 */
object PerspectiveTransformer {

    // ── public API ────────────────────────────────────────────────────────────

    /** Convenience: Bitmap → Bitmap. Caller is responsible for recycling the input. */
    fun transform(bitmap: Bitmap, corners: Array<Point>): Bitmap {
        val src = Mat()
        Utils.bitmapToMat(bitmap, src)
        val warped = warpMat(src, corners)
        src.release()

        val out = Bitmap.createBitmap(warped.cols(), warped.rows(), Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(warped, out)
        warped.release()
        return out
    }

    /**
     * Mat → Mat pipeline variant — avoids a double Bitmap↔Mat round-trip when
     * [DocumentEnhancer.enhanceMat] is applied immediately after.
     * Caller must release the returned Mat.
     */
    fun warpMat(src: Mat, corners: Array<Point>): Mat {
        val tl = corners[0]; val tr = corners[1]
        val br = corners[2]; val bl = corners[3]

        // Output size: max of top/bottom widths and left/right heights
        val outW = maxOf(dist(tl, tr), dist(bl, br)).toInt().coerceAtLeast(1)
        val outH = maxOf(dist(tl, bl), dist(tr, br)).toInt().coerceAtLeast(1)

        val srcPts = MatOfPoint2f(tl, tr, br, bl)
        val dstPts = MatOfPoint2f(
            Point(0.0,            0.0),
            Point(outW - 1.0,     0.0),
            Point(outW - 1.0, outH - 1.0),
            Point(0.0,        outH - 1.0)
        )

        val M      = OpenCvCompat.getPerspectiveTransform(srcPts, dstPts)
        val warped = Mat()
        Imgproc.warpPerspective(src, warped, M, Size(outW.toDouble(), outH.toDouble()))

        M.release(); srcPts.release(); dstPts.release()
        return warped
    }

    // ── helper ────────────────────────────────────────────────────────────────

    private fun dist(a: Point, b: Point): Double {
        val dx = a.x - b.x; val dy = a.y - b.y
        return sqrt(dx * dx + dy * dy)
    }
}
