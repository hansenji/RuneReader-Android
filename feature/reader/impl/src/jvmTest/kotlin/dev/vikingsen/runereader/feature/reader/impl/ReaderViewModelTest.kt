package dev.vikingsen.runereader.feature.reader.impl

import dev.vikingsen.runereader.core.epub.EpubBlock
import dev.vikingsen.runereader.core.epub.EpubBook
import dev.vikingsen.runereader.core.epub.EpubChapterContent
import dev.vikingsen.runereader.core.epub.EpubDocumentParser
import dev.vikingsen.runereader.core.epub.EpubInline
import dev.vikingsen.runereader.core.epub.EpubLocator
import dev.vikingsen.runereader.core.epub.EpubMetadata
import dev.vikingsen.runereader.core.epub.EpubSpineItem
import dev.vikingsen.runereader.core.epub.EpubTocEntry
import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.EpubFontFamily
import dev.vikingsen.runereader.core.model.EpubLayoutMode
import dev.vikingsen.runereader.core.model.EpubTextAlign
import dev.vikingsen.runereader.core.model.EpubTheme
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
import dev.vikingsen.runereader.core.model.SeriesReaderOverride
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
    private val epubParser: EpubDocumentParser = mockk(relaxed = true)

    private fun stubDefaults(
        preferences: AppPreferences = AppPreferences(),
        initialProgress: ReadingProgress? = null,
        initialOverride: SeriesReaderOverride? = null,
    ) {
        every { settingsRepository.observePreferences() } returns flowOf(preferences)
        every { readerRepository.observeProgress(any(), any(), any()) } returns flowOf(initialProgress)
        coEvery { readerRepository.getSeriesReaderOverride(any(), any(), any()) } returns initialOverride
        coEvery { readerRepository.saveSeriesReaderOverride(any()) } just runs
        coEvery { readerRepository.clearSeriesReaderOverride(any(), any(), any()) } just runs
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
                PageSource.KavitaStream(
                    pageNumber = page,
                    serverId = info.serverId ?: "default",
                    chapterId = info.chapterId,
                )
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
        serverId: String = "default",
    ) = ReaderChapterInfo(
        serverId = serverId,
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
        epubParser = epubParser,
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
        coEvery { readerRepository.loadKavitaChapter("default", 101, 10, 20, 30) } returns Result.success(info)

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
    fun `UNKNOWN format is gated to Coming Soon UnsupportedFormat state`() = runTest {
        val unknownInfo = kavitaChapterInfo(chapterId = 200, format = ContentFormat.UNKNOWN, pageCount = 0)
        stubDefaults()
        coEvery { readerRepository.loadKavitaChapter("default", 200, 10, 20, 30) } returns Result.success(unknownInfo)

        val vm = createViewModel(ReaderRoute.KavitaChapter(200, 10, 20, 30))
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        val state = vm.uiState.value as ReaderUiState.UnsupportedFormat
        assertEquals(ContentFormat.UNKNOWN, state.format)
        assertEquals("Berserk", state.seriesName)
        verify(exactly = 0) { offlineRepository.startPrefetch(any(), any()) }
        collectJob.cancel()
    }

    @Test
    fun `PDF format loads into Reading state and resolves PdfPage sources`() = runTest {
        val pdfInfo = kavitaChapterInfo(chapterId = 201, format = ContentFormat.PDF, pageCount = 4)
        stubDefaults()
        coEvery { readerRepository.loadKavitaChapter("default", 201, 10, 20, 30) } returns Result.success(pdfInfo)
        coEvery { readerRepository.resolvePage(any(), any()) } answers {
            val page = secondArg<Int>()
            PageSource.PdfPage(pageNumber = page, documentId = -201L, uri = "/cache/201/chapter.pdf")
        }

        val vm = createViewModel(ReaderRoute.KavitaChapter(201, 10, 20, 30))
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        val state = vm.uiState.value as ReaderUiState.Reading
        assertEquals(ContentFormat.PDF, state.chapterInfo.format)
        assertEquals(4, state.chapterInfo.pageCount)
        val source = state.resolvedPages[0] as PageSource.PdfPage
        assertEquals(-201L, source.documentId)
        assertEquals("/cache/201/chapter.pdf", source.uri)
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
        coEvery { readerRepository.loadKavitaChapter("default", 101, 10, 20, 30) } returns Result.success(info)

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
        coEvery { readerRepository.loadKavitaChapter("default", 101, 10, 20, 30) } returns Result.success(info)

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
        coEvery { readerRepository.loadKavitaChapter("default", 101, 10, 20, 30) } returns Result.success(info)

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
        coEvery { readerRepository.loadKavitaChapter("default", 101, 10, 20, 30) } returns Result.success(info)

        val prevVm = createViewModel(
            ReaderRoute.KavitaChapter(
                serverId = "default",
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
                serverId = "default",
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
        coEvery { readerRepository.loadKavitaChapter("default", 101, 10, 20, 30) } returns Result.success(info)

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
        coEvery { readerRepository.loadKavitaChapter("default", 101, 10, 20, 30) } returns Result.success(info)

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

        val kavitaStream = PageSource.KavitaStream(pageNumber = 4, serverId = "default", chapterId = 99)
        assertEquals(KavitaImage.ReaderPage(serverId = "default", chapterId = 99, page = 4), kavitaStream.toCoilModel())

        val cbz = PageSource.LocalCbzArchive(
            pageNumber = 2,
            localComicId = 5L,
            uri = "content://test/comic.cbz",
            entryName = "003.png",
        )
        assertEquals(cbz, cbz.toCoilModel())

        val pdf = PageSource.PdfPage(
            pageNumber = 1,
            documentId = -201L,
            uri = "/cache/201/chapter.pdf",
        )
        assertEquals(pdf, pdf.toCoilModel())

        val kavitaPdfInfo = kavitaChapterInfo(chapterId = 201, format = ContentFormat.PDF)
        assertEquals(
            pdf,
            resolveScrubberPreviewModel(kavitaPdfInfo, 1, mapOf(1 to pdf)),
        )

        val kavitaInfo = kavitaChapterInfo(chapterId = 99)
        assertEquals(
            KavitaImage.ReaderThumbnail(serverId = "default", chapterId = 99, page = 1),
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
        coEvery { readerRepository.loadKavitaChapter("default", 101, 10, 20, 30) } returns Result.success(kavitaChapterInfo())

        val koinApp = koinApplication {
            modules(
                module {
                    single { readerRepository }
                    single { offlineRepository }
                    single { settingsRepository }
                    single { computeReaderSpreadsUseCase }
                    single { epubParser }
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
            coVerify { readerRepository.loadKavitaChapter("default", 101, 10, 20, 30) }
            collectJob.cancel()
        } finally {
            koinApp.close()
        }
    }

    @Test
    fun `applies detectedReaderMode over default preference and preserves manual override on retry`() = runTest {
        val info = kavitaChapterInfo(detectedReaderMode = ReaderMode.RTL)
        stubDefaults(preferences = AppPreferences(defaultReaderMode = ReaderMode.LTR))
        coEvery { readerRepository.loadKavitaChapter("default", 101, 10, 20, 30) } returns Result.success(info)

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
        coEvery { readerRepository.loadKavitaChapter("default", 101, 10, 20, 30) } returns Result.success(info)

        val vm = createViewModel(ReaderRoute.KavitaChapter(101, 10, 20, 30))
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        val state = vm.uiState.value as ReaderUiState.Reading
        assertEquals(ReaderMode.RTL, state.settings.readerMode)
        collectJob.cancel()
    }

    @Test
    fun `persisted series override takes precedence over detectedReaderMode and global defaults`() = runTest {
        val info = kavitaChapterInfo(detectedReaderMode = ReaderMode.RTL)
        stubDefaults(
            preferences = AppPreferences(
                defaultReaderMode = ReaderMode.LTR,
                defaultFitMode = FitMode.SCREEN,
                defaultDoublePageMode = DoublePageMode.AUTO,
                coverOffsetEnabled = true,
            ),
            initialOverride = SeriesReaderOverride(
                id = "kavita_series_10",
                seriesId = 10,
                readerMode = ReaderMode.VERTICAL,
                fitMode = FitMode.WIDTH,
                doublePageMode = DoublePageMode.OFF,
                coverOffsetEnabled = false,
            ),
        )
        coEvery { readerRepository.loadKavitaChapter("default", 101, 10, 20, 30) } returns Result.success(info)

        val vm = createViewModel(ReaderRoute.KavitaChapter(101, 10, 20, 30))
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        val state = vm.uiState.value as ReaderUiState.Reading
        assertTrue(state.hasSeriesOverrides)
        assertEquals(ReaderMode.VERTICAL, state.settings.readerMode)
        assertEquals(FitMode.WIDTH, state.settings.fitMode)
        assertEquals(DoublePageMode.OFF, state.settings.doublePageMode)
        assertFalse(state.settings.coverOffsetEnabled)
        collectJob.cancel()
    }

    @Test
    fun `partial series override preserves detectedReaderMode and global defaults for unset fields`() = runTest {
        val info = kavitaChapterInfo(detectedReaderMode = ReaderMode.RTL)
        stubDefaults(
            preferences = AppPreferences(
                defaultReaderMode = ReaderMode.LTR,
                defaultFitMode = FitMode.SCREEN,
                defaultDoublePageMode = DoublePageMode.ALWAYS,
                coverOffsetEnabled = true,
            ),
            initialOverride = SeriesReaderOverride(
                id = "kavita_series_10",
                seriesId = 10,
                fitMode = FitMode.HEIGHT,
                coverOffsetEnabled = false,
            ),
        )
        coEvery { readerRepository.loadKavitaChapter("default", 101, 10, 20, 30) } returns Result.success(info)

        val vm = createViewModel(ReaderRoute.KavitaChapter(101, 10, 20, 30))
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        val state = vm.uiState.value as ReaderUiState.Reading
        assertTrue(state.hasSeriesOverrides)
        assertEquals(ReaderMode.RTL, state.settings.readerMode) // from detectedReaderMode
        assertEquals(FitMode.HEIGHT, state.settings.fitMode) // from override
        assertEquals(DoublePageMode.ALWAYS, state.settings.doublePageMode) // from global defaults
        assertFalse(state.settings.coverOffsetEnabled) // from override
        collectJob.cancel()
    }

    @Test
    fun `layout setters persist per-series override while session-only setters do not`() = runTest {
        val info = kavitaChapterInfo(detectedReaderMode = ReaderMode.LTR)
        stubDefaults()
        coEvery { readerRepository.loadKavitaChapter("default", 101, 10, 20, 30) } returns Result.success(info)

        val savedOverrides = mutableListOf<SeriesReaderOverride>()
        coEvery { readerRepository.saveSeriesReaderOverride(capture(savedOverrides)) } just runs

        val vm = createViewModel(ReaderRoute.KavitaChapter(101, 10, 20, 30))
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        // Session-only preferences must NOT create a series override
        vm.setBackground(ReaderBackground.DARK_BG)
        vm.setScreenTimeout(ReaderScreenTimeout.TEN_MINUTES)
        vm.setVolumeKeysEnabled(true)
        vm.setShowPageCounterWhenHudHidden(false)
        advanceUntilIdle()

        assertTrue(savedOverrides.isEmpty())
        assertFalse((vm.uiState.value as ReaderUiState.Reading).hasSeriesOverrides)

        // Per-series layout overrides persist cumulatively
        vm.setReaderMode(ReaderMode.RTL)
        vm.setFitMode(FitMode.WIDTH)
        vm.setDoublePageMode(DoublePageMode.ALWAYS)
        vm.setCoverOffsetEnabled(false)
        advanceUntilIdle()

        assertEquals(4, savedOverrides.size)
        val latest = savedOverrides.last()
        assertEquals("kavita_default_series_10", latest.id)
        assertEquals(10, latest.seriesId)
        assertEquals(null, latest.localComicId)
        assertEquals(ReaderMode.RTL, latest.readerMode)
        assertEquals(FitMode.WIDTH, latest.fitMode)
        assertEquals(DoublePageMode.ALWAYS, latest.doublePageMode)
        assertEquals(false, latest.coverOffsetEnabled)
        assertEquals(1_700_000_000_000L, latest.updatedAtEpochMs)
        assertTrue((vm.uiState.value as ReaderUiState.Reading).hasSeriesOverrides)
        collectJob.cancel()
    }

    @Test
    fun `resetSeriesOverrides clears persisted override and restores detected and default settings`() = runTest {
        val info = kavitaChapterInfo(detectedReaderMode = ReaderMode.RTL)
        stubDefaults(
            preferences = AppPreferences(
                defaultReaderMode = ReaderMode.LTR,
                defaultFitMode = FitMode.SCREEN,
                defaultDoublePageMode = DoublePageMode.AUTO,
                coverOffsetEnabled = true,
            ),
            initialOverride = SeriesReaderOverride(
                id = "kavita_series_10",
                seriesId = 10,
                readerMode = ReaderMode.VERTICAL,
                fitMode = FitMode.WIDTH,
                doublePageMode = DoublePageMode.OFF,
                coverOffsetEnabled = false,
            ),
        )
        coEvery { readerRepository.loadKavitaChapter("default", 101, 10, 20, 30) } returns Result.success(info)

        val vm = createViewModel(ReaderRoute.KavitaChapter(101, 10, 20, 30))
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        vm.setBackground(ReaderBackground.DARK_BG)
        vm.resetSeriesOverrides()
        advanceUntilIdle()

        val state = vm.uiState.value as ReaderUiState.Reading
        assertFalse(state.hasSeriesOverrides)
        assertEquals(ReaderMode.RTL, state.settings.readerMode)
        assertEquals(FitMode.SCREEN, state.settings.fitMode)
        assertEquals(DoublePageMode.AUTO, state.settings.doublePageMode)
        assertTrue(state.settings.coverOffsetEnabled)
        assertEquals(ReaderBackground.DARK_BG, state.settings.background)
        coVerify(exactly = 1) {
            readerRepository.clearSeriesReaderOverride(serverId = "default", seriesId = 10, localComicId = null)
        }
        collectJob.cancel()
    }

    @Test
    fun `local comic overrides persist and clear keyed by localComicId`() = runTest {
        val info = localComicInfo(localComicId = 42L)
        stubDefaults()
        coEvery { readerRepository.loadLocalComic(42L) } returns Result.success(info)

        val savedSlot = slot<SeriesReaderOverride>()
        coEvery { readerRepository.saveSeriesReaderOverride(capture(savedSlot)) } just runs

        val vm = createViewModel(ReaderRoute.LocalComic(42L))
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        vm.setFitMode(FitMode.HEIGHT)
        advanceUntilIdle()

        assertEquals("local_42", savedSlot.captured.id)
        assertEquals(null, savedSlot.captured.seriesId)
        assertEquals(42L, savedSlot.captured.localComicId)
        assertEquals(FitMode.HEIGHT, savedSlot.captured.fitMode)

        vm.resetSeriesOverrides()
        advanceUntilIdle()
        coVerify(exactly = 1) {
            readerRepository.clearSeriesReaderOverride(serverId = null, seriesId = null, localComicId = 42L)
        }
        collectJob.cancel()
    }

    @Test
    fun `autoAdvanceToNextChapter marks chapter completed even when currentPage is before last page`() = runTest {
        val info = kavitaChapterInfo(chapterId = 101, pageCount = 5, nextChapterId = 102)
        stubDefaults(preferences = AppPreferences(defaultReaderMode = ReaderMode.VERTICAL))
        coEvery { readerRepository.loadKavitaChapter("default", 101, 10, 20, 30) } returns Result.success(info)

        val vm = createViewModel(ReaderRoute.KavitaChapter(101, 10, 20, 30))
        val effects = mutableListOf<ReaderEffect>()
        val stateJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        val effectsJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.effects.collect { effects += it }
        }
        advanceUntilIdle()

        val savedProgressSlot = slot<ReadingProgress>()
        val immediateSlot = slot<Boolean>()
        coEvery { readerRepository.saveProgress(capture(savedProgressSlot), capture(immediateSlot)) } just runs

        // Simulate webtoon viewport centered on page 3 (second-to-last) before pulling past bottom
        vm.onVerticalVisiblePageChanged(3)
        advanceUntilIdle()
        assertFalse(savedProgressSlot.captured.isCompleted)

        vm.autoAdvanceToNextChapter()
        advanceUntilIdle()

        assertEquals(4, savedProgressSlot.captured.pageNum)
        assertTrue(savedProgressSlot.captured.isCompleted)
        assertTrue(immediateSlot.captured)
        assertEquals(
            ReaderEffect.OpenChapter(
                chapterId = 102,
                seriesId = 10,
                volumeId = 20,
                libraryId = 30,
                startPosition = ChapterStartPosition.FIRST_PAGE,
                showTransitionBanner = true,
            ),
            effects.single(),
        )

        effectsJob.cancel()
        stateJob.cancel()
    }

    @Test
    fun `manual openNextChapter mid-chapter does not mark chapter completed`() = runTest {
        val info = kavitaChapterInfo(chapterId = 101, pageCount = 5, nextChapterId = 102)
        stubDefaults(preferences = AppPreferences(defaultDoublePageMode = DoublePageMode.OFF))
        coEvery { readerRepository.loadKavitaChapter("default", 101, 10, 20, 30) } returns Result.success(info)

        val vm = createViewModel(ReaderRoute.KavitaChapter(101, 10, 20, 30))
        val stateJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        val savedProgressSlot = slot<ReadingProgress>()
        val immediateSlot = slot<Boolean>()
        coEvery { readerRepository.saveProgress(capture(savedProgressSlot), capture(immediateSlot)) } just runs

        vm.goToPage(1)
        advanceUntilIdle()
        vm.openNextChapter()
        advanceUntilIdle()

        assertEquals(1, savedProgressSlot.captured.pageNum)
        assertFalse(savedProgressSlot.captured.isCompleted)
        assertTrue(immediateSlot.captured)

        stateJob.cancel()
    }

    // ---- EPUB Reader Tests ----

    private fun sampleEpubBook(uri: String = "file:///books/novel.epub") = EpubBook(
        uri = uri,
        metadata = EpubMetadata(title = "Spice and Wolf Vol. 1", authors = listOf("Isuna Hasekura")),
        spine = listOf(
            EpubSpineItem(index = 0, id = "ch1", href = "OEBPS/ch1.xhtml", title = "Prologue"),
            EpubSpineItem(index = 1, id = "ch2", href = "OEBPS/ch2.xhtml", title = "Chapter 1"),
        ),
        toc = listOf(
            EpubTocEntry(title = "Prologue", href = "OEBPS/ch1.xhtml", spineIndex = 0),
            EpubTocEntry(title = "Chapter 1", href = "OEBPS/ch2.xhtml", fragment = "sec2", spineIndex = 1),
        ),
        rootDirectory = "OEBPS",
    )

    private fun sampleEpubChapter(
        spineIndex: Int = 0,
        href: String = "OEBPS/ch1.xhtml",
        title: String = "Prologue",
    ) = EpubChapterContent(
        spineIndex = spineIndex,
        href = href,
        title = title,
        blocks = listOf(
            EpubBlock.Heading(
                blockIndex = 0,
                level = 1,
                inlines = listOf(EpubInline.Text(title)),
                elementId = "title",
                xpathHint = "//body/h1[1]",
            ),
            EpubBlock.Paragraph(
                blockIndex = 1,
                inlines = listOf(EpubInline.Text("First paragraph text.")),
                elementId = "p1",
                xpathHint = "//body/p[1]",
            ),
            EpubBlock.Paragraph(
                blockIndex = 2,
                inlines = listOf(EpubInline.Text("Second paragraph text.")),
                elementId = "sec2",
                xpathHint = "//body/p[2]",
            ),
        ),
        footnotes = mapOf(
            "fn1" to listOf(
                EpubBlock.Paragraph(
                    blockIndex = 0,
                    inlines = listOf(EpubInline.Text("Footnote explanation.")),
                ),
            ),
        ),
        anchorToBlockIndex = mapOf("title" to 0, "p1" to 1, "sec2" to 2),
    )

    private fun epubChapterInfo(
        chapterId: Int = 301,
        prevChapterId: Int? = 300,
        nextChapterId: Int? = 302,
    ) = kavitaChapterInfo(
        chapterId = chapterId,
        format = ContentFormat.EPUB,
        pageCount = 2,
        prevChapterId = prevChapterId,
        nextChapterId = nextChapterId,
    ).copy(localUri = "file:///books/novel.epub")

    @Test
    fun `EPUB loads book, restores local locator, and persists combined locator on position change`() = runTest {
        val info = epubChapterInfo()
        val book = sampleEpubBook()
        val ch2 = sampleEpubChapter(spineIndex = 1, href = "OEBPS/ch2.xhtml", title = "Chapter 1")
        stubDefaults(
            initialProgress = ReadingProgress(
                id = "kavita_301",
                chapterId = 301,
                pageNum = 1,
                totalPages = 2,
                locator = "epub:v1:1:2:15|id(\"sec2\")",
                updatedAtEpochMs = 1000L,
            ),
        )
        coEvery { readerRepository.loadKavitaChapter("default", 301, 10, 20, 30) } returns Result.success(info)
        coEvery { epubParser.parseBook("file:///books/novel.epub") } returns Result.success(book)
        coEvery { epubParser.loadChapter(book, 1) } returns Result.success(ch2)

        val vm = createViewModel(ReaderRoute.KavitaChapter(301, 10, 20, 30))
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        val state = vm.uiState.value as ReaderUiState.EpubReading
        assertEquals(1, state.currentSpineIndex)
        assertEquals(EpubLocator(spineIndex = 1, blockIndex = 2, charOffset = 15), state.locator)
        assertEquals(ch2, state.chapterContent)

        val savedSlot = slot<ReadingProgress>()
        val immediateSlot = slot<Boolean>()
        coEvery { readerRepository.saveProgress(capture(savedSlot), capture(immediateSlot)) } just runs

        vm.onEpubLocatorChanged(
            blockIndex = 2,
            charOffset = 0,
            currentBlock = ch2.blocks[2],
            atEndOfChapter = true,
        )
        advanceUntilIdle()

        assertEquals(1, savedSlot.captured.pageNum)
        assertEquals(2, savedSlot.captured.totalPages)
        assertEquals("epub:v1:1:2:0|id(\"sec2\")", savedSlot.captured.locator)
        assertTrue(savedSlot.captured.isCompleted)
        assertTrue(immediateSlot.captured)
        collectJob.cancel()
    }

    @Test
    fun `EPUB restores Kavita scrollId when local locator is absent`() = runTest {
        val info = epubChapterInfo()
        val book = sampleEpubBook()
        val ch2 = sampleEpubChapter(spineIndex = 1, href = "OEBPS/ch2.xhtml", title = "Chapter 1")
        stubDefaults(
            initialProgress = ReadingProgress(
                id = "kavita_301",
                chapterId = 301,
                pageNum = 1,
                totalPages = 2,
                locator = "id(\"sec2\")",
                updatedAtEpochMs = 1000L,
            ),
        )
        coEvery { readerRepository.loadKavitaChapter("default", 301, 10, 20, 30) } returns Result.success(info)
        coEvery { epubParser.parseBook("file:///books/novel.epub") } returns Result.success(book)
        coEvery { epubParser.loadChapter(book, 1) } returns Result.success(ch2)

        val vm = createViewModel(ReaderRoute.KavitaChapter(301, 10, 20, 30))
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        val state = vm.uiState.value as ReaderUiState.EpubReading
        assertEquals(1, state.currentSpineIndex)
        assertEquals(2, state.locator.blockIndex)
        collectJob.cancel()
    }

    @Test
    fun `EPUB TOC navigation, spine auto-advance to Kavita next and previous chapters`() = runTest {
        val info = epubChapterInfo(chapterId = 301, prevChapterId = 300, nextChapterId = 302)
        val book = sampleEpubBook()
        val ch1 = sampleEpubChapter(spineIndex = 0, href = "OEBPS/ch1.xhtml", title = "Prologue")
        val ch2 = sampleEpubChapter(spineIndex = 1, href = "OEBPS/ch2.xhtml", title = "Chapter 1")
        stubDefaults()
        coEvery { readerRepository.loadKavitaChapter("default", 301, 10, 20, 30) } returns Result.success(info)
        coEvery { epubParser.parseBook("file:///books/novel.epub") } returns Result.success(book)
        coEvery { epubParser.loadChapter(book, 0) } returns Result.success(ch1)
        coEvery { epubParser.loadChapter(book, 1) } returns Result.success(ch2)

        val vm = createViewModel(ReaderRoute.KavitaChapter(301, 10, 20, 30))
        val effects = mutableListOf<ReaderEffect>()
        val stateJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        val effectsJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.effects.collect { effects += it }
        }
        advanceUntilIdle()

        // Jump via TOC with anchorId
        vm.selectEpubSpine(spineIndex = 1, anchorId = "sec2")
        advanceUntilIdle()
        var state = vm.uiState.value as ReaderUiState.EpubReading
        assertEquals(1, state.currentSpineIndex)
        assertEquals(2, state.locator.blockIndex)
        assertFalse(state.isTocSheetVisible)

        // Back to spine 0 via previousEpubSpineChapter
        vm.previousEpubSpineChapter()
        advanceUntilIdle()
        state = vm.uiState.value as ReaderUiState.EpubReading
        assertEquals(0, state.currentSpineIndex)
        assertTrue(state.startAtEnd)

        // Advance spine 0 -> spine 1
        vm.nextEpubSpineChapter()
        advanceUntilIdle()
        state = vm.uiState.value as ReaderUiState.EpubReading
        assertEquals(1, state.currentSpineIndex)

        // Advance past last spine -> emits OpenChapter for Kavita nextChapterId 302
        vm.nextEpubSpineChapter()
        advanceUntilIdle()
        assertEquals(
            ReaderEffect.OpenChapter(
                chapterId = 302,
                seriesId = 10,
                volumeId = 20,
                libraryId = 30,
                startPosition = ChapterStartPosition.FIRST_PAGE,
                showTransitionBanner = true,
            ),
            effects.single(),
        )

        effectsJob.cancel()
        stateJob.cancel()
    }

    @Test
    fun `EPUB link click opens footnote popup, jumps to anchor, and navigates across spine`() = runTest {
        val info = epubChapterInfo()
        val book = sampleEpubBook()
        val ch1 = sampleEpubChapter(spineIndex = 0, href = "OEBPS/ch1.xhtml", title = "Prologue")
        val ch2 = sampleEpubChapter(spineIndex = 1, href = "OEBPS/ch2.xhtml", title = "Chapter 1")
        stubDefaults()
        coEvery { readerRepository.loadKavitaChapter("default", 301, 10, 20, 30) } returns Result.success(info)
        coEvery { epubParser.parseBook("file:///books/novel.epub") } returns Result.success(book)
        coEvery { epubParser.loadChapter(book, 0) } returns Result.success(ch1)
        coEvery { epubParser.loadChapter(book, 1) } returns Result.success(ch2)

        val vm = createViewModel(ReaderRoute.KavitaChapter(301, 10, 20, 30))
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        // Same-chapter footnote ref
        vm.handleEpubLinkClick("#fn1", isFootnoteRef = true)
        advanceUntilIdle()
        var state = vm.uiState.value as ReaderUiState.EpubReading
        assertEquals("fn1", state.activeFootnote?.id)
        assertEquals(1, state.activeFootnote?.blocks?.size)

        vm.dismissEpubFootnote()
        advanceUntilIdle()
        state = vm.uiState.value as ReaderUiState.EpubReading
        assertEquals(null, state.activeFootnote)

        // Same-chapter anchor link
        vm.handleEpubLinkClick("#sec2", isFootnoteRef = false)
        advanceUntilIdle()
        state = vm.uiState.value as ReaderUiState.EpubReading
        assertEquals(2, state.locator.blockIndex)

        // Cross-spine link
        vm.handleEpubLinkClick("ch2.xhtml#sec2", isFootnoteRef = false)
        advanceUntilIdle()
        state = vm.uiState.value as ReaderUiState.EpubReading
        assertEquals(1, state.currentSpineIndex)
        assertEquals(2, state.locator.blockIndex)

        // Lightbox open & dismiss
        val img = EpubBlock.ImageBlock(blockIndex = 5, href = "OEBPS/images/cover.jpg", caption = "Cover")
        vm.openEpubLightbox(img)
        advanceUntilIdle()
        assertEquals(img, (vm.uiState.value as ReaderUiState.EpubReading).activeLightboxImage)

        vm.dismissEpubLightbox()
        advanceUntilIdle()
        assertEquals(null, (vm.uiState.value as ReaderUiState.EpubReading).activeLightboxImage)

        collectJob.cancel()
    }

    @Test
    fun `EPUB settings updates clamp values, update state immediately, and persist via SettingsRepository`() = runTest {
        val info = epubChapterInfo()
        val book = sampleEpubBook()
        val ch1 = sampleEpubChapter()
        stubDefaults()
        coEvery { readerRepository.loadKavitaChapter("default", 301, 10, 20, 30) } returns Result.success(info)
        coEvery { epubParser.parseBook("file:///books/novel.epub") } returns Result.success(book)
        coEvery { epubParser.loadChapter(book, 0) } returns Result.success(ch1)
        coEvery { settingsRepository.updatePreferences(any()) } just runs

        val vm = createViewModel(ReaderRoute.KavitaChapter(301, 10, 20, 30))
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        vm.setEpubTheme(EpubTheme.SEPIA)
        vm.setEpubFontFamily(EpubFontFamily.SANS_SERIF)
        vm.setEpubFontSizeSp(40) // clamps to 32
        vm.setEpubLineHeight(1.8f)
        vm.setEpubHorizontalMarginDp(32)
        vm.setEpubTextAlign(EpubTextAlign.JUSTIFY)
        vm.setEpubLayoutMode(EpubLayoutMode.SCROLL)
        vm.setEpubSpreadMode(DoublePageMode.ALWAYS)
        advanceUntilIdle()

        val prefs = (vm.uiState.value as ReaderUiState.EpubReading).preferences
        assertEquals(EpubTheme.SEPIA, prefs.epubTheme)
        assertEquals(EpubFontFamily.SANS_SERIF, prefs.epubFontFamily)
        assertEquals(32, prefs.epubFontSizeSp)
        assertEquals(1.8f, prefs.epubLineHeightMultiplier)
        assertEquals(32, prefs.epubHorizontalMarginDp)
        assertEquals(EpubTextAlign.JUSTIFY, prefs.epubTextAlign)
        assertEquals(EpubLayoutMode.SCROLL, prefs.epubLayoutMode)
        assertEquals(DoublePageMode.ALWAYS, prefs.epubSpreadMode)
        coVerify(exactly = 8) { settingsRepository.updatePreferences(any()) }

        collectJob.cancel()
    }
}
