package dev.vikingsen.runereader.feature.reader.impl

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeLeft
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.PageDimension
import dev.vikingsen.runereader.core.model.PageSource
import dev.vikingsen.runereader.core.model.ReaderChapterInfo
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.domain.usecase.ComputeReaderSpreadsUseCase
import dev.vikingsen.runereader.feature.reader.impl.resources.Res
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_pull_prev_chapter
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_release_prev_chapter
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h800dp")
class ReaderCanvasZoomAndOverscrollTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val computeSpreads = ComputeReaderSpreadsUseCase()

    private fun makeState(
        readerMode: ReaderMode,
        currentPage: Int = 0,
        pageCount: Int = 5,
    ): ReaderUiState.Reading {
        val dimensions = List(pageCount) { PageDimension(it, 800, 1200, isWide = false) }
        val info = ReaderChapterInfo(
            chapterId = 101,
            seriesId = 10,
            volumeId = 20,
            libraryId = 30,
            seriesName = "Test Series",
            chapterTitle = "Chapter 1",
            format = ContentFormat.ARCHIVE,
            pageCount = pageCount,
            pageDimensions = dimensions,
            nextChapterId = 102,
            prevChapterId = 100,
            isLocal = false,
        )
        val spreads = computeSpreads(
            pageCount = pageCount,
            dimensions = dimensions,
            readerMode = readerMode,
            doublePageActive = false,
            coverOffsetEnabled = false,
        )
        val spreadIdx = computeSpreads.spreadIndexForPage(spreads, currentPage)
        val resolved = (0 until pageCount).associateWith { page ->
            PageSource.LocalFile(pageNumber = page, filePath = "/nonexistent/page_$page.jpg")
        }
        return ReaderUiState.Reading(
            chapterInfo = info,
            spreads = spreads,
            currentPage = currentPage,
            currentSpreadIndex = spreadIdx,
            settings = ReaderSessionSettings(
                readerMode = readerMode,
                doublePageMode = DoublePageMode.OFF,
                coverOffsetEnabled = false,
            ),
            isDoublePageActive = false,
            isHudVisible = false,
            isSettingsSheetVisible = false,
            resolvedPages = resolved,
        )
    }

    @Test
    fun `pinch zoom in PagedComicReader locks pager until zoomed back out`() {
        val selectedSpreads = mutableListOf<Int>()
        val state = makeState(readerMode = ReaderMode.LTR, currentPage = 1)

        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                PagedComicReader(
                    state = state,
                    onSpreadSelected = { selectedSpreads.add(it) },
                    onRequestPage = {},
                    onToggleHud = {},
                    onNextPage = {},
                    onPreviousPage = {},
                    guidedState = GuidedViewState(),
                    onOpenNextChapter = {},
                    onOpenPreviousChapter = {},
                )
            }
        }
        composeRule.waitForIdle()
        selectedSpreads.clear()

        val root = composeRule.onRoot()
        // Pinch out to zoom in (> 1.01f)
        root.performTouchInput {
            pinch(
                start0 = center + Offset(-40f, 0f),
                end0 = center + Offset(-120f, 0f),
                start1 = center + Offset(40f, 0f),
                end1 = center + Offset(120f, 0f),
                durationMillis = 200,
            )
        }
        composeRule.waitForIdle()

        // Short swipe while zoomed should pan, not turn the pager page
        root.performTouchInput {
            swipeLeft(startX = centerX + 50f, endX = centerX - 50f, durationMillis = 150)
        }
        composeRule.waitForIdle()
        assertTrue(
            "Expected pager to stay locked while pinch-zoomed, got spreads=$selectedSpreads",
            selectedSpreads.isEmpty(),
        )

        // Double-tap to zoom back out to 1f
        root.performTouchInput {
            doubleClick(center)
        }
        composeRule.waitForIdle()

        // Swiping left now should advance the pager
        root.performTouchInput {
            swipeLeft(startX = right * 0.85f, endX = left + 20f, durationMillis = 200)
        }
        composeRule.waitForIdle()
        assertEquals(2, selectedSpreads.lastOrNull())
    }

    @Test
    fun `vertical webtoon overscroll updates pull and release indicators and triggers previous chapter`() {
        var openedPrevChapter = 0
        val state = makeState(readerMode = ReaderMode.VERTICAL, currentPage = 0)

        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                VerticalWebtoonReader(
                    state = state,
                    onVisiblePageChanged = {},
                    onRequestPage = {},
                    onToggleHud = {},
                    onOpenNextChapter = {},
                    onOpenPreviousChapter = { openedPrevChapter++ },
                )
            }
        }
        composeRule.waitForIdle()

        val pullText = runBlocking { getString(Res.string.reader_pull_prev_chapter) }
        val releaseText = runBlocking { getString(Res.string.reader_release_prev_chapter) }
        val root = composeRule.onRoot()

        // Drag down past visibility threshold (8px / 0.5 = 16px) but below release threshold (72dp / 0.5)
        root.performTouchInput {
            down(Offset(centerX, 100f))
            moveBy(Offset(0f, 50f))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(pullText).assertIsDisplayed()

        // Continue dragging past release threshold (72dp -> pullOffsetPx >= triggerThresholdPx)
        root.performTouchInput {
            moveBy(Offset(0f, 300f))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(releaseText).assertIsDisplayed()

        // Release finger -> triggers previous chapter
        root.performTouchInput {
            up()
        }
        composeRule.waitForIdle()
        assertEquals(1, openedPrevChapter)
    }

    @Test
    fun `vertical webtoon double-tap zoom locks and unlocks scrolling without crashing`() {
        val state = makeState(readerMode = ReaderMode.VERTICAL, currentPage = 0)

        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                VerticalWebtoonReader(
                    state = state,
                    onVisiblePageChanged = {},
                    onRequestPage = {},
                    onToggleHud = {},
                    onOpenNextChapter = {},
                    onOpenPreviousChapter = {},
                )
            }
        }
        composeRule.waitForIdle()

        val root = composeRule.onRoot()
        // Double-tap to zoom in
        root.performTouchInput {
            doubleClick(center)
        }
        composeRule.waitForIdle()

        // Double-tap again to zoom back out
        root.performTouchInput {
            doubleClick(center)
        }
        composeRule.waitForIdle()

        // Overscroll should work again once unzoomed
        val pullText = runBlocking { getString(Res.string.reader_pull_prev_chapter) }
        root.performTouchInput {
            down(Offset(centerX, 100f))
            moveBy(Offset(0f, 60f))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(pullText).assertIsDisplayed()
        root.performTouchInput { up() }
        composeRule.waitForIdle()
    }
}
