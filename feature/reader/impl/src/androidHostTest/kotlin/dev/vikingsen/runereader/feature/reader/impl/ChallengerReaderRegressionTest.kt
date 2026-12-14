package dev.vikingsen.runereader.feature.reader.impl

import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

import dev.vikingsen.runereader.feature.reader.impl.resources.*

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.core.app.ApplicationProvider
import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.PageDimension
import dev.vikingsen.runereader.core.model.PageSource
import dev.vikingsen.runereader.core.model.ReaderChapterInfo
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.model.ReaderSpread
import dev.vikingsen.runereader.domain.repository.OfflineRepository
import dev.vikingsen.runereader.domain.repository.ReaderRepository
import dev.vikingsen.runereader.domain.repository.SettingsRepository
import dev.vikingsen.runereader.domain.usecase.ComputeReaderSpreadsUseCase
import dev.vikingsen.runereader.feature.reader.api.ReaderRoute
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w800dp-h600dp")
class ChallengerReaderRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val computeSpreads = ComputeReaderSpreadsUseCase()

    private fun makeReadingState(
        readerMode: ReaderMode,
        doublePageMode: DoublePageMode = DoublePageMode.ALWAYS,
        coverOffsetEnabled: Boolean = true,
        isContainerWide: Boolean = true,
        currentPage: Int = 1,
        isHudVisible: Boolean = false,
        pageCount: Int = 6,
        dimensions: List<PageDimension> = List(pageCount) { PageDimension(it, 800, 1200, isWide = false) },
    ): ReaderUiState.Reading {
        val info = ReaderChapterInfo(
            chapterId = 101,
            seriesId = 10,
            volumeId = 20,
            libraryId = 30,
            seriesName = "Probe Manga",
            chapterTitle = "Chapter 1",
            format = ContentFormat.ARCHIVE,
            pageCount = pageCount,
            pageDimensions = dimensions,
            nextChapterId = 102,
            prevChapterId = 100,
            isLocal = false,
        )
        val doubleActive = readerMode != ReaderMode.VERTICAL && when (doublePageMode) {
            DoublePageMode.AUTO -> isContainerWide
            DoublePageMode.ALWAYS -> true
            DoublePageMode.OFF -> false
        }
        val spreads = computeSpreads(
            pageCount = pageCount,
            dimensions = dimensions,
            readerMode = readerMode,
            doublePageActive = doubleActive,
            coverOffsetEnabled = coverOffsetEnabled,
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
                doublePageMode = doublePageMode,
                coverOffsetEnabled = coverOffsetEnabled,
            ),
            isDoublePageActive = doubleActive,
            isHudVisible = isHudVisible,
            isSettingsSheetVisible = false,
            resolvedPages = resolved,
        )
    }

    @Test
    fun `RTL double-page spread places trailing page on left and leading page on right`() {
        val rtlState = makeReadingState(
            readerMode = ReaderMode.RTL,
            currentPage = 1, // Double(leading = 1, trailing = 2) -> "Comic page 2" & "Comic page 3"
        )
        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                ReaderScreen(
                    uiState = rtlState,
                    onBackClick = {},
                    onRetry = {},
                    onContainerSizeChanged = { _, _ -> },
                    onToggleHud = {},
                    onSetHudVisible = {},
                    onSetSettingsSheetVisible = {},
                    onCycleReadingMode = {},
                    onReaderModeChange = {},
                    onDoublePageModeChange = {},
                    onCoverOffsetChange = {},
                    onFitModeChange = {},
                    onBackgroundChange = {},
                    onVolumeKeysChange = {},
                    onShowPageCounterChange = {},
                    onSpreadSelected = {},
                    onGoToPage = {},
                    onVerticalVisiblePageChanged = {},
                    onNextPage = {},
                    onPreviousPage = {},
                    onOpenNextChapter = {},
                    onOpenPreviousChapter = {},
                    onRequestPage = {},
                )
            }
        }

        val page2Bounds = composeRule
            .onNodeWithContentDescription(runBlocking { getString(Res.string.reader_page_image_cd, 2) })
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        val page3Bounds = composeRule
            .onNodeWithContentDescription(runBlocking { getString(Res.string.reader_page_image_cd, 3) })
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot

        assertTrue(
            "In RTL double spread, trailing page (3) must be left of leading page (2): page3=$page3Bounds, page2=$page2Bounds",
            page3Bounds.left < page2Bounds.left,
        )
    }

    @Test
    fun `LTR double-page spread places leading page on left and trailing page on right`() {
        val ltrState = makeReadingState(
            readerMode = ReaderMode.LTR,
            currentPage = 1, // Double(leading = 1, trailing = 2)
        )
        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                ReaderScreen(
                    uiState = ltrState,
                    onBackClick = {},
                    onRetry = {},
                    onContainerSizeChanged = { _, _ -> },
                    onToggleHud = {},
                    onSetHudVisible = {},
                    onSetSettingsSheetVisible = {},
                    onCycleReadingMode = {},
                    onReaderModeChange = {},
                    onDoublePageModeChange = {},
                    onCoverOffsetChange = {},
                    onFitModeChange = {},
                    onBackgroundChange = {},
                    onVolumeKeysChange = {},
                    onShowPageCounterChange = {},
                    onSpreadSelected = {},
                    onGoToPage = {},
                    onVerticalVisiblePageChanged = {},
                    onNextPage = {},
                    onPreviousPage = {},
                    onOpenNextChapter = {},
                    onOpenPreviousChapter = {},
                    onRequestPage = {},
                )
            }
        }

        val page2Bounds = composeRule
            .onNodeWithContentDescription(runBlocking { getString(Res.string.reader_page_image_cd, 2) })
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        val page3Bounds = composeRule
            .onNodeWithContentDescription(runBlocking { getString(Res.string.reader_page_image_cd, 3) })
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot

        assertTrue(
            "In LTR double spread, leading page (2) must be left of trailing page (3): page2=$page2Bounds, page3=$page3Bounds",
            page2Bounds.left < page3Bounds.left,
        )
    }

    @Test
    fun `VERTICAL mode suppresses double spreads even with DoublePageMode ALWAYS on wide container`() {
        val state = makeReadingState(
            readerMode = ReaderMode.VERTICAL,
            doublePageMode = DoublePageMode.ALWAYS,
            isContainerWide = true,
            currentPage = 1,
            pageCount = 6,
        )
        assertFalse(state.isDoublePageActive)
        assertEquals((0 until 6).map { ReaderSpread.Single(it) }, state.spreads)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `rotating from portrait to landscape in PagedComicReader preserves currentPage without settledPage race`() = runTest {
        val readerRepo = mockk<ReaderRepository>(relaxed = true)
        val offlineRepo = mockk<OfflineRepository>(relaxed = true)
        val settingsRepo = mockk<SettingsRepository>(relaxed = true)
        val info = ReaderChapterInfo(
            chapterId = 101,
            seriesId = 10,
            volumeId = 20,
            libraryId = 30,
            seriesName = "Probe Manga",
            chapterTitle = "Chapter 1",
            format = ContentFormat.ARCHIVE,
            pageCount = 6,
            pageDimensions = List(6) { PageDimension(it, 800, 1200, isWide = false) },
            nextChapterId = null,
            prevChapterId = null,
            isLocal = false,
        )
        every { settingsRepo.observePreferences() } returns flowOf(
            AppPreferences(
                defaultReaderMode = ReaderMode.LTR,
                defaultDoublePageMode = DoublePageMode.AUTO,
                coverOffsetEnabled = true,
            ),
        )
        every { readerRepo.observeProgress(any(), any(), any()) } returns flowOf(null)
        coEvery { readerRepo.getSeriesReaderOverride(any(), any(), any()) } returns null
        coEvery { readerRepo.loadKavitaChapter("default", 101, 10, 20, 30) } returns Result.success(info)
        coEvery { readerRepo.saveProgress(any(), any()) } just runs
        every { offlineRepo.startPrefetch(any(), any()) } just runs
        coEvery { readerRepo.resolvePage(any(), any()) } answers {
            PageSource.LocalFile(secondArg(), "/nonexistent/page_${secondArg<Int>()}.jpg")
        }

        val vm = ReaderViewModel(
            route = ReaderRoute.KavitaChapter(101, 10, 20, 30),
            readerRepository = readerRepo,
            offlineRepository = offlineRepo,
            settingsRepository = settingsRepo,
            computeReaderSpreadsUseCase = computeSpreads,
            epubParser = mockk(relaxed = true),
        )

        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }

        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                ReaderRouteScreen(
                    viewModel = vm,
                    onNavigateBack = {},
                    onOpenChapter = { _ -> },
                )
            }
        }

        // Start in portrait and navigate to page 2 (Single(2), spreadIndex = 2)
        composeRule.runOnIdle {
            vm.onContainerSizeChanged(1080, 1920)
            vm.goToPage(2)
        }
        composeRule.waitForIdle()
        val portraitState = vm.uiState.value as ReaderUiState.Reading
        assertEquals(2, portraitState.currentPage)
        assertEquals(2, portraitState.currentSpreadIndex)

        // Rotate to landscape -> Double(1, 2) at spreadIndex = 1; currentPage MUST remain 2!
        composeRule.runOnIdle {
            vm.onContainerSizeChanged(1920, 1080)
        }
        composeRule.waitForIdle()
        val landscapeState = vm.uiState.value as ReaderUiState.Reading
        assertTrue(landscapeState.isDoublePageActive)
        assertEquals(
            "Rotating portrait->landscape must preserve currentPage=2 (not jump via stale settledPage)",
            2,
            landscapeState.currentPage,
        )
        assertEquals(1, landscapeState.currentSpreadIndex)
        assertEquals(ReaderSpread.Double(1, 2), landscapeState.currentSpread)

        job.cancel()
    }

    @Test
    fun `zoomed page locks pager and edge pan hands off to next and previous page`() {
        var nextCount = 0
        var prevCount = 0
        val state = makeReadingState(
            readerMode = ReaderMode.LTR,
            doublePageMode = DoublePageMode.OFF,
            currentPage = 2,
        )

        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                ReaderScreen(
                    uiState = state,
                    onBackClick = {},
                    onRetry = {},
                    onContainerSizeChanged = { _, _ -> },
                    onToggleHud = {},
                    onSetHudVisible = {},
                    onSetSettingsSheetVisible = {},
                    onCycleReadingMode = {},
                    onReaderModeChange = {},
                    onDoublePageModeChange = {},
                    onCoverOffsetChange = {},
                    onFitModeChange = {},
                    onBackgroundChange = {},
                    onVolumeKeysChange = {},
                    onShowPageCounterChange = {},
                    onSpreadSelected = {},
                    onGoToPage = {},
                    onVerticalVisiblePageChanged = {},
                    onNextPage = { nextCount++ },
                    onPreviousPage = { prevCount++ },
                    onOpenNextChapter = {},
                    onOpenPreviousChapter = {},
                    onRequestPage = {},
                )
            }
        }

        val pageNode = composeRule.onNodeWithContentDescription(
            runBlocking { getString(Res.string.reader_page_image_cd, 3) },
        )
        pageNode.assertIsDisplayed()

        // Double-tap center on full-screen root to zoom in (scale = 2.2x)
        val rootNode = composeRule.onRoot()
        rootNode.performTouchInput {
            doubleClick(center)
        }
        composeRule.waitForIdle()

        // Pan hard left past right edge -> should hand off to onNextPage()
        rootNode.performTouchInput {
            swipeLeft(startX = right * 0.9f, endX = left + 10f, durationMillis = 300)
        }
        composeRule.waitForIdle()
        assertTrue("Expected edge pan left in LTR zoomed mode to trigger onNextPage", nextCount >= 1)

        // Double-tap center to zoom in again, then pan hard right past left edge -> onPreviousPage()
        rootNode.performTouchInput {
            doubleClick(center)
        }
        composeRule.waitForIdle()
        rootNode.performTouchInput {
            swipeRight(startX = left + 10f, endX = right * 0.9f, durationMillis = 300)
        }
        composeRule.waitForIdle()
        assertTrue("Expected edge pan right in LTR zoomed mode to trigger onPreviousPage", prevCount >= 1)
    }

    @Test
    fun `tapping ReaderTopBar empty area when HUD is visible does not fall through to reader canvas`() {
        var toggleHudCount = 0
        var nextCount = 0
        var prevCount = 0
        val state = makeReadingState(
            readerMode = ReaderMode.LTR,
            doublePageMode = DoublePageMode.OFF,
            currentPage = 1,
            isHudVisible = true,
        )

        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                ReaderScreen(
                    uiState = state,
                    onBackClick = {},
                    onRetry = {},
                    onContainerSizeChanged = { _, _ -> },
                    onToggleHud = { toggleHudCount++ },
                    onSetHudVisible = {},
                    onSetSettingsSheetVisible = {},
                    onCycleReadingMode = {},
                    onReaderModeChange = {},
                    onDoublePageModeChange = {},
                    onCoverOffsetChange = {},
                    onFitModeChange = {},
                    onBackgroundChange = {},
                    onVolumeKeysChange = {},
                    onShowPageCounterChange = {},
                    onSpreadSelected = {},
                    onGoToPage = {},
                    onVerticalVisiblePageChanged = {},
                    onNextPage = { nextCount++ },
                    onPreviousPage = { prevCount++ },
                    onOpenNextChapter = {},
                    onOpenPreviousChapter = {},
                    onRequestPage = {},
                )
            }
        }

        composeRule.onNodeWithText("Probe Manga").assertIsDisplayed()
        // First confirm center tap (below top bar) DOES toggle HUD
        composeRule.onRoot().performTouchInput {
            click(Offset(x = width * 0.5f, y = height * 0.5f))
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        assertEquals("Center tap on canvas must toggle HUD", 1, toggleHudCount)

        // Now tap inside the top HUD bar (center horizontally, near top edge)
        composeRule.onRoot().performTouchInput {
            click(Offset(x = width * 0.5f, y = 24f))
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()

        assertEquals("Tapping HUD top bar must not toggle HUD via canvas underneath", 1, toggleHudCount)
        assertEquals("Tapping HUD top bar must not turn page next", 0, nextCount)
        assertEquals("Tapping HUD top bar must not turn page prev", 0, prevCount)
    }

    @Test
    fun `RTL zoomed edge pan inverts handoff directions`() {
        var nextCount = 0
        var prevCount = 0
        val state = makeReadingState(
            readerMode = ReaderMode.RTL,
            doublePageMode = DoublePageMode.OFF,
            currentPage = 2,
        )

        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                ReaderScreen(
                    uiState = state,
                    onBackClick = {},
                    onRetry = {},
                    onContainerSizeChanged = { _, _ -> },
                    onToggleHud = {},
                    onSetHudVisible = {},
                    onSetSettingsSheetVisible = {},
                    onCycleReadingMode = {},
                    onReaderModeChange = {},
                    onDoublePageModeChange = {},
                    onCoverOffsetChange = {},
                    onFitModeChange = {},
                    onBackgroundChange = {},
                    onVolumeKeysChange = {},
                    onShowPageCounterChange = {},
                    onSpreadSelected = {},
                    onGoToPage = {},
                    onVerticalVisiblePageChanged = {},
                    onNextPage = { nextCount++ },
                    onPreviousPage = { prevCount++ },
                    onOpenNextChapter = {},
                    onOpenPreviousChapter = {},
                    onRequestPage = {},
                )
            }
        }

        val rootNode = composeRule.onRoot()
        rootNode.performTouchInput { doubleClick(center) }
        composeRule.waitForIdle()

        // In RTL, panning right (pulling left edge) advances to NEXT page
        rootNode.performTouchInput {
            swipeRight(startX = left + 10f, endX = right * 0.9f, durationMillis = 300)
        }
        composeRule.waitForIdle()
        assertTrue("Expected edge pan right in RTL zoomed mode to trigger onNextPage", nextCount >= 1)

        // Zoom in again and pan left (pulling right edge) goes to PREVIOUS page
        rootNode.performTouchInput { doubleClick(center) }
        composeRule.waitForIdle()
        rootNode.performTouchInput {
            swipeLeft(startX = right * 0.9f, endX = left + 10f, durationMillis = 300)
        }
        composeRule.waitForIdle()
        assertTrue("Expected edge pan left in RTL zoomed mode to trigger onPreviousPage", prevCount >= 1)
    }

    @Test
    fun `doublePairs solo page 0 is respected when coverOffsetEnabled is false`() {
        val spreads = computeSpreads(
            pageCount = 3,
            dimensions = emptyList(),
            readerMode = ReaderMode.LTR,
            doublePageActive = true,
            coverOffsetEnabled = false,
            doublePairs = mapOf("0" to 0, "1" to 2, "2" to 1),
        )
        assertEquals(
            listOf(
                ReaderSpread.Single(0),
                ReaderSpread.Double(1, 2),
            ),
            spreads,
        )
    }

    @Test
    fun `swiping past last page in PagedComicReader immediately auto-advances without a button`() {
        var autoNextCount = 0
        val state = makeReadingState(
            readerMode = ReaderMode.LTR,
            doublePageMode = DoublePageMode.OFF,
            currentPage = 2,
            pageCount = 3,
        )

        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                ReaderScreen(
                    uiState = state,
                    onBackClick = {},
                    onRetry = {},
                    onContainerSizeChanged = { _, _ -> },
                    onToggleHud = {},
                    onSetHudVisible = {},
                    onSetSettingsSheetVisible = {},
                    onCycleReadingMode = {},
                    onReaderModeChange = {},
                    onDoublePageModeChange = {},
                    onCoverOffsetChange = {},
                    onFitModeChange = {},
                    onBackgroundChange = {},
                    onVolumeKeysChange = {},
                    onShowPageCounterChange = {},
                    onSpreadSelected = {},
                    onGoToPage = {},
                    onVerticalVisiblePageChanged = {},
                    onNextPage = {},
                    onPreviousPage = {},
                    onOpenNextChapter = {},
                    onOpenPreviousChapter = {},
                    onAutoAdvanceNextChapter = { autoNextCount++ },
                    onRequestPage = {},
                )
            }
        }

        composeRule.onRoot().performTouchInput {
            swipeLeft(startX = right * 0.9f, endX = left * 0.1f, durationMillis = 200)
        }
        composeRule.waitForIdle()
        assertEquals(
            "Swiping past the last spread must immediately trigger auto-advance to next chapter",
            1,
            autoNextCount,
        )
    }

    @Test
    fun `chapter transition banner displays chapter title and auto-dismisses after delay`() {
        var dismissed = false
        val state = makeReadingState(
            readerMode = ReaderMode.LTR,
            doublePageMode = DoublePageMode.OFF,
            currentPage = 0,
            isHudVisible = false,
        ).copy(showChapterTransitionBanner = true)

        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                ReaderScreen(
                    uiState = state,
                    onBackClick = {},
                    onRetry = {},
                    onContainerSizeChanged = { _, _ -> },
                    onToggleHud = {},
                    onSetHudVisible = {},
                    onSetSettingsSheetVisible = {},
                    onCycleReadingMode = {},
                    onReaderModeChange = {},
                    onDoublePageModeChange = {},
                    onCoverOffsetChange = {},
                    onFitModeChange = {},
                    onBackgroundChange = {},
                    onVolumeKeysChange = {},
                    onShowPageCounterChange = {},
                    onSpreadSelected = {},
                    onGoToPage = {},
                    onVerticalVisiblePageChanged = {},
                    onNextPage = {},
                    onPreviousPage = {},
                    onOpenNextChapter = {},
                    onOpenPreviousChapter = {},
                    onDismissChapterTransitionBanner = { dismissed = true },
                    onRequestPage = {},
                )
            }
        }

        composeRule.onNodeWithText("Chapter 1").assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(2_100L)
        composeRule.waitForIdle()
        assertTrue("Chapter transition banner should auto-dismiss after 2 seconds", dismissed)
    }

    @Test
    fun `settings sheet shows Reset action when series overrides exist and invokes callback`() {
        var resetClicks = 0
        val state = makeReadingState(
            readerMode = ReaderMode.RTL,
            doublePageMode = DoublePageMode.OFF,
            currentPage = 0,
            isHudVisible = true,
        ).copy(
            isSettingsSheetVisible = true,
            hasSeriesOverrides = true,
        )

        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                ReaderScreen(
                    uiState = state,
                    onBackClick = {},
                    onRetry = {},
                    onContainerSizeChanged = { _, _ -> },
                    onToggleHud = {},
                    onSetHudVisible = {},
                    onSetSettingsSheetVisible = {},
                    onCycleReadingMode = {},
                    onReaderModeChange = {},
                    onDoublePageModeChange = {},
                    onCoverOffsetChange = {},
                    onFitModeChange = {},
                    onResetSeriesOverrides = { resetClicks++ },
                    onBackgroundChange = {},
                    onVolumeKeysChange = {},
                    onShowPageCounterChange = {},
                    onSpreadSelected = {},
                    onGoToPage = {},
                    onVerticalVisiblePageChanged = {},
                    onNextPage = {},
                    onPreviousPage = {},
                    onOpenNextChapter = {},
                    onOpenPreviousChapter = {},
                    onRequestPage = {},
                )
            }
        }

        val resetLabel = runBlocking { getString(Res.string.reader_settings_reset_overrides) }
        // Robolectric opens the scrollable sheet content offset from the top under
        // Material 3 1.5 (devices open at the top), so scroll the header into view first.
        composeRule.onNodeWithText(resetLabel).performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(1, resetClicks)
    }
}
