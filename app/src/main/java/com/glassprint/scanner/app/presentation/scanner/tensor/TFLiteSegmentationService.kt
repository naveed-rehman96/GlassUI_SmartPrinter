package com.glassprint.scanner.app.presentation.scanner.tensor

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

class TFLiteSegmentationService {

    @Volatile var isReady = false
        private set

    private var interpreter: Interpreter? = null

    companion object {
        private const val MODEL_FILE = "fairscan-segmentation-model.tflite"
        private const val TAG = "TFLiteSeg"
    }

    // ── Lifecycle ──────────────────────────────────────────────────────────────

    fun initialize(context: Context) {
        try {
            val fd = context.assets.openFd(MODEL_FILE)
            val buffer = FileInputStream(fd.fileDescriptor).channel.map(
                FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength
            )
            val options = Interpreter.Options().apply { numThreads = 2 }
            interpreter = Interpreter(buffer, options)
            isReady = true
            Log.i(TAG, "Segmentation model loaded (output: ${interpreter!!.getOutputTensor(0).shape().toList()})")
        } catch (e: Exception) {
            Log.w(TAG, "Model load failed (OpenCV fallback will be used): ${e.message}")
        }
    }

    fun close() {
        interpreter?.close()
        interpreter = null
        isReady = false
    }

    // ── Inference ──────────────────────────────────────────────────────────────

    /**
     * Runs segmentation on [bitmap] and returns a probability mask.
     * Returns null if the model is not ready or inference throws.
     *
     * Model contract (FairScan architecture):
     *  • Input:  [1, H, W, 3]  normalized to [-1, 1]
     *  • Output: [1, H, W, 1]  probabilities [0, 1]
     */
    fun runSegmentation(bitmap: Bitmap): SegmentationMask? {
        val interp = interpreter ?: return null
        return try {
            val outShape = interp.getOutputTensor(0).shape()  // [1, H, W, 1]
            val outH = outShape[1]; val outW = outShape[2]

            // Resize bitmap to model input size, then normalize pixels to [-1, 1].
            // Equivalent to TFLite support library's ResizeOp + NormalizeOp(127.5, 127.5),
            // but with no dependency on tensorflow-lite-support.
            val scaled = Bitmap.createScaledBitmap(bitmap, outW, outH, true)
            val inputBuf = ByteBuffer.allocateDirect(4 * outH * outW * 3)
                .order(ByteOrder.nativeOrder())
            val pixels = IntArray(outW * outH)
            scaled.getPixels(pixels, 0, outW, 0, 0, outW, outH)
            if (scaled !== bitmap) scaled.recycle()
            for (px in pixels) {
                inputBuf.putFloat(((px shr 16 and 0xFF) - 127.5f) / 127.5f)  // R
                inputBuf.putFloat(((px shr  8 and 0xFF) - 127.5f) / 127.5f)  // G
                inputBuf.putFloat(((px        and 0xFF) - 127.5f) / 127.5f)  // B
            }

            val outBuf = ByteBuffer.allocateDirect(4 * outH * outW)
                .order(ByteOrder.nativeOrder())
            interp.run(inputBuf, outBuf)

            outBuf.rewind()
            val probmap = FloatArray(outW * outH)
            outBuf.asFloatBuffer()[probmap]
            for (i in probmap.indices) probmap[i] = probmap[i].coerceIn(0f, 1f)

            SegmentationMask(probmap, outW, outH)
        } catch (e: Exception) {
            Log.w(TAG, "Inference error: ${e.message}")
            null
        }
    }

    // ── Result type ────────────────────────────────────────────────────────────

    /**
     * Row-major (y * width + x) float probability map from the TFLite model.
     * Values are in [0, 1]: 1.0 = definitely document, 0.0 = background.
     */
    data class SegmentationMask(
        val probmap: FloatArray,
        val width: Int,
        val height: Int
    ) {
        /** Binary Mat (CV_8UC1, values 0 or 255) for OpenCV contour finding. */
        fun toMat(): Mat {
            val mat = Mat(height, width, CvType.CV_8UC1)
            val data = ByteArray(width * height)
            for (i in probmap.indices) {
                data[i] = if (probmap[i] >= 0.5f) 255.toByte() else 0.toByte()
            }
            mat.put(0, 0, data)
            return mat
        }

        /** Mean probability in an axis-aligned bounding box (mask coordinates). */
        fun meanProbInBBox(x0: Int, y0: Int, x1: Int, y1: Int): Float {
            var sum = 0f; var n = 0
            val xLo = x0.coerceAtLeast(0); val xHi = x1.coerceAtMost(width - 1)
            val yLo = y0.coerceAtLeast(0); val yHi = y1.coerceAtMost(height - 1)
            for (y in yLo..yHi) for (x in xLo..xHi) {
                sum += probmap[y * width + x]; n++
            }
            return if (n > 0) sum / n else 0f
        }

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is SegmentationMask) return false
            return width == other.width && height == other.height &&
                probmap.contentEquals(other.probmap)
        }

        override fun hashCode(): Int = 31 * (31 * probmap.contentHashCode() + width) + height
    }
}
