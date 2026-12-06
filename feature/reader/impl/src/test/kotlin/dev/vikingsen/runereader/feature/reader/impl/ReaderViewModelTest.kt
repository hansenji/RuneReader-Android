package dev.vikingsen.runereader.feature.reader.impl

import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.FitMode
import dev.vikingsen.runereader.core.model.KavitaImage
import dev.vikingsen.runereader.core.model.PageDimension
import dev.vikingsen.runereader.core.model.PageSource
import dev.vikingsen.runereader.core.model.ReaderBackground
import dev.vikingsen.runereader.core.model.ReaderChapterInfo
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.model.ReaderScreenTimeout
import dev.vikingsen.runereader.core.model.ReaderSpread
import dev.vikingsen.runereader.core.model.ReadingProgress
import dev.vikingsen.runereader.domain.repository.OfflineRepository
import dev.vikingsen.runereader.domain.repository.ReaderRepository
import dev.vikingsen.runereader.domain.repository.SettingsRepository
import dev.vikingsen.runereader.domain.usecase.ComputeReaderSpreadsUseCase
import dev.vikingsen.runereader.feature.reader.api.ChapterStartPosition
import dev.vikingsen.runereader.feature.reader.api.ReaderRoute
import dev.vikingsen.runereader.feature.reader.impl.di.featureReaderModule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.koin.core.parameter.parametersOf
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import okio.Path.Companion.toPath

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val readerRepository: ReaderRepository = mockk(relaxed = true)
    private val offlineRepository: OfflineRepository = mockk(relaxed = true)
    private val settingsRepository: SettingsRepository = mockk(relaxed = true)
    private val computeReaderSpreadsUseCase = ComputeReaderSpreadsUseCase()

    private fun stubDefaults(
        preferences: AppPreferences = AppPreferences(),
        initialProgress: ReadingProgress? = null,
    ) {
        every { settingsRepository.observePreferences() } returns flowOf(preferences)
        every { readerRepository.observeProgress(any(), any()) } returns flowOf(initialProgress)
        coEvery { readerRepository.saveProgress(any(), any()) } just runs
        every { offlineRepository.startPrefetch(any(), any()) } just runs
        coEvery { readerRepository.resolvePage(any(), any()) } answers {
            val info = firstArg<ReaderChapterInfo>()
            val page = secondArg<Int>()
            if (info.isLocal) {
                PageSource.LocalCbzArchive(
                    pageNumber = page,
                    localComicId = info.localComicId ?: 1L,
                    uri = info.localUri ?: "file:///comic.cbz",
                    entryName = "page_${page + 1}.jpg",
                )
            } else {
                PageSource.KavitaStream(pageNumber = page, chapterId = info.chapterId)
            }
        }
    }

    private fun kavitaChapterInfo(
        chapterId: Int = 101,
        format: ContentFormat = ContentFormat.ARCHIVE,
        pageCount: Int = 6,
        nextChapterId: Int? = 102,
        prevChapterId: Int? = 100,
        detectedReaderMode: ReaderMode? = null,
    ) = ReaderChapterInfo(
        chapterId = chapterId,
        seriesId = 10,
        volumeId = 20,
        libraryId = 30,
        seriesName = "Berserk",
        chapterTitle = "Chapter 1",
        format = format,
        pageCount = pageCount,
        pageDimensions = List(pageCount) { PageDimension(it, 800, 1200, isWide = false) },
        nextChapterId = nextChapterId,
        prevChapterId = prevChapterId,
        isLocal = false,
        detectedReaderMode = detectedReaderMode,
    )

    private fun localComicInfo(
        localComicId: Long = 42L,
        pageCount: Int = 5,
    ) = ReaderChapterInfo(
        chapterId = 0,
        seriesId = 0,
        volumeId = 0,
        libraryId = 0,
        seriesName = "My Local Comic",
        chapterTitle = "My Local Comic",
        format = ContentFormat.ARCHIVE,
        pageCount = pageCount,
        pageDimensions = List(pageCount) { PageDimension(it, 800, 1200, isWide = false) },
        nextChapterId = null,
        prevChapterId = null,
        isLocal = true,
        localComicId = localComicId,
        localUri = "file:///data/user/0/app/files/local_comics/test.cbz",
    )

    private fun createViewModel(route: ReaderRoute): ReaderViewModel = ReaderViewModel(
        route = route,
        readerRepository = readerRepository,
        offlineRepository = offlineRepository,
        settingsRepository = settingsRepository,
        computeReaderSpreadsUseCase = computeReaderSpreadsUseCase,
        clock = { 1_700_000_000_000L },
    )

    @Test
    fun `loads Kavita chapter, resumes saved progress, resolves pages, and starts prefetch`() = runTest {
        val info = kavitaChapterInfo(pageCount = 8)
        stubDefaults(
            preferences = AppPreferences(
                defaultReaderMode = ReaderMode.RTL,
                readerScreenTimeout = ReaderScreenTimeout.FIVE_MINUTES,
            ),
            initialProgress = ReadingProgress(
                id = "kavita_101",
                chapterId = 101,
                pageNum = 3,
                totalPages = 8,
                updatedAtEpochMs = 1000L,
            ),
        )
        coEvery { readerRepository.loadKavitaChapter(101, 10, 20, 30) } returns Result.success(info)

        val vm = createViewModel(ReaderRoute.KavitaChapter(101, 10, 20, 30))
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        val state = vm.uiState.value as ReaderUiState.Reading
        assertEquals(info, state.chapterInfo)
        assertEquals(3, state.currentPage)
        assertEquals(ReaderMode.RTL, state.settings.readerMode)
        assertEquals(ReaderScreenTimeout.FIVE_MINUTES, state.settings.screenTimeout)
        assertTrue(state.resolvedPages[3] is PageSource.KavitaStream)
        verify { offlineRepository.startPrefetch(info, 3) }
        collectJob.cancel()
    }

    @Test
    fun `loads local CBZ chapter and resolves LocalCbzArchive page sources`() = runTest {
        val info = localComicInfo(localComicId = 42L, pageCount = 5)
        stubDefaults(
            initialProgress = ReadingProgress(
                id = "local_42",
                localComicId = 42L,
                pageNum = 2,
                totalPages = 5,
                updatedAtEpochMs = 1000L,
            ),
        )
        coEvery { readerRepository.loadLocalComic(42L) } returns Result.success(info)

        val vm = createViewModel(ReaderRoute.LocalComic(42L))
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        val state = vm.uiState.value as ReaderUiState.Reading
        assertTrue(state.chapterInfo.isLocal)
        assertEquals(2, state.currentPage)
        val source = state.resolvedPages[2] as PageSource.LocalCbzArchive
        assertEquals(42L, source.localComicId)
        assertEquals("page_3.jpg", source.entryName)
        collectJob.cancel()
    }

    @Test
    fun `EPUB format is gated to Coming Soon UnsupportedFormat state`() = runTest {
        val epubInfo = kavitaChapterInfo(chapterId = 200, format = ContentFormat.EPUB, pageCount = 0)
        stubDefaults()
        coEvery { readerRepository.loadKavitaChapter(200, 10, 20, 30) } returns Result.success(epubInfo)

        val vm = createViewModel(ReaderRoute.KavitaChapter(200, 10, 20, 30))
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        val state = vm.uiState.value as ReaderUiState.UnsupportedFormat
        assertEquals(ContentFormat.EPUB, state.format)
        assertEquals("Berserk", state.seriesName)
        verify(exactly = 0) { offlineRepository.startPrefetch(any(), any()) }
        collectJob.cancel()
    }

    @Test
    fun `LTR, RTL, VERTICAL, and Double-Page Spread transitions preserve currentPage and map spreadIndexForPage`() = runTest {
        val info = kavitaChapterInfo(pageCount = 6)
        stubDefaults(
            preferences = AppPreferences(
                defaultReaderMode = ReaderMode.LTR,
                defaultDoublePageMode = DoublePageMode.AUTO,
                coverOffsetEnabled = true,
            ),
        )
        coEvery { readerRepository.loadKavitaChapter(101, 10, 20, 30) } returns Result.success(info)

        val vm = createViewModel(ReaderRoute.KavitaChapter(101, 10, 20, 30))
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        // Navigate to page 2 in portrait LTR
        vm.goToPage(2)
        advanceUntilIdle()
        var state = vm.uiState.value as ReaderUiState.Reading
        assertEquals(2, state.currentPage)
        assertEquals(2, state.currentSpreadIndex)
        assertFalse(state.isDoublePageActive)

        // Rotate to landscape -> Double-page spreads active with cover offset:
        // [Single(0), Double(1, 2), Double(3, 4), Single(5)]
        vm.onContainerSizeChanged(widthPx = 1920, heightPx = 1080)
        advanceUntilIdle()
        state = vm.uiState.value as ReaderUiState.Reading
        assertTrue(state.isDoublePageActive)
        assertEquals(2, state.currentPage)
        assertEquals(1, state.currentSpreadIndex)
        assertEquals(ReaderSpread.Double(1, 2), state.currentSpread)

        // Toggle cover offset off -> [Double(0, 1), Double(2, 3), Double(4, 5)]
        vm.setCoverOffsetEnabled(false)
        advanceUntilIdle()
        state = vm.uiState.value as ReaderUiState.Reading
        assertEquals(2, state.currentPage)
        assertEquals(1, state.currentSpreadIndex)
        assertEquals(ReaderSpread.Double(2, 3), state.currentSpread)

        // Switch to RTL -> preserves currentPage & double spread
        vm.setReaderMode(ReaderMode.RTL)
        advanceUntilIdle()
        state = vm.uiState.value as ReaderUiState.Reading
        assertEquals(ReaderMode.RTL, state.settings.readerMode)
        assertEquals(2, state.currentPage)
        assertEquals(1, state.currentSpreadIndex)

        // Switch to VERTICAL -> suppresses double-page spread and preserves currentPage
        vm.setReaderMode(ReaderMode.VERTICAL)
        advanceUntilIdle()
        state = vm.uiState.value as ReaderUiState.Reading
        assertEquals(ReaderMode.VERTICAL, state.settings.readerMode)
        assertFalse(state.isDoublePageActive)
        assertEquals(6, state.spreads.size)
        assertEquals(2, state.currentPage)
        assertEquals(2, state.currentSpreadIndex)

        // Rotate back to portrait & switch to LTR -> preserves page 2
        vm.onContainerSizeChanged(widthPx = 1080, heightPx = 1920)
        vm.setReaderMode(ReaderMode.LTR)
        advanceUntilIdle()
        state = vm.uiState.value as ReaderUiState.Reading
        assertFalse(state.isDoublePageActive)
        assertEquals(2, state.currentPage)
        assertEquals(2, state.currentSpreadIndex)

        collectJob.cancel()
    }

    @Test
    fun `nextPage at last spread immediately auto-advances to next chapter at FIRST_PAGE with banner`() = runTest {
        val info = kavitaChapterInfo(
            chapterId = 101,
            pageCount = 3,
            prevChapterId = 100,
            nextChapterId = 102,
        )
        stubDefaults(preferences = AppPreferences(defaultDoublePageMode = DoublePageMode.OFF))
        coEvery { readerRepository.loadKavitaChapter(101, 10, 20, 30) } returns Result.success(info)

        val vm = createViewModel(ReaderRoute.KavitaChapter(101, 10, 20, 30))
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        // Advance to last page (2), then call nextPage -> immediately emits OpenChapter(102)
        vm.goToPage(2)
        advanceUntilIdle()
        vm.nextPage()
        vm.nextPage() // Guard: duplicate trigger while transitioning must not emit twice
        advanceUntilIdle()

        val effect = vm.effects.first()
        assertEquals(
            ReaderEffect.OpenChapter(
                chapterId = 102,
                seriesId = 10,
                volumeId = 20,
                libraryId = 30,
                startPosition = ChapterStartPosition.FIRST_PAGE,
                showTransitionBanner = true,
            ),
            effect,
        )

        collectJob.cancel()
    }

    @Test
    fun `previousPage at first spread immediately auto-advances to previous chapter at LAST_PAGE with banner`() = runTest {
        val info = kavitaChapterInfo(
            chapterId = 101,
            pageCount = 3,
            prevChapterId = 100,
            nextChapterId = 102,
        )
        stubDefaults(preferences = AppPreferences(defaultDoublePageMode = DoublePageMode.OFF))
        coEvery { readerRepository.loadKavitaChapter(101, 10, 20, 30) } returns Result.success(info)

        val vm = createViewModel(ReaderRoute.KavitaChapter(101, 10, 20, 30))
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        vm.previousPage()
        advanceUntilIdle()

        val effect = vm.effects.first()
        assertEquals(
            ReaderEffect.OpenChapter(
                chapterId = 100,
                seriesId = 10,
                volumeId = 20,
                libraryId = 30,
                startPosition = ChapterStartPosition.LAST_PAGE,
                showTransitionBanner = true,
            ),
            effect,
        )

        collectJob.cancel()
    }

    @Test
    fun `KavitaChapter startPosition FIRST_PAGE and LAST_PAGE override saved progress and show banner`() = runTest {
        val info = kavitaChapterInfo(chapterId = 101, pageCount = 8)
        stubDefaults(
            initialProgress = ReadingProgress(
                id = "kavita_101",
                chapterId = 101,
                pageNum = 3,
                totalPages = 8,
                updatedAtEpochMs = 1000L,
            ),
        )
        coEvery { readerRepository.loadKavitaChapter(101, 10, 20, 30) } returns Result.success(info)

        val prevVm = createViewModel(
            ReaderRoute.KavitaChapter(
                chapterId = 101,
                seriesId = 10,
                volumeId = 20,
                libraryId = 30,
                startPosition = ChapterStartPosition.LAST_PAGE,
                showTransitionBanner = true,
            ),
        )
        val prevJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            prevVm.uiState.collect {}
        }
        advanceUntilIdle()
        val prevState = prevVm.uiState.value as ReaderUiState.Reading
        assertEquals(7, prevState.currentPage)
        assertTrue(prevState.showChapterTransitionBanner)
        prevVm.dismissChapterTransitionBanner()
        advanceUntilIdle()
        assertFalse((prevVm.uiState.value as ReaderUiState.Reading).showChapterTransitionBanner)
        prevJob.cancel()

        val nextVm = createViewModel(
            ReaderRoute.KavitaChapter(
                chapterId = 101,
                seriesId = 10,
                volumeId = 20,
                libraryId = 30,
                startPosition = ChapterStartPosition.FIRST_PAGE,
                showTransitionBanner = true,
            ),
        )
        val nextJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            nextVm.uiState.collect {}
        }
        advanceUntilIdle()
        val nextState = nextVm.uiState.value as ReaderUiState.Reading
        assertEquals(0, nextState.currentPage)
        assertTrue(nextState.showChapterTransitionBanner)
        nextJob.cancel()
    }

    @Test
    fun `bounds stay clamped when prevChapterId and nextChapterId are null`() = runTest {
        val info = localComicInfo(localComicId = 7L, pageCount = 2)
        stubDefaults(preferences = AppPreferences(defaultDoublePageMode = DoublePageMode.OFF))
        coEvery { readerRepository.loadLocalComic(7L) } returns Result.success(info)

        val vm = createViewModel(ReaderRoute.LocalComic(7L))
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        vm.previousPage()
        advanceUntilIdle()
        var state = vm.uiState.value as ReaderUiState.Reading
        assertEquals(0, state.currentPage)

        vm.nextPage()
        vm.nextPage()
        advanceUntilIdle()
        state = vm.uiState.value as ReaderUiState.Reading
        assertEquals(1, state.currentPage)

        collectJob.cancel()
    }

    @Test
    fun `progress persists on page turn and flushes immediately on last page and stop`() = runTest {
        val info = kavitaChapterInfo(chapterId = 101, pageCount = 4)
        stubDefaults(preferences = AppPreferences(defaultDoublePageMode = DoublePageMode.OFF))
        coEvery { readerRepository.loadKavitaChapter(101, 10, 20, 30) } returns Result.success(info)

        val vm = createViewModel(ReaderRoute.KavitaChapter(101, 10, 20, 30))
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        val savedProgressSlot = slot<ReadingProgress>()
        val immediateSlot = slot<Boolean>()
        coEvery { readerRepository.saveProgress(capture(savedProgressSlot), capture(immediateSlot)) } just runs

        // Turn to page 1 (non-final -> immediate = false)
        vm.nextPage()
        advanceUntilIdle()
        assertEquals(1, savedProgressSlot.captured.pageNum)
        assertFalse(savedProgressSlot.captured.isCompleted)
        assertFalse(immediateSlot.captured)
        verify { offlineRepository.startPrefetch(info, 1) }

        // Jump to final page 3 (final -> isCompleted = true, immediate = true)
        vm.goToPage(3)
        advanceUntilIdle()
        assertEquals(3, savedProgressSlot.captured.pageNum)
        assertTrue(savedProgressSlot.captured.isCompleted)
        assertTrue(immediateSlot.captured)

        // Stop flushes immediately
        vm.onReaderStop()
        advanceUntilIdle()
        coVerify(atLeast = 2) { readerRepository.saveProgress(any(), immediate = true) }

        collectJob.cancel()
    }

    @Test
    fun `session settings updates apply immediately without overwriting currentPage`() = runTest {
        val info = kavitaChapterInfo(pageCount = 4)
        stubDefaults()
        coEvery { readerRepository.loadKavitaChapter(101, 10, 20, 30) } returns Result.success(info)

        val vm = createViewModel(ReaderRoute.KavitaChapter(101, 10, 20, 30))
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        vm.setFitMode(FitMode.WIDTH)
        vm.setBackground(ReaderBackground.DARK_BG)
        vm.setScreenTimeout(ReaderScreenTimeout.NEVER)
        vm.setVolumeKeysEnabled(true)
        vm.setShowPageCounterWhenHudHidden(false)
        vm.setDoublePageMode(DoublePageMode.ALWAYS)
        advanceUntilIdle()

        val state = vm.uiState.value as ReaderUiState.Reading
        assertEquals(FitMode.WIDTH, state.settings.fitMode)
        assertEquals(ReaderBackground.DARK_BG, state.settings.background)
        assertEquals(ReaderScreenTimeout.NEVER, state.settings.screenTimeout)
        assertTrue(state.settings.volumeKeysEnabled)
        assertFalse(state.settings.showPageCounterWhenHudHidden)
        assertTrue(state.isDoublePageActive)
        collectJob.cancel()
    }

    @Test
    fun `coil model mapping follows SPEC 4_1 contract`() {
        val localFile = PageSource.LocalFile(pageNumber = 0, filePath = "/tmp/page0.jpg")
        assertEquals("/tmp/page0.jpg".toPath(), localFile.toCoilModel())

        val kavitaStream = PageSource.KavitaStream(pageNumber = 4, chapterId = 99)
        assertEquals(KavitaImage.ReaderPage(chapterId = 99, page = 4), kavitaStream.toCoilModel())

        val cbz = PageSource.LocalCbzArchive(
            pageNumber = 2,
            localComicId = 5L,
            uri = "content://test/comic.cbz",
            entryName = "003.png",
        )
        assertEquals(cbz, cbz.toCoilModel())

        val kavitaInfo = kavitaChapterInfo(chapterId = 99)
        assertEquals(
            KavitaImage.ReaderThumbnail(chapterId = 99, page = 1),
            resolveScrubberPreviewModel(kavitaInfo, 1, emptyMap()),
        )

        val localInfo = localComicInfo(localComicId = 5L)
        assertEquals(
            cbz,
            resolveScrubberPreviewModel(localInfo, 2, mapOf(2 to cbz)),
        )
    }

    @Test
    fun `featureReaderModule resolves ReaderViewModel with route parameter`() = runTest {
        stubDefaults()
        coEvery { readerRepository.loadKavitaChapter(101, 10, 20, 30) } returns Result.success(kavitaChapterInfo())

        val koinApp = koinApplication {
            modules(
                module {
                    single { readerRepository }
                    single { offlineRepository }
                    single { settingsRepository }
                    single { computeReaderSpreadsUseCase }
                },
                featureReaderModule,
            )
        }
        try {
            val route = ReaderRoute.KavitaChapter(101, 10, 20, 30)
            val vm = koinApp.koin.get<ReaderViewModel> { parametersOf(route) }
            val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.uiState.collect {}
            }
            advanceUntilIdle()
            assertTrue(vm.uiState.value is ReaderUiState.Reading)
            coVerify { readerRepository.loadKavitaChapter(101, 10, 20, 30) }
            collectJob.cancel()
        } finally {
            koinApp.close()
        }
    }

    @Test
    fun `applies detectedReaderMode over default preference and preserves manual override on retry`() = runTest {
        val info = kavitaChapterInfo(detectedReaderMode = ReaderMode.RTL)
        stubDefaults(preferences = AppPreferences(defaultReaderMode = ReaderMode.LTR))
        coEvery { readerRepository.loadKavitaChapter(101, 10, 20, 30) } returns Result.success(info)

        val vm = createViewModel(ReaderRoute.KavitaChapter(101, 10, 20, 30))
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        val initial = vm.uiState.value as ReaderUiState.Reading
        assertEquals(ReaderMode.RTL, initial.settings.readerMode)

        // Manual override should stick even if retry reloads chapter
        vm.setReaderMode(ReaderMode.VERTICAL)
        vm.retry()
        advanceUntilIdle()

        val afterRetry = vm.uiState.value as ReaderUiState.Reading
        assertEquals(ReaderMode.VERTICAL, afterRetry.settings.readerMode)
        collectJob.cancel()
    }

    @Test
    fun `falls back to defaultReaderMode when detectedReaderMode is null`() = runTest {
        val info = kavitaChapterInfo(detectedReaderMode = null)
        stubDefaults(preferences = AppPreferences(defaultReaderMode = ReaderMode.RTL))
        coEvery { readerRepository.loadKavitaChapter(101, 10, 20, 30) } returns Result.success(info)

        val vm = createViewModel(ReaderRoute.KavitaChapter(101, 10, 20, 30))
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        val state = vm.uiState.value as ReaderUiState.Reading
        assertEquals(ReaderMode.RTL, state.settings.readerMode)
        collectJob.cancel()
    }
}
