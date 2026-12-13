package dev.vikingsen.runereader.feature.home.impl

import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.Collection
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.ContentSource
import dev.vikingsen.runereader.core.model.ContentSourceIds
import dev.vikingsen.runereader.core.model.ContinueReadingItem
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.LocalComic
import dev.vikingsen.runereader.core.model.OpdsCatalogProfile
import dev.vikingsen.runereader.core.model.PinnedChapterSummary
import dev.vikingsen.runereader.core.model.ReadingList
import dev.vikingsen.runereader.core.model.Series
import dev.vikingsen.runereader.core.model.ServerProfile
import dev.vikingsen.runereader.domain.model.QuickLaunchTarget
import dev.vikingsen.runereader.domain.network.NetworkMonitor
import dev.vikingsen.runereader.domain.repository.AuthRepository
import dev.vikingsen.runereader.domain.repository.LibraryRepository
import dev.vikingsen.runereader.domain.repository.LocalComicRepository
import dev.vikingsen.runereader.domain.repository.OfflineRepository
import dev.vikingsen.runereader.domain.repository.SettingsRepository
import dev.vikingsen.runereader.domain.repository.SourceRepository
import dev.vikingsen.runereader.feature.home.impl.di.featureHomeModule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private val authStateFlow = MutableStateFlow<AuthState>(AuthState.Loading)
    private val isOnlineFlow = MutableStateFlow(true)
    private val localComicsFlow = MutableStateFlow<List<LocalComic>>(emptyList())
    private val pinnedChaptersFlow = MutableStateFlow<List<PinnedChapterSummary>>(emptyList())
    private val onDeckFlow = MutableStateFlow<List<Series>>(emptyList())
    private val recentlyUpdatedFlow = MutableStateFlow<List<Series>>(emptyList())
    private val recentlyAddedFlow = MutableStateFlow<List<Series>>(emptyList())
    private val wantToReadFlow = MutableStateFlow<List<Series>>(emptyList())
    private val readingListsFlow = MutableStateFlow<List<ReadingList>>(emptyList())
    private val collectionsFlow = MutableStateFlow<List<Collection>>(emptyList())

    private val authRepository = mockk<AuthRepository>(relaxed = true) {
        every { authState } returns authStateFlow
    }
    private val defaultProfile = ServerProfile(
        id = "default",
        name = "Home Kavita",
        serverUrl = "https://kavita.example.com",
        username = "reader",
    )
    private fun singleServerAuth() = AuthState.Authenticated(
        profiles = listOf(defaultProfile),
        activeServerId = "default",
    )

    private val libraryRepository = mockk<LibraryRepository>(relaxed = true) {
        every { observeOnDeck(any()) } returns onDeckFlow
        every { observeRecentlyUpdated(any()) } returns recentlyUpdatedFlow
        every { observeRecentlyAdded(any()) } returns recentlyAddedFlow
        every { observeWantToRead(any()) } returns wantToReadFlow
        every { observeReadingLists(any()) } returns readingListsFlow
        every { observeCollections(any()) } returns collectionsFlow
    }
    private val localComicRepository = mockk<LocalComicRepository> {
        every { observeLocalComics() } returns localComicsFlow
    }
    private val offlineRepository = mockk<OfflineRepository> {
        every { observePinnedChapters() } returns pinnedChaptersFlow
    }
    private val networkMonitor = mockk<NetworkMonitor> {
        every { isOnline } returns isOnlineFlow
        every { isUnmetered } returns true
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        stopKoin()
        Dispatchers.resetMain()
    }

    @Test
    fun `connected mode loads all kavita sections local comics and downloaded ids`() = runTest(testDispatcher) {
        val onDeckSeries = listOf(sampleSeries(id = 1, name = "Saga"))
        val updatedSeries = listOf(sampleSeries(id = 2, name = "Berserk"))
        val addedSeries = listOf(sampleSeries(id = 3, name = "Dune", format = ContentFormat.EPUB))
        val wantToReadSeries = listOf(sampleSeries(id = 4, name = "Monstress"))
        val readingLists = listOf(ReadingList(serverId = "default", id = 10, title = "Must Read", itemCount = 5, promoted = false))
        val collections = listOf(Collection(serverId = "default", id = 20, title = "Sci-Fi", seriesCount = 8, promoted = true))
        val localComics = listOf(sampleLocalComic(id = 100L, title = "Indie Issue 1"))

        coEvery { libraryRepository.getOnDeck("default") } coAnswers {
            onDeckFlow.value = onDeckSeries
            Result.success(onDeckSeries)
        }
        coEvery { libraryRepository.getRecentlyUpdated("default") } coAnswers {
            recentlyUpdatedFlow.value = updatedSeries
            Result.success(updatedSeries)
        }
        coEvery { libraryRepository.getRecentlyAdded("default") } coAnswers {
            recentlyAddedFlow.value = addedSeries
            Result.success(addedSeries)
        }
        coEvery { libraryRepository.getWantToRead("default") } coAnswers {
            wantToReadFlow.value = wantToReadSeries
            Result.success(wantToReadSeries)
        }
        coEvery { libraryRepository.getReadingLists("default") } coAnswers {
            readingListsFlow.value = readingLists
            Result.success(readingLists)
        }
        coEvery { libraryRepository.getCollections("default") } coAnswers {
            collectionsFlow.value = collections
            Result.success(collections)
        }

        localComicsFlow.value = localComics
        pinnedChaptersFlow.value = listOf(
            PinnedChapterSummary(
                serverId = "default",
                chapterId = 50,
                seriesId = 1,
                volumeId = 10,
                seriesName = "Saga",
                chapterTitle = "Ch. 1",
                totalPages = 30,
                downloadedPages = 30,
                totalBytes = 1024L,
                status = DownloadStatus.DOWNLOADED,
            ),
            PinnedChapterSummary(
                serverId = "default",
                chapterId = 51,
                seriesId = 2,
                volumeId = 11,
                seriesName = "Berserk",
                chapterTitle = "Ch. 1",
                totalPages = 40,
                downloadedPages = 10,
                totalBytes = 512L,
                status = DownloadStatus.DOWNLOADING,
            ),
        )
        authStateFlow.value = singleServerAuth()

        val viewModel = createViewModel()
        val collector = startCollecting(viewModel)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.isConnectedMode)
        assertFalse(state.isLocalOnly)
        assertFalse(state.isLoading)
        assertFalse(state.isRefreshing)
        assertFalse(state.hasError)
        assertEquals(onDeckSeries, state.onDeck)
        assertEquals(updatedSeries, state.recentlyUpdated)
        assertEquals(addedSeries, state.recentlyAdded)
        assertEquals(wantToReadSeries, state.wantToRead)
        assertEquals(readingLists, state.readingLists)
        assertEquals(collections, state.collections)
        assertEquals(localComics, state.localComics)
        assertEquals(setOf("default" to 1), state.downloadedSeriesKeys)

        collector.cancel()
    }

    @Test
    fun `local only mode displays local comics without calling any kavita endpoints`() = runTest(testDispatcher) {
        val localComics = listOf(
            sampleLocalComic(id = 1L, title = "Local Comic A"),
            sampleLocalComic(id = 2L, title = "Local Comic B"),
        )
        localComicsFlow.value = localComics
        authStateFlow.value = AuthState.LocalOnly

        val viewModel = createViewModel()
        val collector = startCollecting(viewModel)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.isLocalOnly)
        assertFalse(state.isConnectedMode)
        assertEquals(localComics, state.localComics)
        assertTrue(state.onDeck.isEmpty())
        assertTrue(state.recentlyUpdated.isEmpty())
        assertTrue(state.recentlyAdded.isEmpty())
        assertTrue(state.wantToRead.isEmpty())
        assertTrue(state.readingLists.isEmpty())
        assertTrue(state.collections.isEmpty())

        viewModel.refresh()
        advanceUntilIdle()

        coVerify(exactly = 0) { libraryRepository.getOnDeck(any(), any()) }
        coVerify(exactly = 0) { libraryRepository.getRecentlyUpdated(any()) }
        coVerify(exactly = 0) { libraryRepository.getRecentlyAdded(any(), any()) }
        coVerify(exactly = 0) { libraryRepository.getWantToRead(any()) }
        coVerify(exactly = 0) { libraryRepository.getReadingLists(any()) }
        coVerify(exactly = 0) { libraryRepository.getCollections(any()) }

        collector.cancel()
    }

    @Test
    fun `offline state updates banner flag and preserves cached sections on failed refresh`() = runTest(testDispatcher) {
        val initialOnDeck = listOf(sampleSeries(id = 1, name = "Saga"))
        coEvery { libraryRepository.getOnDeck("default") } coAnswers {
            onDeckFlow.value = initialOnDeck
            Result.success(initialOnDeck)
        }
        coEvery { libraryRepository.getRecentlyUpdated("default") } returns Result.success(emptyList())
        coEvery { libraryRepository.getRecentlyAdded("default") } returns Result.success(emptyList())
        coEvery { libraryRepository.getWantToRead("default") } returns Result.success(emptyList())
        coEvery { libraryRepository.getReadingLists("default") } returns Result.success(emptyList())
        coEvery { libraryRepository.getCollections("default") } returns Result.success(emptyList())

        authStateFlow.value = singleServerAuth()

        val viewModel = createViewModel()
        val collector = startCollecting(viewModel)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isOnline)
        assertEquals(initialOnDeck, viewModel.uiState.value.onDeck)

        // Go offline and attempt refresh -> all calls fail, cached On Deck remains
        isOnlineFlow.value = false
        val failure = Result.failure<Nothing>(IllegalStateException("Offline"))
        coEvery { libraryRepository.getOnDeck("default") } returns failure
        coEvery { libraryRepository.getRecentlyUpdated("default") } returns failure
        coEvery { libraryRepository.getRecentlyAdded("default") } returns failure
        coEvery { libraryRepository.getWantToRead("default") } returns failure
        coEvery { libraryRepository.getReadingLists("default") } returns failure
        coEvery { libraryRepository.getCollections("default") } returns failure

        viewModel.refresh()
        advanceUntilIdle()

        val offlineState = viewModel.uiState.value
        assertFalse(offlineState.isOnline)
        assertTrue(offlineState.hasError)
        assertFalse(offlineState.isRefreshing)
        assertEquals(initialOnDeck, offlineState.onDeck)

        // Coming back online automatically retries failed load
        val refreshedOnDeck = listOf(sampleSeries(id = 2, name = "Paper Girls"))
        coEvery { libraryRepository.getOnDeck("default") } coAnswers {
            onDeckFlow.value = refreshedOnDeck
            Result.success(refreshedOnDeck)
        }
        coEvery { libraryRepository.getRecentlyUpdated("default") } returns Result.success(emptyList())
        coEvery { libraryRepository.getRecentlyAdded("default") } returns Result.success(emptyList())
        coEvery { libraryRepository.getWantToRead("default") } returns Result.success(emptyList())
        coEvery { libraryRepository.getReadingLists("default") } returns Result.success(emptyList())
        coEvery { libraryRepository.getCollections("default") } returns Result.success(emptyList())

        isOnlineFlow.value = true
        advanceUntilIdle()

        val recoveredState = viewModel.uiState.value
        assertTrue(recoveredState.isOnline)
        assertFalse(recoveredState.hasError)
        assertEquals(refreshedOnDeck, recoveredState.onDeck)

        collector.cancel()
    }

    @Test
    fun `refresh updates sections and toggles isRefreshing in connected mode`() = runTest(testDispatcher) {
        val firstBatch = listOf(sampleSeries(id = 1, name = "First"))
        val secondBatch = listOf(sampleSeries(id = 2, name = "Second"))

        coEvery { libraryRepository.getOnDeck("default") } coAnswers {
            onDeckFlow.value = firstBatch
            Result.success(firstBatch)
        }
        coEvery { libraryRepository.getRecentlyUpdated("default") } returns Result.success(emptyList())
        coEvery { libraryRepository.getRecentlyAdded("default") } returns Result.success(emptyList())
        coEvery { libraryRepository.getWantToRead("default") } returns Result.success(emptyList())
        coEvery { libraryRepository.getReadingLists("default") } returns Result.success(emptyList())
        coEvery { libraryRepository.getCollections("default") } returns Result.success(emptyList())

        authStateFlow.value = singleServerAuth()

        val viewModel = createViewModel()
        val collector = startCollecting(viewModel)
        advanceUntilIdle()

        assertEquals(firstBatch, viewModel.uiState.value.onDeck)

        val gate = CompletableDeferred<List<Series>>()
        coEvery { libraryRepository.getOnDeck("default") } coAnswers {
            val result = gate.await()
            onDeckFlow.value = result
            Result.success(result)
        }

        viewModel.refresh()
        testScheduler.runCurrent()

        assertTrue(viewModel.uiState.value.isRefreshing)

        gate.complete(secondBatch)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isRefreshing)
        assertEquals(secondBatch, viewModel.uiState.value.onDeck)

        coVerify(exactly = 2) { libraryRepository.getOnDeck("default", 0) }
        collector.cancel()
    }

    @Test
    fun `switching from authenticated to local only clears kavita sections`() = runTest(testDispatcher) {
        val cachedOnDeck = listOf(sampleSeries(id = 1, name = "Saga"))
        coEvery { libraryRepository.getOnDeck("default") } coAnswers {
            onDeckFlow.value = cachedOnDeck
            Result.success(cachedOnDeck)
        }
        coEvery { libraryRepository.getRecentlyUpdated("default") } returns Result.success(emptyList())
        coEvery { libraryRepository.getRecentlyAdded("default") } returns Result.success(emptyList())
        coEvery { libraryRepository.getWantToRead("default") } returns Result.success(emptyList())
        coEvery { libraryRepository.getReadingLists("default") } returns Result.success(emptyList())
        coEvery { libraryRepository.getCollections("default") } returns Result.success(emptyList())

        authStateFlow.value = singleServerAuth()

        val viewModel = createViewModel()
        val collector = startCollecting(viewModel)
        advanceUntilIdle()

        assertEquals(1, viewModel.uiState.value.onDeck.size)

        authStateFlow.value = AuthState.LocalOnly
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isLocalOnly)
        assertTrue(viewModel.uiState.value.onDeck.isEmpty())

        collector.cancel()
    }

    @Test
    fun `cold start offline immediately renders cached Room shelves`() = runTest(testDispatcher) {
        val cachedOnDeck = listOf(sampleSeries(id = 1, name = "Saga"))
        val cachedCollections = listOf(Collection(serverId = "default", id = 20, title = "Sci-Fi", seriesCount = 8, promoted = true))
        onDeckFlow.value = cachedOnDeck
        collectionsFlow.value = cachedCollections

        val failure = Result.failure<Nothing>(IllegalStateException("Offline"))
        coEvery { libraryRepository.getOnDeck("default") } returns failure
        coEvery { libraryRepository.getRecentlyUpdated("default") } returns failure
        coEvery { libraryRepository.getRecentlyAdded("default") } returns failure
        coEvery { libraryRepository.getWantToRead("default") } returns failure
        coEvery { libraryRepository.getReadingLists("default") } returns failure
        coEvery { libraryRepository.getCollections("default") } returns failure

        isOnlineFlow.value = false
        authStateFlow.value = singleServerAuth()

        val viewModel = createViewModel()
        val collector = startCollecting(viewModel)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertFalse(state.isOnline)
        assertTrue(state.hasAnyKavitaSection)
        assertEquals(cachedOnDeck, state.onDeck)
        assertEquals(cachedCollections, state.collections)

        collector.cancel()
    }

    @Test
    fun `featureHomeModule provides HomeViewModel`() {
        val settingsRepository = mockk<SettingsRepository>(relaxed = true)
        val depsModule = module {
            single { authRepository }
            single { libraryRepository }
            single { localComicRepository }
            single { offlineRepository }
            single { networkMonitor }
            single { settingsRepository }
        }
        val koin = startKoin {
            modules(depsModule, featureHomeModule)
        }.koin

        val vm = koin.get<HomeViewModel>()
        assertNotNull(vm)
    }

    @Test
    fun `quickLaunchSeries resolves primary chapter and emits OpenChapter`() = runTest(testDispatcher) {
        coEvery { libraryRepository.resolveQuickLaunchTarget("default", 42) } returns Result.success(
            QuickLaunchTarget(
                serverId = "default",
                chapterId = 105,
                seriesId = 42,
                volumeId = 10,
                libraryId = 1,
            ),
        )

        val viewModel = createViewModel()
        val events = mutableListOf<HomeEvent>()
        val eventJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.events.collect { events += it }
        }
        startCollecting(viewModel)
        advanceUntilIdle()

        viewModel.quickLaunchSeries("default", 42)
        advanceUntilIdle()

        assertEquals(
            listOf(
                HomeEvent.OpenChapter(
                    serverId = "default",
                    chapterId = 105,
                    seriesId = 42,
                    volumeId = 10,
                    libraryId = 1,
                ),
            ),
            events,
        )
        assertEquals(null, viewModel.uiState.value.quickLaunchingSeriesKey)
        eventJob.cancel()
    }

    @Test
    fun `quickLaunchSeries emits QuickLaunchFailed when detail load fails`() = runTest(testDispatcher) {
        coEvery { libraryRepository.resolveQuickLaunchTarget("default", 42) } returns Result.failure(RuntimeException("offline"))

        val viewModel = createViewModel()
        val events = mutableListOf<HomeEvent>()
        val eventJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.events.collect { events += it }
        }
        startCollecting(viewModel)
        advanceUntilIdle()

        viewModel.quickLaunchSeries("default", 42)
        advanceUntilIdle()

        assertEquals(listOf(HomeEvent.QuickLaunchFailed), events)
        assertEquals(null, viewModel.uiState.value.quickLaunchingSeriesKey)
        eventJob.cancel()
    }

    @Test
    fun `unified Continue Reading combines Kavita On Deck and in-progress OPDS and Local books`() = runTest(testDispatcher) {
        val opdsCatalog = OpdsCatalogProfile(
            id = "cat-1",
            name = "Calibre-Web",
            catalogUrl = "https://books.example.com/opds",
        )
        val sourcesFlow = MutableStateFlow<List<ContentSource>>(
            listOf(
                ContentSource.Kavita(defaultProfile),
                ContentSource.Opds(opdsCatalog),
                ContentSource.Local,
            ),
        )
        val sourceRepository = mockk<SourceRepository>(relaxed = true) {
            every { observeSources() } returns sourcesFlow
        }

        val onDeckSeries = listOf(sampleSeries(id = 1, name = "Saga"))
        val inProgressOpdsBook = sampleLocalComic(id = 10L, title = "Dune").copy(
            sourceOpdsCatalogId = "cat-1",
            currentPage = 5,
            pageCount = 20,
            lastOpenedAtEpochMs = 2_000L,
        )
        val unreadLocalBook = sampleLocalComic(id = 11L, title = "Unread").copy(
            currentPage = 0,
            pageCount = 20,
        )
        val finishedLocalBook = sampleLocalComic(id = 12L, title = "Finished").copy(
            currentPage = 19,
            pageCount = 20,
        )

        onDeckFlow.value = onDeckSeries
        localComicsFlow.value = listOf(inProgressOpdsBook, unreadLocalBook, finishedLocalBook)
        authStateFlow.value = singleServerAuth()

        val viewModel = HomeViewModel(
            authRepository = authRepository,
            libraryRepository = libraryRepository,
            localComicRepository = localComicRepository,
            offlineRepository = offlineRepository,
            networkMonitor = networkMonitor,
            sourceRepository = sourceRepository,
        )
        startCollecting(viewModel)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(2, state.continueReading.size)
        val first = state.continueReading[0] as ContinueReadingItem.KavitaSeries
        val second = state.continueReading[1] as ContinueReadingItem.LocalBook
        assertEquals("Saga", first.title)
        assertEquals("Home Kavita", first.sourceLabel)
        assertEquals("Dune", second.title)
        assertEquals("Calibre-Web", second.sourceLabel)

        // Filter to OPDS catalog: hides Kavita shelves and shows only books from cat-1
        viewModel.selectSourceFilter(ContentSourceIds.opds("cat-1"))
        advanceUntilIdle()
        val opdsFiltered = viewModel.uiState.value
        assertEquals(ContentSourceIds.opds("cat-1"), opdsFiltered.selectedSourceFilterId)
        assertTrue(opdsFiltered.onDeck.isEmpty())
        assertEquals(listOf(inProgressOpdsBook), opdsFiltered.localComics)
        assertEquals(1, opdsFiltered.continueReading.size)

        // Filter to Local: hides Kavita and OPDS books
        viewModel.selectSourceFilter(ContentSourceIds.LOCAL)
        advanceUntilIdle()
        val localFiltered = viewModel.uiState.value
        assertEquals(listOf(unreadLocalBook, finishedLocalBook), localFiltered.localComics)
        assertTrue(localFiltered.continueReading.isEmpty())
    }

    private fun createViewModel(): HomeViewModel = HomeViewModel(
        authRepository = authRepository,
        libraryRepository = libraryRepository,
        localComicRepository = localComicRepository,
        offlineRepository = offlineRepository,
        networkMonitor = networkMonitor,
    )

    private fun TestScope.startCollecting(viewModel: HomeViewModel) =
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

    private fun sampleSeries(
        id: Int,
        name: String,
        format: ContentFormat = ContentFormat.ARCHIVE,
        serverId: String = "default",
    ) = Series(
        serverId = serverId,
        id = id,
        libraryId = 1,
        libraryName = "Comics",
        name = name,
        format = format,
        pages = 100,
        pagesRead = 25,
    )

    private fun sampleLocalComic(
        id: Long,
        title: String,
    ) = LocalComic(
        id = id,
        uri = "file:///local/$id.cbz",
        title = title,
        pageCount = 24,
        coverCachePath = null,
        lastOpenedAtEpochMs = 1_000L,
        createdAtEpochMs = 500L,
        currentPage = 4,
    )
}
