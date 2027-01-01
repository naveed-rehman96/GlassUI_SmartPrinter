package com.glassprint.scanner.app.presentation.scanner.model

import org.opencv.core.Point

/**
 * Immutable result of a single document-detection pass.
 *
 * [corners]             – 4 points in [TL, TR, BR, BL] order, original bitmap coordinates.
 * [confidence]          – weighted score 0.0 (no document) … 1.0 (perfect rectangle, well-centred).
 * [areaScore]           – how usefully the document fills the frame.
 * [rectangularityScore] – quad area / bounding-rect area (1.0 = perfect rectangle).
 * [angleScore]          – average angular closeness of all 4 corners to 90°.
 * [centerScore]         – how close the quad centroid is to the image centre.
 */
data class DetectionResult(
    val corners: Array<Point>,
    val confidence: Float,
    val areaScore: Float           = 0f,
    val rectangularityScore: Float = 0f,
    val angleScore: Float          = 0f,
    val centerScore: Float         = 0f
) {
    // Array-aware equality/hashCode (required by data class with Array field)
    override fun equals(other: Any?) =
        other is DetectionResult &&
        corners.contentEquals(other.corners) &&
        confidence == other.confidence

    override fun hashCode() = 31 * corners.contentHashCode() + confidence.hashCode()
}