package dev.vikingsen.runereader.feature.reader.impl

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import dev.vikingsen.runereader.core.model.PageSource
import dev.vikingsen.runereader.core.panels.NormalizedRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidedViewTest {

    private fun key(page: Int) = GuidedPageKey(PageSource.LocalFile(page, "/p$page.jpg"), autoCropMargins = false, isRtl = false)

    private val twoPanels = GuidedPage(
        panels = listOf(NormalizedRect(0f, 0f, 1f, 0.5f), NormalizedRect(0f, 0.5f, 1f, 1f)),
        imageWidth = 800,
        imageHeight = 1200,
    )

    @Test
    fun nextStepsThroughPanelsThenOverviewThenTurnsPage() {
        val state = GuidedViewState()
        state.putPage(key(0), twoPanels)
        state.onPageSettled(key(0))

        assertEquals(0, state.step)
        assertTrue(state.next())
        assertEquals(1, state.step)
        assertTrue(state.next())
        assertEquals(2, state.step) // overview
        assertFalse(state.next()) // caller turns the page
    }

    @Test
    fun previousFromFirstPanelLandsOnPreviousPagesLastPanel() {
        val state = GuidedViewState()
        state.putPage(key(0), twoPanels)
        state.putPage(key(1), twoPanels)
        state.onPageSettled(key(1))

        assertFalse(state.previous())
        state.onPageSettled(key(0))

        assertEquals(1, state.step)
    }

    @Test
    fun enteringAtEndWaitsForDetectionToFinish() {
        val state = GuidedViewState()
        state.putPage(key(1), twoPanels)
        state.onPageSettled(key(1))
        assertFalse(state.previous())

        state.onPageSettled(key(0)) // not detected yet
        assertEquals(0, state.step)
        state.putPage(key(0), twoPanels)

        assertEquals(1, state.step)
    }

    @Test
    fun fullPageLayoutTurnsPageImmediately() {
        val state = GuidedViewState()
        state.putPage(key(0), GuidedPage(emptyList(), 800, 1200))
        state.onPageSettled(key(0))

        assertFalse(state.next())
        assertFalse(state.previous())
    }

    @Test
    fun undetectedPageLetsCallerTurnPage() {
        val state = GuidedViewState()
        state.onPageSettled(key(0))

        assertFalse(state.next())
    }

    @Test
    fun steppingClearsPause() {
        val state = GuidedViewState()
        state.putPage(key(0), twoPanels)
        state.onPageSettled(key(0))
        state.pause()

        assertTrue(state.isPaused)
        state.next()
        assertFalse(state.isPaused)
    }

    @Test
    fun panelScreenRectAccountsForLetterboxing() {
        // 800x1200 image in a 1000x1000 container: drawn 666.67 wide, centred.
        val rect = panelScreenRect(NormalizedRect(0f, 0f, 1f, 1f), 800, 1200, IntSize(1000, 1000))

        assertEquals(166.67f, rect.left, 0.1f)
        assertEquals(833.33f, rect.right, 0.1f)
        assertEquals(0f, rect.top, 0.1f)
        assertEquals(1000f, rect.bottom, 0.1f)
    }

    @Test
    fun transformCentresAndFitsPanel() {
        val container = IntSize(1000, 1500)
        // Image exactly fills the container; a centred half-size panel.
        val panel = NormalizedRect(0.25f, 0.25f, 0.75f, 0.75f)
        val transform = guidedTransformFor(panel, 1000, 1500, container, maxScale = 4f)

        val padded = 1f + 2 * 0.04f
        assertEquals(2f / padded, transform.scale, 0.01f)
        val mapped = panelScreenRect(panel, 1000, 1500, container).transformed(transform.scale, transform.offset, container)
        assertEquals(500f, mapped.center.x, 1f)
        assertEquals(750f, mapped.center.y, 1f)
    }

    @Test
    fun cornerPanelStaysFullyVisibleWithoutPanningPastThePage() {
        val container = IntSize(1000, 1500)
        val panel = NormalizedRect(0.5f, 0.5f, 1f, 1f)
        val transform = guidedTransformFor(panel, 1000, 1500, container, maxScale = 4f)

        val mapped = panelScreenRect(panel, 1000, 1500, container).transformed(transform.scale, transform.offset, container)
        assertTrue(mapped.left >= -0.5f && mapped.top >= -0.5f)
        assertTrue(mapped.right <= 1000.5f && mapped.bottom <= 1500.5f)
        // The page's own corner stays pinned to the screen corner.
        assertEquals(1000f, mapped.right, 1f)
        assertEquals(1500f, mapped.bottom, 1f)
    }

    @Test
    fun transformNeverZoomsOutOrPastMax() {
        val container = IntSize(1000, 1500)
        val whole = guidedTransformFor(NormalizedRect(0f, 0f, 1f, 1f), 1000, 1500, container, maxScale = 4f)
        val tiny = guidedTransformFor(NormalizedRect(0.4f, 0.4f, 0.45f, 0.45f), 1000, 1500, container, maxScale = 4f)

        assertEquals(1f, whole.scale, 0.001f)
        assertEquals(Offset.Zero, whole.offset)
        assertEquals(4f, tiny.scale, 0.001f)
    }
}
