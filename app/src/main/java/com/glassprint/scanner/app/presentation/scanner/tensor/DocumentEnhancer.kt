package com.glassprint.scanner.app.presentation.scanner.tensor

import android.graphics.Bitmap
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * Post-capture document enhancement.
 *
 * Pipeline:
 *   1. Perspective-warped RGBA Mat
 *   2. RGBA → BGR → Lab colour space
 *   3. CLAHE on L channel only — restores contrast lost to uneven lighting
 *      without altering hue (works for colour docs, CNIC cards, passports)
 *   4. Lab → BGR → RGBA
 *   5. Unsharp mask — sharpens text edges for readability
 *   6. Return enhanced RGBA Mat / Bitmap (full colour, no B&W conversion)
 *
 * CLAHE instance is created once and reused across captures.
 * NOT thread-safe — must be called on the same (analysis) executor thread.
 */
object DocumentEnhancer {

    // Created lazily on first use; reused for every subsequent capture
    private val clahe by lazy { Imgproc.createCLAHE(2.5, Size(8.0, 8.0)) }

    // ── public API ────────────────────────────────────────────────────────────

    /** Bitmap convenience wrapper. Caller is responsible for recycling the input. */
    fun enhance(bitmap: Bitmap): Bitmap {
        val src = Mat()
        Utils.bitmapToMat(bitmap, src)
        val enhanced = enhanceMat(src)
        src.release()

        val out = Bitmap.createBitmap(enhanced.cols(), enhanced.rows(), Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(enhanced, out)
        enhanced.release()
        return out
    }

    /**
     * Mat pipeline variant — use this when chaining with [PerspectiveTransformer.warpMat]
     * to avoid an extra Bitmap↔Mat round-trip.
     * Caller must release the returned Mat.
     */
    fun enhanceMat(rgba: Mat): Mat {
        // 1. RGBA → BGR → Lab
        val bgr = Mat()
        Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)
        val lab = Mat()
        Imgproc.cvtColor(bgr, lab, Imgproc.COLOR_BGR2Lab)
        bgr.release()

        // 2. CLAHE on L channel — equalises luminance, leaves colour channels unchanged
        val channels = ArrayList<Mat>()
        Core.split(lab, channels)
        clahe.apply(channels[0], channels[0])
        Core.merge(channels, lab)
        channels.forEach { it.release() }

        // 3. Lab → BGR → RGBA
        val bgrOut  = Mat()
        Imgproc.cvtColor(lab, bgrOut, Imgproc.COLOR_Lab2BGR)
        lab.release()
        val rgbaOut = Mat()
        Imgproc.cvtColor(bgrOut, rgbaOut, Imgproc.COLOR_BGR2RGBA)
        bgrOut.release()

        // 4. Unsharp mask: output = 1.5 × original − 0.5 × blurred
        //    σ = 3.0 gives a natural sharpening radius for document text
        val blurred   = Mat()
        Imgproc.GaussianBlur(rgbaOut, blurred, Size(0.0, 0.0), 3.0)
        val sharpened = Mat()
        Core.addWeighted(rgbaOut, 1.5, blurred, -0.5, 0.0, sharpened)
        rgbaOut.release()
        blurred.release()

        return sharpened
    }
}
