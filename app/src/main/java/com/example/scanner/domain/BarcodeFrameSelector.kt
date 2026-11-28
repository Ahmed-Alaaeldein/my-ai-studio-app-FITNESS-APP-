package com.example.scanner.domain

import com.example.customfoods.domain.BarcodeCheckDigitValidator
import com.example.customfoods.domain.ScannedBarcodeFormat

/**
 * Pure-Kotlin representation of a barcode detected in a single camera analysis frame.
 *
 * [centerX] and [centerY] are the bounding-box centre coordinates in the **upright (post-rotation)**
 * image coordinate space (which matches ML Kit's `Barcode.boundingBox` when `InputImage` is created
 * with `imageProxy.imageInfo.rotationDegrees`), or `null` if no bounding box was reported.
 */
data class BarcodeCandidate(
    val rawValue: String?,
    val format: ScannedBarcodeFormat?,
    val centerX: Float? = null,
    val centerY: Float? = null
)

/**
 * Dimensions of a camera frame after applying its clockwise sensor rotation (`0`, `90`, `180`, `270`).
 */
data class RotatedImageDimensions(
    val width: Int,
    val height: Int
)

/**
 * Winning barcode selected from a single frame along with its check-digit-validated normalized value.
 */
data class SelectedBarcode(
    val rawValue: String,
    val normalizedValue: String,
    val format: ScannedBarcodeFormat
)

/**
 * Pure per-frame barcode candidate selector (zero ML Kit or Android framework imports).
 *
 * Selection rules (in strict precedence order):
 * 1. Drop candidates with null/unsupported format or blank raw value.
 * 2. Drop EAN-13 / EAN-8 / UPC-A / UPC-E candidates failing check-digit validation, reusing
 *    [BarcodeCheckDigitValidator.validateScanned] without duplicating check-digit logic.
 * 3. Any valid linear retail barcode (EAN-13, EAN-8, UPC-A, UPC-E) beats a QR code.
 * 4. Among equal-priority valid candidates, pick the one whose bounding-box centre is closest to
 *    the upright (post-rotation) image centre; candidates with a null bounding-box centre lose to
 *    candidates with a known centre.
 * 5. Exact ties preserve stable input order (earliest index wins).
 */
object BarcodeFrameSelector {

    /**
     * Converts raw (unrotated sensor buffer) image dimensions and clockwise [rotationDegrees]
     * into upright (post-rotation) image dimensions matching ML Kit's `Barcode.boundingBox` space.
     */
    fun rotatedImageDimensions(
        rawWidth: Int,
        rawHeight: Int,
        rotationDegrees: Int
    ): RotatedImageDimensions {
        val normalizedRotation = ((rotationDegrees % 360) + 360) % 360
        return if (normalizedRotation == 90 || normalizedRotation == 270) {
            RotatedImageDimensions(width = rawHeight, height = rawWidth)
        } else {
            RotatedImageDimensions(width = rawWidth, height = rawHeight)
        }
    }

    /**
     * Selects the best valid barcode candidate from a single frame, or returns `null` if none pass
     * format and check-digit filtering.
     */
    fun selectBest(
        candidates: List<BarcodeCandidate>,
        rotatedImageWidth: Int,
        rotatedImageHeight: Int
    ): SelectedBarcode? {
        if (candidates.isEmpty()) return null

        val hasImageBounds = rotatedImageWidth > 0 && rotatedImageHeight > 0
        val imageCenterX = rotatedImageWidth / 2.0
        val imageCenterY = rotatedImageHeight / 2.0

        var bestSelected: SelectedBarcode? = null
        var bestIsLinear = false
        var bestDistanceSq = Double.POSITIVE_INFINITY
        var bestIndex = Int.MAX_VALUE

        for (index in candidates.indices) {
            val candidate = candidates[index]
            val format = candidate.format ?: continue
            val rawValue = candidate.rawValue
            if (rawValue.isNullOrBlank()) continue

            val normalized = BarcodeCheckDigitValidator.validateScanned(rawValue, format) ?: continue
            val isLinear = format != ScannedBarcodeFormat.QR_CODE
            val distanceSq = computeCenterDistanceSq(
                centerX = candidate.centerX,
                centerY = candidate.centerY,
                imageCenterX = imageCenterX,
                imageCenterY = imageCenterY,
                hasImageBounds = hasImageBounds
            )

            val shouldReplace = when {
                bestSelected == null -> true
                isLinear != bestIsLinear -> isLinear
                distanceSq != bestDistanceSq -> distanceSq < bestDistanceSq
                else -> index < bestIndex
            }

            if (shouldReplace) {
                bestSelected = SelectedBarcode(
                    rawValue = rawValue,
                    normalizedValue = normalized,
                    format = format
                )
                bestIsLinear = isLinear
                bestDistanceSq = distanceSq
                bestIndex = index
            }
        }

        return bestSelected
    }

    private fun computeCenterDistanceSq(
        centerX: Float?,
        centerY: Float?,
        imageCenterX: Double,
        imageCenterY: Double,
        hasImageBounds: Boolean
    ): Double {
        if (centerX == null || centerY == null || !centerX.isFinite() || !centerY.isFinite()) {
            return Double.POSITIVE_INFINITY
        }
        if (!hasImageBounds) {
            return 0.0
        }
        val dx = centerX.toDouble() - imageCenterX
        val dy = centerY.toDouble() - imageCenterY
        return dx * dx + dy * dy
    }
}
