package dev.vikingsen.runereader.core.panels

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin panel detector for gridded comic and manga pages.
 *
 * The page is downscaled to a working grid and split into background (gutter colour) and
 * content cells. A recursive XY-cut splits the page along full-length gutters, which also
 * yields reading order (rows top to bottom, columns per [PanelReadingDirection]). When the
 * XY-cut finds no split (slanted gutters, irregular layouts), connected content components
 * are used instead. Anything that does not look like a confident panel layout falls back to
 * [PanelLayout.FullPage].
 */
class ClassicalPanelDetector : PanelDetector {

    override fun detect(image: PanelImage, direction: PanelReadingDirection): PanelLayout {
        if (image.width < MIN_DIMENSION || image.height < MIN_DIMENSION) return PanelLayout.FullPage
        val mask = BackgroundMask.build(image) ?: return PanelLayout.FullPage
        val content = mask.trim(Box(0, 0, mask.width, mask.height)) ?: return PanelLayout.FullPage
        // Mostly blank pages (a lone logo or caption) are not panel layouts.
        if (content.area < mask.width * mask.height * MIN_CONTENT_RATIO) return PanelLayout.FullPage

        val cuts = mutableListOf<Box>()
        xyCut(mask, content, direction, depth = 0, out = cuts)
        val xyPanels = filterPanels(mask, cuts, content, MIN_PANEL_AREA_RATIO)
        if (xyPanels.size >= 2) {
            return evaluate(xyPanels, content, mask, XY_CUT_CONFIDENCE)
        }

        // Components are the less reliable path: demand bigger, barely overlapping regions.
        val components = filterPanels(mask, connectedComponents(mask, content), content, MIN_COMPONENT_AREA_RATIO)
        if (hasOverlap(components, MAX_COMPONENT_OVERLAP_RATIO)) return PanelLayout.FullPage
        return evaluate(orderByRows(components, direction), content, mask, COMPONENT_CONFIDENCE)
    }

    private fun xyCut(
        mask: BackgroundMask,
        region: Box,
        direction: PanelReadingDirection,
        depth: Int,
        out: MutableList<Box>,
    ) {
        val trimmed = mask.trim(region) ?: return
        if (depth >= MAX_DEPTH) {
            out += trimmed
            return
        }
        val minGutterY = max(MIN_GUTTER_PX, (mask.height * MIN_GUTTER_RATIO).toInt())
        val rows = splitAlongGutters(trimmed.top, trimmed.bottom, minGutterY) { y ->
            mask.isGutterRow(y, trimmed.left, trimmed.right)
        }
        if (rows.size > 1) {
            rows.forEach { (top, bottom) ->
                xyCut(mask, Box(trimmed.left, top, trimmed.right, bottom), direction, depth + 1, out)
            }
            return
        }
        val minGutterX = max(MIN_GUTTER_PX, (mask.width * MIN_GUTTER_RATIO).toInt())
        val cols = splitAlongGutters(trimmed.left, trimmed.right, minGutterX) { x ->
            mask.isGutterCol(x, trimmed.top, trimmed.bottom)
        }
        if (cols.size > 1) {
            val ordered = if (direction == PanelReadingDirection.RTL) cols.asReversed() else cols
            ordered.forEach { (left, right) ->
                xyCut(mask, Box(left, trimmed.top, right, trimmed.bottom), direction, depth + 1, out)
            }
            return
        }
        out += trimmed
    }

    /** Splits `[start, end)` at every run of gutter lines at least [minGutter] long. */
    private inline fun splitAlongGutters(
        start: Int,
        end: Int,
        minGutter: Int,
        isGutter: (Int) -> Boolean,
    ): List<Pair<Int, Int>> {
        val pieces = mutableListOf<Pair<Int, Int>>()
        var pieceStart = start
        var i = start
        while (i < end) {
            if (!isGutter(i)) {
                i++
                continue
            }
            var runEnd = i
            while (runEnd < end && isGutter(runEnd)) runEnd++
            if (runEnd - i >= minGutter && i > pieceStart) {
                pieces += pieceStart to i
                pieceStart = runEnd
            }
            i = runEnd
        }
        if (pieceStart < end) pieces += pieceStart to end
        return pieces
    }

    private fun connectedComponents(mask: BackgroundMask, content: Box): List<Box> {
        val w = mask.width
        val visited = BooleanArray(w * mask.height)
        val queue = IntArray(w * mask.height)
        val boxes = mutableListOf<Box>()
        for (y in content.top until content.bottom) {
            for (x in content.left until content.right) {
                val start = y * w + x
                if (visited[start] || mask.isBackground(x, y)) continue
                var minX = x
                var maxX = x
                var minY = y
                var maxY = y
                var head = 0
                var tail = 0
                queue[tail++] = start
                visited[start] = true
                while (head < tail) {
                    val index = queue[head++]
                    val cx = index % w
                    val cy = index / w
                    minX = min(minX, cx)
                    maxX = max(maxX, cx)
                    minY = min(minY, cy)
                    maxY = max(maxY, cy)
                    if (cx > content.left) tail = visit(mask, visited, queue, tail, cx - 1, cy)
                    if (cx < content.right - 1) tail = visit(mask, visited, queue, tail, cx + 1, cy)
                    if (cy > content.top) tail = visit(mask, visited, queue, tail, cx, cy - 1)
                    if (cy < content.bottom - 1) tail = visit(mask, visited, queue, tail, cx, cy + 1)
                }
                boxes += Box(minX, minY, maxX + 1, maxY + 1)
            }
        }
        // Drop components that sit inside a larger one (text or art floating inside a panel).
        return boxes.filter { box ->
            boxes.none { other -> other !== box && other.area > box.area && box.overlapArea(other) >= box.area * NESTED_RATIO }
        }
    }

    private fun visit(
        mask: BackgroundMask,
        visited: BooleanArray,
        queue: IntArray,
        tail: Int,
        x: Int,
        y: Int,
    ): Int {
        val index = y * mask.width + x
        if (visited[index] || mask.isBackground(x, y)) return tail
        visited[index] = true
        queue[tail] = index
        return tail + 1
    }

    private fun hasOverlap(boxes: List<Box>, maxRatio: Float): Boolean = boxes.indices.any { i ->
        (i + 1 until boxes.size).any { j ->
            boxes[i].overlapArea(boxes[j]) > min(boxes[i].area, boxes[j].area) * maxRatio
        }
    }

    private fun filterPanels(mask: BackgroundMask, boxes: List<Box>, content: Box, minAreaRatio: Float): List<Box> {
        val minArea = content.area * minAreaRatio
        val minWidth = content.width * MIN_PANEL_SIDE_RATIO
        val minHeight = content.height * MIN_PANEL_SIDE_RATIO
        // Flat blocks (solid bars, colour fills) have no art to read.
        return boxes.filter {
            it.area >= minArea && it.width >= minWidth && it.height >= minHeight && !mask.isFlat(it)
        }
    }

    private fun evaluate(
        panels: List<Box>,
        content: Box,
        mask: BackgroundMask,
        confidence: Float,
    ): PanelLayout {
        if (panels.size !in MIN_PANELS..MAX_PANELS) return PanelLayout.FullPage
        val coverage = panels.sumOf { it.area.toLong() }.toFloat() / content.area.toFloat()
        if (coverage < MIN_COVERAGE) return PanelLayout.FullPage
        return PanelLayout.Regions(
            panels.map { box ->
                DetectedRegion(
                    rect = NormalizedRect(
                        left = box.left.toFloat() / mask.width,
                        top = box.top.toFloat() / mask.height,
                        right = box.right.toFloat() / mask.width,
                        bottom = box.bottom.toFloat() / mask.height,
                    ),
                    kind = RegionKind.PANEL,
                    confidence = confidence,
                )
            },
        )
    }

    internal companion object {
        const val WORKING_WIDTH = 560
        private const val MIN_DIMENSION = 64
        private const val MAX_DEPTH = 8
        private const val MIN_GUTTER_PX = 2
        private const val MIN_GUTTER_RATIO = 0.004f
        private const val MIN_CONTENT_RATIO = 0.5f
        private const val MIN_PANEL_AREA_RATIO = 0.025f
        private const val MIN_PANEL_SIDE_RATIO = 0.06f
        private const val MIN_COMPONENT_AREA_RATIO = 0.05f
        private const val MAX_COMPONENT_OVERLAP_RATIO = 0.2f
        private const val NESTED_RATIO = 0.8f
        private const val MIN_PANELS = 2
        private const val MAX_PANELS = 12
        private const val MIN_COVERAGE = 0.6f
        private const val XY_CUT_CONFIDENCE = 0.9f
        private const val COMPONENT_CONFIDENCE = 0.6f
    }
}

/** Orders boxes into rows (by vertical overlap), then by [direction] within each row. */
internal fun orderByRows(boxes: List<Box>, direction: PanelReadingDirection): List<Box> {
    val rows = mutableListOf<MutableList<Box>>()
    for (box in boxes.sortedBy { it.top }) {
        val row = rows.lastOrNull()
        val rowBottom = row?.maxOf { it.bottom }
        val rowTop = row?.minOf { it.top }
        val overlap = if (row == null) 0 else min(box.bottom, rowBottom!!) - max(box.top, rowTop!!)
        if (row != null && overlap * 2 >= min(box.height, row.minOf { it.height })) {
            row += box
        } else {
            rows += mutableListOf(box)
        }
    }
    return rows.flatMap { row ->
        if (direction == PanelReadingDirection.RTL) row.sortedByDescending { it.right } else row.sortedBy { it.left }
    }
}

/** Integer box in working-grid cells, `right` and `bottom` exclusive. */
internal data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val area: Int get() = width * height

    fun overlapArea(other: Box): Int {
        val w = min(right, other.right) - max(left, other.left)
        val h = min(bottom, other.bottom) - max(top, other.top)
        return if (w > 0 && h > 0) w * h else 0
    }
}

/** A downscaled page where each cell is classified as background (gutter colour) or content. */
internal class BackgroundMask private constructor(
    val width: Int,
    val height: Int,
    private val background: BooleanArray,
    private val pixels: IntArray,
) {
    /** True when [box] is close to a single flat colour (luminance spread below a small threshold). */
    fun isFlat(box: Box): Boolean {
        var sum = 0L
        var sumSq = 0L
        var count = 0
        for (y in box.top until box.bottom) {
            for (x in box.left until box.right) {
                val p = pixels[y * width + x]
                val luma = (((p ushr 16) and 0xFF) * 3 + ((p ushr 8) and 0xFF) * 6 + (p and 0xFF)) / 10
                sum += luma
                sumSq += luma * luma
                count++
            }
        }
        if (count == 0) return true
        val mean = sum.toDouble() / count
        val variance = sumSq.toDouble() / count - mean * mean
        return variance < FLAT_LUMA_STDDEV * FLAT_LUMA_STDDEV
    }

    fun isBackground(x: Int, y: Int): Boolean = background[y * width + x]

    fun isGutterRow(y: Int, left: Int, right: Int): Boolean {
        val allowed = max(1, ((right - left) * MAX_GUTTER_CONTENT_RATIO).toInt())
        var content = 0
        for (x in left until right) {
            if (!background[y * width + x] && ++content > allowed) return false
        }
        return true
    }

    fun isGutterCol(x: Int, top: Int, bottom: Int): Boolean {
        val allowed = max(1, ((bottom - top) * MAX_GUTTER_CONTENT_RATIO).toInt())
        var content = 0
        for (y in top until bottom) {
            if (!background[y * width + x] && ++content > allowed) return false
        }
        return true
    }

    /** Shrinks [box] to the content inside it, or null if it holds only background. */
    fun trim(box: Box): Box? {
        var top = box.top
        while (top < box.bottom && isGutterRow(top, box.left, box.right)) top++
        var bottom = box.bottom
        while (bottom > top && isGutterRow(bottom - 1, box.left, box.right)) bottom--
        if (top >= bottom) return null
        var left = box.left
        while (left < box.right && isGutterCol(left, top, bottom)) left++
        var right = box.right
        while (right > left && isGutterCol(right - 1, top, bottom)) right--
        if (left >= right) return null
        return Box(left, top, right, bottom)
    }

    companion object {
        private const val COLOR_TOLERANCE = 32
        private const val MAX_GUTTER_CONTENT_RATIO = 0.02f
        private const val MIN_AGREEING_SAMPLES = 4
        private const val FLAT_LUMA_STDDEV = 10.0

        fun build(image: PanelImage): BackgroundMask? {
            val scale = max(1f, image.width.toFloat() / ClassicalPanelDetector.WORKING_WIDTH)
            val w = max(1, (image.width / scale).toInt())
            val h = max(1, (image.height / scale).toInt())
            val sampled = IntArray(w * h)
            for (y in 0 until h) {
                val sy = min(image.height - 1, (y * scale).toInt())
                for (x in 0 until w) {
                    sampled[y * w + x] = image.pixelAt(min(image.width - 1, (x * scale).toInt()), sy)
                }
            }
            val reference = detectBackgroundColor(sampled, w, h) ?: return null
            val background = BooleanArray(w * h) { colorsMatch(sampled[it], reference) }
            return BackgroundMask(w, h, background, sampled)
        }

        private fun detectBackgroundColor(pixels: IntArray, w: Int, h: Int): Int? {
            val insetX = min(2, w / 16)
            val insetY = min(2, h / 16)
            fun at(x: Int, y: Int) = pixels[y * w + x]
            val samples = intArrayOf(
                at(insetX, insetY),
                at(w - 1 - insetX, insetY),
                at(insetX, h - 1 - insetY),
                at(w - 1 - insetX, h - 1 - insetY),
                at(w / 2, insetY),
                at(w / 2, h - 1 - insetY),
                at(insetX, h / 2),
                at(w - 1 - insetX, h / 2),
            )
            return samples.firstOrNull { candidate ->
                samples.count { colorsMatch(candidate, it) } >= MIN_AGREEING_SAMPLES
            }
        }

        private fun colorsMatch(a: Int, b: Int): Boolean =
            abs(((a ushr 16) and 0xFF) - ((b ushr 16) and 0xFF)) <= COLOR_TOLERANCE &&
                abs(((a ushr 8) and 0xFF) - ((b ushr 8) and 0xFF)) <= COLOR_TOLERANCE &&
                abs((a and 0xFF) - (b and 0xFF)) <= COLOR_TOLERANCE
    }
}
