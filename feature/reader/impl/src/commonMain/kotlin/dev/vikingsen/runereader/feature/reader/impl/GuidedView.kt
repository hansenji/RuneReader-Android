package dev.vikingsen.runereader.feature.reader.impl

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import coil3.Image
import dev.vikingsen.runereader.core.model.PageSource
import dev.vikingsen.runereader.core.panels.ClassicalPanelDetector
import dev.vikingsen.runereader.core.panels.NormalizedRect
import dev.vikingsen.runereader.core.panels.PanelDetector
import dev.vikingsen.runereader.core.panels.PanelImage
import dev.vikingsen.runereader.core.panels.PanelLayout
import dev.vikingsen.runereader.core.panels.PanelReadingDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min

private const val PANEL_IMAGE_MAX_WIDTH = 560
private const val MAX_CACHED_PAGES = 32
private const val PANEL_PADDING_RATIO = 0.04f

/** Identifies one decoded page image: the same source with auto-crop on or off decodes differently. */
internal data class GuidedPageKey(
    val source: PageSource,
    val autoCropMargins: Boolean,
    val isRtl: Boolean,
)

/** A page's detected panels, plus the size of the image they were detected on. */
internal data class GuidedPage(
    val panels: List<NormalizedRect>,
    val imageWidth: Int,
    val imageHeight: Int,
) {
    /** The last step shows the whole page; every step before it is one panel. */
    val overviewStep: Int get() = panels.size
}

/**
 * Guided panel view state shared by the paged reader and the key handler.
 *
 * Each page is a run of steps: one per panel, then a full-page overview. [next] and [previous]
 * move within the current page and return false when the caller should turn the page instead.
 * Turning back lands on the previous page's last panel.
 */
@Stable
internal class GuidedViewState(
    private val detector: PanelDetector = ClassicalPanelDetector(),
) {
    private val pages = mutableStateMapOf<GuidedPageKey, GuidedPage>()
    private val insertionOrder = ArrayDeque<GuidedPageKey>()
    private var enterAtEnd = false

    var currentKey by mutableStateOf<GuidedPageKey?>(null)
        private set

    var step by mutableIntStateOf(0)
        private set

    /** True after a manual pinch or double-tap: guided zoom waits until the next step. */
    var isPaused by mutableStateOf(false)
        private set

    fun pageFor(key: GuidedPageKey?): GuidedPage? = key?.let { pages[it] }

    fun hasPage(key: GuidedPageKey): Boolean = key in pages

    fun pause() {
        isPaused = true
    }

    /** Detects panels on a decoded page image, off the main thread, once per [key]. */
    suspend fun detect(key: GuidedPageKey, image: Image) {
        if (key in pages) return
        val page = withContext(Dispatchers.Default) {
            val panelImage = readPanelImage(image, PANEL_IMAGE_MAX_WIDTH) ?: return@withContext null
            val direction = if (key.isRtl) PanelReadingDirection.RTL else PanelReadingDirection.LTR
            val layout = detector.detect(panelImage, direction)
            GuidedPage(
                panels = (layout as? PanelLayout.Regions)?.regions?.map { it.rect }.orEmpty(),
                imageWidth = image.width,
                imageHeight = image.height,
            )
        } ?: GuidedPage(emptyList(), image.width, image.height)
        putPage(key, page)
    }

    internal fun putPage(key: GuidedPageKey, page: GuidedPage) {
        if (key in pages) return
        pages[key] = page
        insertionOrder.addLast(key)
        while (insertionOrder.size > MAX_CACHED_PAGES) {
            val evicted = insertionOrder.removeFirst()
            if (evicted != currentKey) pages.remove(evicted) else insertionOrder.addLast(evicted)
        }
        if (key == currentKey) applyEntryStep(page)
    }

    fun onPageSettled(key: GuidedPageKey) {
        if (key == currentKey) return
        currentKey = key
        isPaused = false
        step = 0
        pages[key]?.let(::applyEntryStep)
    }

    fun next(): Boolean {
        val page = pageFor(currentKey) ?: return false
        isPaused = false
        if (step < page.overviewStep) {
            step++
            return true
        }
        return false
    }

    fun previous(): Boolean {
        val page = pageFor(currentKey)
        isPaused = false
        if (page != null && step > 0) {
            step--
            return true
        }
        enterAtEnd = true
        return false
    }

    private fun applyEntryStep(page: GuidedPage) {
        step = if (enterAtEnd) (page.panels.size - 1).coerceAtLeast(0) else 0
        enterAtEnd = false
    }
}

internal data class GuidedTransform(val scale: Float, val offset: Offset) {
    companion object {
        val Identity = GuidedTransform(1f, Offset.Zero)
    }
}

/**
 * Where [panel] sits on screen at scale 1, for an image of [imageWidth] x [imageHeight] drawn with
 * `ContentScale.Fit` and centred in [container].
 */
internal fun panelScreenRect(
    panel: NormalizedRect,
    imageWidth: Int,
    imageHeight: Int,
    container: IntSize,
): Rect {
    val fit = min(container.width / imageWidth.toFloat(), container.height / imageHeight.toFloat())
    val drawnWidth = imageWidth * fit
    val drawnHeight = imageHeight * fit
    val left = (container.width - drawnWidth) / 2f
    val top = (container.height - drawnHeight) / 2f
    return Rect(
        left = left + panel.left * drawnWidth,
        top = top + panel.top * drawnHeight,
        right = left + panel.right * drawnWidth,
        bottom = top + panel.bottom * drawnHeight,
    )
}

/**
 * The `graphicsLayer` scale and translation (scaling about the container centre) that fit [panel],
 * with a little padding, centred in [container].
 */
internal fun guidedTransformFor(
    panel: NormalizedRect,
    imageWidth: Int,
    imageHeight: Int,
    container: IntSize,
    maxScale: Float,
): GuidedTransform {
    if (imageWidth <= 0 || imageHeight <= 0 || container.width <= 0 || container.height <= 0) {
        return GuidedTransform.Identity
    }
    val rect = panelScreenRect(panel, imageWidth, imageHeight, container)
    val padX = rect.width * PANEL_PADDING_RATIO
    val padY = rect.height * PANEL_PADDING_RATIO
    val paddedWidth = rect.width + padX * 2f
    val paddedHeight = rect.height + padY * 2f
    val scale = min(container.width / paddedWidth, container.height / paddedHeight).coerceIn(1f, maxScale)
    val center = Offset(container.width / 2f, container.height / 2f)
    val raw = (center - rect.center) * scale
    val maxX = (container.width * (scale - 1f) / 2f).coerceAtLeast(0f)
    val maxY = (container.height * (scale - 1f) / 2f).coerceAtLeast(0f)
    return GuidedTransform(
        scale = scale,
        offset = Offset(raw.x.coerceIn(-maxX, maxX), raw.y.coerceIn(-maxY, maxY)),
    )
}

/** Maps a scale-1 screen rect through a `graphicsLayer` scale (about the centre) and translation. */
internal fun Rect.transformed(scale: Float, offset: Offset, container: IntSize): Rect {
    val cx = container.width / 2f
    val cy = container.height / 2f
    return Rect(
        left = cx + (left - cx) * scale + offset.x,
        top = cy + (top - cy) * scale + offset.y,
        right = cx + (right - cx) * scale + offset.x,
        bottom = cy + (bottom - cy) * scale + offset.y,
    )
}

/** Reads [image] as ARGB pixels, downscaled to at most [maxWidth] wide, or null if unreadable. */
internal expect fun readPanelImage(image: Image, maxWidth: Int): PanelImage?
