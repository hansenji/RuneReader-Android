package dev.vikingsen.runereader.core.panels

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ClassicalPanelDetectorTest {

    private val detector = ClassicalPanelDetector()

    @Test
    fun twoByTwoGridIsReadLeftToRight() {
        val page = page(400, 600) {
            fill(20, 20, 195, 290)
            fill(205, 20, 380, 290)
            fill(20, 310, 195, 580)
            fill(205, 310, 380, 580)
        }

        val panels = detectPanels(page, PanelReadingDirection.LTR)

        assertPanels(
            panels,
            rect(20, 20, 195, 290),
            rect(205, 20, 380, 290),
            rect(20, 310, 195, 580),
            rect(205, 310, 380, 580),
        )
    }

    @Test
    fun twoByTwoGridIsReadRightToLeftForManga() {
        val page = page(400, 600) {
            fill(20, 20, 195, 290)
            fill(205, 20, 380, 290)
            fill(20, 310, 195, 580)
            fill(205, 310, 380, 580)
        }

        val panels = detectPanels(page, PanelReadingDirection.RTL)

        assertPanels(
            panels,
            rect(205, 20, 380, 290),
            rect(20, 20, 195, 290),
            rect(205, 310, 380, 580),
            rect(20, 310, 195, 580),
        )
    }

    @Test
    fun threeRowsWithSplitMiddleRow() {
        val page = page(400, 600) {
            fill(20, 20, 380, 190)
            fill(20, 210, 140, 390)
            fill(150, 210, 380, 390)
            fill(20, 410, 380, 580)
        }

        val panels = detectPanels(page, PanelReadingDirection.LTR)

        assertPanels(
            panels,
            rect(20, 20, 380, 190),
            rect(20, 210, 140, 390),
            rect(150, 210, 380, 390),
            rect(20, 410, 380, 580),
        )
    }

    @Test
    fun tallColumnBesideStackedPanelsFollowsReadingDirection() {
        val page = page(400, 600) {
            fill(20, 20, 190, 290) // left top
            fill(20, 310, 190, 580) // left bottom
            fill(210, 20, 380, 580) // tall right
        }

        assertPanels(
            detectPanels(page, PanelReadingDirection.LTR),
            rect(20, 20, 190, 290),
            rect(20, 310, 190, 580),
            rect(210, 20, 380, 580),
        )
        assertPanels(
            detectPanels(page, PanelReadingDirection.RTL),
            rect(210, 20, 380, 580),
            rect(20, 20, 190, 290),
            rect(20, 310, 190, 580),
        )
    }

    @Test
    fun blackGuttersAreDetected() {
        val page = page(400, 600, background = BLACK, panel = LIGHT) {
            fill(20, 20, 380, 290)
            fill(20, 310, 380, 580)
        }

        assertPanels(
            detectPanels(page, PanelReadingDirection.LTR),
            rect(20, 20, 380, 290),
            rect(20, 310, 380, 580),
        )
    }

    @Test
    fun colouredGuttersAreDetected() {
        val page = page(400, 600, background = CREAM) {
            fill(20, 20, 190, 580)
            fill(210, 20, 380, 580)
        }

        assertPanels(
            detectPanels(page, PanelReadingDirection.LTR),
            rect(20, 20, 190, 580),
            rect(210, 20, 380, 580),
        )
    }

    @Test
    fun largePagesAreDownscaledAndStillDetected() {
        val page = page(1600, 2400) {
            fill(80, 80, 780, 1160)
            fill(820, 80, 1520, 1160)
            fill(80, 1240, 1520, 2320)
        }

        assertPanels(
            detectPanels(page, PanelReadingDirection.LTR),
            rect(80, 80, 780, 1160, 1600, 2400),
            rect(820, 80, 1520, 1160, 1600, 2400),
            rect(80, 1240, 1520, 2320, 1600, 2400),
        )
    }

    @Test
    fun slantedGutterFallsBackToConnectedComponents() {
        // Two panels split by a diagonal gutter: no straight full-length gutter exists.
        val page = page(400, 600) {
            for (y in 20 until 580) {
                for (x in 20 until 380) {
                    val gutterY = 285 + (x - 20) * 30 / 360 // gutter rises 30px across the page
                    if (y < gutterY - 8 || y > gutterY + 8) set(x, y)
                }
            }
        }

        val panels = detectPanels(page, PanelReadingDirection.LTR)

        assertEquals(2, panels.size)
        assertTrue(panels[0].rect.top < panels[1].rect.top)
        assertTrue(panels.all { it.confidence < 0.9f })
    }

    @Test
    fun overlappingComponentsAreFullPage() {
        // Two irregular shapes whose bounding boxes overlap heavily: not separable panels.
        val page = page(400, 600) {
            fill(20, 20, 380, 60)
            fill(20, 60, 60, 580) // an L-shape...
            fill(100, 100, 380, 580) // ...wrapped around a big block, touching neither edge
        }

        assertEquals(PanelLayout.FullPage, detector.detect(page, PanelReadingDirection.LTR))
    }

    @Test
    fun mostlyBlankPageIsFullPage() {
        // A small logo split by a gap must not become two panels.
        val page = page(400, 600) {
            fill(150, 280, 195, 320)
            fill(205, 280, 250, 320)
        }

        assertEquals(PanelLayout.FullPage, detector.detect(page, PanelReadingDirection.LTR))
    }

    @Test
    fun solidBarsAreNotPanels() {
        val page = page(400, 600) {
            fill(20, 20, 380, 280)
            fill(20, 300, 380, 540)
            flat(20, 555, 380, 585, BLACK) // a solid black strip under the last panel
        }

        assertEquals(2, detectPanels(page, PanelReadingDirection.LTR).size)
    }

    @Test
    fun singlePanelPageIsFullPage() {
        val page = page(400, 600) { fill(20, 20, 380, 580) }

        assertEquals(PanelLayout.FullPage, detector.detect(page, PanelReadingDirection.LTR))
    }

    @Test
    fun fullBleedArtIsFullPage() {
        val page = page(400, 600) {
            for (y in 0 until 600) for (x in 0 until 400) set(x, y, color = 0xFF000000.toInt() or ((x * 7 + y * 13) * 2654435761L).toInt() and 0xFFFFFF)
        }

        assertEquals(PanelLayout.FullPage, detector.detect(page, PanelReadingDirection.LTR))
    }

    @Test
    fun tinyStrayMarksAreIgnored() {
        val page = page(400, 600) {
            fill(20, 20, 380, 280)
            fill(20, 300, 380, 560)
            fill(190, 575, 210, 590) // page number
        }

        assertEquals(2, detectPanels(page, PanelReadingDirection.LTR).size)
    }

    @Test
    fun tooManyPanelsIsFullPage() {
        val page = page(400, 600) {
            for (row in 0 until 5) for (col in 0 until 3) {
                fill(10 + col * 130, 10 + row * 118, 130 + col * 130, 118 + row * 118)
            }
        }

        assertEquals(PanelLayout.FullPage, detector.detect(page, PanelReadingDirection.LTR))
    }

    private fun detectPanels(page: PanelImage, direction: PanelReadingDirection): List<DetectedRegion> {
        val layout = detector.detect(page, direction)
        assertTrue("expected panels but was $layout", layout is PanelLayout.Regions)
        return (layout as PanelLayout.Regions).regions
    }

    private fun assertPanels(actual: List<DetectedRegion>, vararg expected: NormalizedRect) {
        assertEquals("panel count: $actual", expected.size, actual.size)
        expected.zip(actual).forEachIndexed { i, (want, got) ->
            val r = got.rect
            val close = abs(want.left - r.left) < TOLERANCE && abs(want.top - r.top) < TOLERANCE &&
                abs(want.right - r.right) < TOLERANCE && abs(want.bottom - r.bottom) < TOLERANCE
            assertTrue("panel $i: expected $want but was $r", close)
            assertEquals(RegionKind.PANEL, got.kind)
        }
    }

    private fun rect(l: Int, t: Int, r: Int, b: Int, w: Int = 400, h: Int = 600) =
        NormalizedRect(l / w.toFloat(), t / h.toFloat(), r / w.toFloat(), b / h.toFloat())

    private inner class PageBuilder(val width: Int, val height: Int, background: Int, val panel: Int) {
        val pixels = IntArray(width * height) { background }
        // Panels get a light checker texture so they read as art, not flat fills.
        fun set(x: Int, y: Int, color: Int = textured(x, y)) {
            pixels[y * width + x] = color
        }
        fun textured(x: Int, y: Int): Int = if ((x / 4 + y / 4) % 2 == 0) panel else shade(panel)
        fun flat(l: Int, t: Int, r: Int, b: Int, color: Int) {
            for (y in t until b) for (x in l until r) set(x, y, color)
        }
        fun fill(l: Int, t: Int, r: Int, b: Int) {
            for (y in t until b) for (x in l until r) set(x, y)
        }
    }

    private fun shade(color: Int): Int {
        val r = ((color ushr 16) and 0xFF) - 60
        val g = ((color ushr 8) and 0xFF) - 60
        val b = (color and 0xFF) - 60
        return (0xFF shl 24) or (r.coerceAtLeast(0) shl 16) or (g.coerceAtLeast(0) shl 8) or b.coerceAtLeast(0)
    }

    private fun page(
        width: Int,
        height: Int,
        background: Int = WHITE,
        panel: Int = GRAY,
        draw: PageBuilder.() -> Unit,
    ): PanelImage {
        val builder = PageBuilder(width, height, background, panel).apply(draw)
        return PanelImage(width, height, builder.pixels)
    }

    private companion object {
        const val WHITE = 0xFFFFFFFF.toInt()
        const val BLACK = 0xFF000000.toInt()
        const val GRAY = 0xFF808080.toInt()
        const val LIGHT = 0xFFC0C0C0.toInt()
        const val CREAM = 0xFFE8D8B0.toInt()
        const val TOLERANCE = 0.012f
    }
}
