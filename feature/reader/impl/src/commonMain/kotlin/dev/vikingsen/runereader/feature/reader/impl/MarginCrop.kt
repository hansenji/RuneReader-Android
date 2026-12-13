package dev.vikingsen.runereader.feature.reader.impl

import coil3.Extras
import coil3.Image
import coil3.intercept.Interceptor
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.SuccessResult
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

internal data class CropBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/**
 * Pure-Kotlin border detector for automatic margin / whitespace cropping on comic, manga,
 * and PDF pages. Samples pixels inward from all four edges and trims uniform border margins
 * (white, off-white, black, or solid-color margins) while preserving safety padding.
 */
internal object MarginCropDetector {
    private const val MIN_DIMENSION = 64
    private const val COLOR_TOLERANCE = 26
    private const val MAX_NON_BORDER_RATIO = 0.015f
    private const val MIN_CROP_RATIO = 0.02f
    private const val MIN_REMAINING_RATIO = 0.40f
    private const val SAFETY_PADDING_RATIO = 0.008f
    private const val MAX_SAMPLES_PER_LINE = 120

    fun detectBounds(
        width: Int,
        height: Int,
        pixelAt: (x: Int, y: Int) -> Int,
    ): CropBounds? {
        if (width < MIN_DIMENSION || height < MIN_DIMENSION) return null

        val refColor = detectBorderColor(width, height, pixelAt) ?: return null

        val xStep = max(1, width / MAX_SAMPLES_PER_LINE)
        val yStep = max(1, height / MAX_SAMPLES_PER_LINE)

        var top = 0
        while (top < height && isBorderRow(top, width, xStep, refColor, pixelAt)) {
            top++
        }

        var bottom = height
        while (bottom > top && isBorderRow(bottom - 1, width, xStep, refColor, pixelAt)) {
            bottom--
        }

        var left = 0
        while (left < width && isBorderCol(left, top, bottom, yStep, refColor, pixelAt)) {
            left++
        }

        var right = width
        while (right > left && isBorderCol(right - 1, top, bottom, yStep, refColor, pixelAt)) {
            right--
        }

        // Apply small safety padding so panel borders / bubbles aren't clipped too tightly.
        val padX = max(2, (width * SAFETY_PADDING_RATIO).toInt())
        val padY = max(2, (height * SAFETY_PADDING_RATIO).toInt())
        val paddedLeft = max(0, left - padX)
        val paddedTop = max(0, top - padY)
        val paddedRight = min(width, right + padX)
        val paddedBottom = min(height, bottom + padY)

        val cropW = paddedRight - paddedLeft
        val cropH = paddedBottom - paddedTop

        // Guard against over-cropping blank or minimalist pages.
        if (cropW < (width * MIN_REMAINING_RATIO).toInt() ||
            cropH < (height * MIN_REMAINING_RATIO).toInt()
        ) {
            return null
        }

        // Skip negligible crops to avoid unnecessary bitmap allocations.
        val trimmedXRatio = (width - cropW).toFloat() / width.toFloat()
        val trimmedYRatio = (height - cropH).toFloat() / height.toFloat()
        if (trimmedXRatio < MIN_CROP_RATIO && trimmedYRatio < MIN_CROP_RATIO) {
            return null
        }

        return CropBounds(
            left = paddedLeft,
            top = paddedTop,
            right = paddedRight,
            bottom = paddedBottom,
        )
    }

    private fun detectBorderColor(
        width: Int,
        height: Int,
        pixelAt: (x: Int, y: Int) -> Int,
    ): Int? {
        val insetX = min(4, width / 16)
        val insetY = min(4, height / 16)
        val samples = intArrayOf(
            pixelAt(insetX, insetY),
            pixelAt(width - 1 - insetX, insetY),
            pixelAt(insetX, height - 1 - insetY),
            pixelAt(width - 1 - insetX, height - 1 - insetY),
            pixelAt(width / 2, insetY),
            pixelAt(width / 2, height - 1 - insetY),
            pixelAt(insetX, height / 2),
            pixelAt(width - 1 - insetX, height / 2),
        )

        // Pick a reference color that at least 4 of the 8 edge samples agree on.
        for (candidate in samples) {
            var matches = 0
            for (other in samples) {
                if (colorsMatch(candidate, other)) {
                    matches++
                }
            }
            if (matches >= 4) {
                return candidate
            }
        }
        return null
    }

    private fun isBorderRow(
        y: Int,
        width: Int,
        xStep: Int,
        refColor: Int,
        pixelAt: (x: Int, y: Int) -> Int,
    ): Boolean {
        var total = 0
        var nonBorder = 0
        var x = 0
        while (x < width) {
            total++
            if (!colorsMatch(pixelAt(x, y), refColor)) {
                nonBorder++
            }
            x += xStep
        }
        return total > 0 && (nonBorder.toFloat() / total.toFloat()) <= MAX_NON_BORDER_RATIO
    }

    private fun isBorderCol(
        x: Int,
        top: Int,
        bottom: Int,
        yStep: Int,
        refColor: Int,
        pixelAt: (x: Int, y: Int) -> Int,
    ): Boolean {
        var total = 0
        var nonBorder = 0
        var y = top
        while (y < bottom) {
            total++
            if (!colorsMatch(pixelAt(x, y), refColor)) {
                nonBorder++
            }
            y += yStep
        }
        return total > 0 && (nonBorder.toFloat() / total.toFloat()) <= MAX_NON_BORDER_RATIO
    }

    private fun colorsMatch(argbA: Int, argbB: Int): Boolean {
        val rA = (argbA ushr 16) and 0xFF
        val gA = (argbA ushr 8) and 0xFF
        val bA = argbA and 0xFF
        val rB = (argbB ushr 16) and 0xFF
        val gB = (argbB ushr 8) and 0xFF
        val bB = argbB and 0xFF
        return abs(rA - rB) <= COLOR_TOLERANCE &&
            abs(gA - gB) <= COLOR_TOLERANCE &&
            abs(bA - bB) <= COLOR_TOLERANCE
    }
}

public val AutoCropMarginsKey: Extras.Key<Boolean> = Extras.Key(default = false)

public object MarginCropInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val result = chain.proceed()
        if (result !is SuccessResult) return result
        if (chain.request.extras[AutoCropMarginsKey] != true) return result
        val cropped = cropCoilImageMargins(result.image)
        return if (cropped === result.image) result else result.copy(image = cropped)
    }
}

internal expect fun cropCoilImageMargins(image: Image): Image

internal expect fun ImageRequest.Builder.configureAutoCropMargins(enabled: Boolean): ImageRequest.Builder
