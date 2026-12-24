package dev.vikingsen.runereader.core.panels

/** A rectangle in page-relative coordinates, each edge in `0f..1f`. */
data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val area: Float get() = width * height
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

enum class RegionKind { PANEL, BUBBLE }

data class DetectedRegion(
    val rect: NormalizedRect,
    val kind: RegionKind,
    val confidence: Float,
)

/** The order panels are read in within a row. */
enum class PanelReadingDirection { LTR, RTL }

sealed interface PanelLayout {
    /** Regions in reading order. Always holds at least two regions. */
    data class Regions(val regions: List<DetectedRegion>) : PanelLayout

    /** No usable layout (splash page, borderless art, low confidence): show the whole page. */
    data object FullPage : PanelLayout
}

/** Decoded page pixels in ARGB_8888, row-major. */
class PanelImage(
    val width: Int,
    val height: Int,
    val pixels: IntArray,
) {
    init {
        require(pixels.size == width * height) { "pixels.size must equal width * height" }
    }

    fun pixelAt(x: Int, y: Int): Int = pixels[y * width + x]
}

/**
 * Finds the panels of a comic or manga page. Implementations are synchronous and CPU-bound:
 * callers run them off the main thread.
 */
fun interface PanelDetector {
    fun detect(image: PanelImage, direction: PanelReadingDirection): PanelLayout
}
