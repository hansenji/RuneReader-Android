package dev.vikingsen.runereader.feature.library.impl

import androidx.paging.PagingData
import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.ContentSource
import dev.vikingsen.runereader.core.model.ContentSourceIds
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.Library
import dev.vikingsen.runereader.core.model.LibraryType
import dev.vikingsen.runereader.core.model.LocalComic
import dev.vikingsen.runereader.core.model.OpdsCatalogProfile
import dev.vikingsen.runereader.core.model.PinnedChapterSummary
import dev.vikingsen.runereader.core.model.ReadStatusFilter
import dev.vikingsen.runereader.core.model.Series
import dev.vikingsen.runereader.core.model.SeriesSortField
import dev.vikingsen.runereader.core.model.ServerProfile
import dev.vikingsen.runereader.core.model.SourceDownloadItem
import dev.vikingsen.runereader.core.model.SourceDownloadKind
import dev.vikingsen.runereader.domain.model.QuickLaunchTarget
import dev.vikingsen.runereader.domain.network.NetworkMonitor
import dev.vikingsen.runereader.domain.repository.AuthRepository
import dev.vikingsen.runereader.domain.repository.LibraryRepository
import dev.vikingsen.runereader.domain.repository.LocalComicRepository
import dev.vikingsen.runereader.domain.repository.OfflineRepository
import dev.vikingsen.runereader.domain.repository.SettingsRepository
import dev.vikingsen.runereader.domain.repository.SourceRepository
import dev.vikingsen.runereader.feature.library.impl.ui.LibraryEvent
import dev.vikingsen.runereader.feature.library.impl.ui.LibrarySegment
import dev.vikingsen.runereader.feature.library.impl.ui.LibraryViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val defaultProfile = ServerProfile(
        id = "default",
        name = "Home Kavita",
        serverUrl = "https://example.com",
        username = "reader",
    )
    private val authStateFlow = MutableStateFlow<AuthState>(
        AuthState.Authenticated(profiles = listOf(defaultProfile), activeServerId = "default"),
    )
    private val librariesFlow = MutableStateFlow(
        listOf(
            Library(serverId = "default", id = 1, name = "Manga", type = LibraryType.MANGA),
            Library(serverId = "default", id = 2, name = "Comics", type = LibraryType.COMIC),
        ),
    )
    private val localComicsFlow = MutableStateFlow(
        listOf(
            LocalComic(
                id = 10L,
                uri = "file:///local/vol1.cbz",
                title = "Sample CBZ",
                pageCount = 24,
                lastOpenedAtEpochMs = 100L,
                createdAtEpochMs = 50L,
            ),
        ),
    )
    private val pinnedChaptersFlow = MutableStateFlow(
        listOf(
            PinnedChapterSummary(
                serverId = "default",
                chapterId = 101,
                seriesId = 5,
                volumeId = 50,
                seriesName = "Downloaded Series",
                chapterTitle = "Ch. 1",
                totalPages = 20,
                downloadedPages = 20,
                totalBytes = 1024L * 1024L,
                status = DownloadStatus.DOWNLOADED,
            ),
        ),
    )
    private val prefsFlow = MutableStateFlow(
        AppPreferences(
            serverProfiles = listOf(defaultProfile),
            activeServerId = "default",
        ),
    )
    private val isOnlineFlow = MutableStateFlow(true)

    private fun createViewModel(
        initialShowLocalTab: Boolean = false,
        authRepository: AuthRepository = mockk(relaxed = true),
        libraryRepository: LibraryRepository = mockk(relaxed = true),
        localComicRepository: LocalComicRepository = mockk(relaxed = true),
        offlineRepository: OfflineRepository = mockk(relaxed = true),
        settingsRepository: SettingsRepository = mockk(relaxed = true),
        networkMonitor: NetworkMonitor = mockk(relaxed = true),
    ): LibraryViewModel {
        every { authRepository.authState } returns authStateFlow
        every { libraryRepository.observeLibraries("default") } returns librariesFlow
        coEvery { libraryRepository.refreshLibraries("default") } returns Result.success(librariesFlow.value)
        every {
            libraryRepository.observePagedSeries(any(), any(), any(), any(), any(), any())
        } returns MutableStateFlow(PagingData.empty())
        every { localComicRepository.observeLocalComics() } returns localComicsFlow
        every { offlineRepository.observePinnedChapters() } returns pinnedChaptersFlow
        every { settingsRepository.observePreferences() } returns prefsFlow
        coEvery { settingsRepository.updatePreferences(any()) } coAnswers {
            val transform = firstArg<(AppPreferences) -> AppPreferences>()
            prefsFlow.value = transform(prefsFlow.value)
        }
        every { networkMonitor.isOnline } returns isOnlineFlow

        return LibraryViewModel(
            initialShowLocalTab = initialShowLocalTab,
            authRepository = authRepository,
            libraryRepository = libraryRepository,
            localComicRepository = localComicRepository,
            offlineRepository = offlineRepository,
            settingsRepository = settingsRepository,
            networkMonitor = networkMonitor,
        )
    }

    @Test
    fun `local only auth state defaults to local downloads segment and shows connect prompt`() = runTest {
        authStateFlow.value = AuthState.LocalOnly
        val viewModel = createViewModel(initialShowLocalTab = false)
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(LibrarySegment.LOCAL_DOWNLOADS, state.selectedSegment)
        assertTrue(state.showConnectServerPrompt)
        assertEquals(1, state.localComics.size)
        assertEquals(1, state.downloadedSeries.size)
        collectJob.cancel()
    }

    @Test
    fun `initialShowLocalTab defaults to local downloads even when authenticated`() = runTest {
        val viewModel = createViewModel(initialShowLocalTab = true)
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(LibrarySegment.LOCAL_DOWNLOADS, state.selectedSegment)
        assertFalse(state.showConnectServerPrompt)
        collectJob.cancel()
    }

    @Test
    fun `selectLibrary updates preferences and switches back to kavita segment`() = runTest {
        val viewModel = createViewModel(initialShowLocalTab = true)
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        viewModel.selectLibrary(2)
        advanceUntilIdle()

        assertEquals(LibrarySegment.KAVITA, viewModel.uiState.value.selectedSegment)
        assertEquals(2, viewModel.uiState.value.selectedLibraryId)
        assertEquals(2, prefsFlow.value.activeServerProfile?.selectedLibraryId)
        collectJob.cancel()
    }

    @Test
    fun `filter sort and search update paging query parameters`() = runTest {
        val libraryRepository: LibraryRepository = mockk(relaxed = true)
        val viewModel = createViewModel(libraryRepository = libraryRepository)

        val uiJob = launch { viewModel.uiState.collect {} }
        val pagingJob = launch { viewModel.pagedSeries.collect {} }
        advanceUntilIdle()

        viewModel.updateSortField(SeriesSortField.LAST_MODIFIED_DATE)
        viewModel.toggleSortAscending()
        viewModel.updateReadFilter(ReadStatusFilter.IN_PROGRESS)
        viewModel.updateSearchQuery("one piece")
        advanceTimeBy(300)
        advanceUntilIdle()

        verify {
            libraryRepository.observePagedSeries(
                serverId = "default",
                libraryId = null,
                query = "one piece",
                sortField = SeriesSortField.LAST_MODIFIED_DATE,
                ascending = false,
                readFilter = ReadStatusFilter.IN_PROGRESS,
            )
        }
        uiJob.cancel()
        pagingJob.cancel()
    }

    @Test
    fun `importLocalComic emits ImportSuccess on success and ImportFailed on failure`() = runTest {
        val localComicRepository: LocalComicRepository = mockk(relaxed = true)
        val imported = LocalComic(
            id = 42L,
            uri = "file:///local/new.cbz",
            title = "New Comic",
            pageCount = 18,
            lastOpenedAtEpochMs = 200L,
            createdAtEpochMs = 200L,
        )
        coEvery { localComicRepository.importFromUri("content://cbz/1", false) } returns Result.success(imported)
        coEvery { localComicRepository.importFromUri("content://cbz/bad", false) } returns Result.failure(IllegalStateException("corrupt"))

        val viewModel = createViewModel(localComicRepository = localComicRepository)
        val events = mutableListOf<LibraryEvent>()
        val eventJob = launch { viewModel.events.collect { events.add(it) } }
        advanceUntilIdle()

        viewModel.importLocalComic("content://cbz/1")
        advanceUntilIdle()
        viewModel.importLocalComic("content://cbz/bad")
        advanceUntilIdle()

        assertEquals(
            listOf(LibraryEvent.ImportSuccess("New Comic"), LibraryEvent.ImportFailed),
            events,
        )
        coVerify { localComicRepository.importFromUri("content://cbz/1", false) }
        coVerify { localComicRepository.importFromUri("content://cbz/bad", false) }
        eventJob.cancel()
    }

    @Test
    fun `series actions delegate to library and offline repositories`() = runTest {
        val libraryRepository: LibraryRepository = mockk(relaxed = true)
        val offlineRepository: OfflineRepository = mockk(relaxed = true)
        coEvery { libraryRepository.setWantToRead(any(), any(), any()) } returns Result.success(Unit)
        coEvery { libraryRepository.markSeriesRead(any(), any(), any()) } returns Result.success(Unit)
        coEvery { libraryRepository.resetProgress(any(), any(), any(), any()) } returns Result.success(Unit)
        coEvery { offlineRepository.pinSeries(any(), any()) } returns Result.success(Unit)

        val viewModel = createViewModel(
            libraryRepository = libraryRepository,
            offlineRepository = offlineRepository,
        )
        val series = Series(
            serverId = "default",
            id = 99,
            libraryId = 1,
            name = "Test Series",
            format = ContentFormat.ARCHIVE,
            pages = 100,
            pagesRead = 20,
            isWantToRead = false,
        )

        viewModel.toggleWantToRead(series)
        viewModel.markSeriesRead("default", 99, true)
        viewModel.downloadSeries("default", 99)
        viewModel.removeSeriesDownload("default", 99)
        viewModel.resetSeriesProgress("default", 99)
        viewModel.deleteLocalComic(10L)
        advanceUntilIdle()

        coVerify { libraryRepository.setWantToRead("default", 99, true) }
        coVerify { libraryRepository.markSeriesRead("default", 99, true) }
        coVerify { offlineRepository.pinSeries("default", 99) }
        coVerify { offlineRepository.removeSeriesDownload("default", 99) }
        coVerify { libraryRepository.resetProgress(serverId = "default", seriesId = 99, volumeId = null, chapterId = null) }
    }

    @Test
    fun `quickLaunchSeries resolves primary chapter and emits OpenChapter or ActionFailed`() = runTest {
        val libraryRepository: LibraryRepository = mockk(relaxed = true)
        coEvery { libraryRepository.resolveQuickLaunchTarget("default", 77) } returns Result.success(
            QuickLaunchTarget(
                serverId = "default",
                chapterId = 301,
                seriesId = 77,
                volumeId = 20,
                libraryId = 3,
            ),
        )
        coEvery { libraryRepository.resolveQuickLaunchTarget("default", 88) } returns Result.failure(RuntimeException("boom"))

        val viewModel = createViewModel(libraryRepository = libraryRepository)
        val events = mutableListOf<LibraryEvent>()
        val eventJob = launch { viewModel.events.collect { events += it } }
        advanceUntilIdle()

        viewModel.quickLaunchSeries("default", 77)
        advanceUntilIdle()
        viewModel.quickLaunchSeries("default", 88)
        advanceUntilIdle()

        assertEquals(
            listOf(
                LibraryEvent.OpenChapter(
                    serverId = "default",
                    chapterId = 301,
                    seriesId = 77,
                    volumeId = 20,
                    libraryId = 3,
                ),
                LibraryEvent.ActionFailed,
            ),
            events,
        )
        assertEquals(null, viewModel.uiState.value.quickLaunchingSeriesId)
        eventJob.cancel()
    }

    @Test
    fun `selectSource switches segments and observes active OPDS downloads`() = runTest {
        val opdsProfile = OpdsCatalogProfile(
            id = "cat-1",
            name = "Calibre-Web",
            catalogUrl = "https://books.example.com/opds",
        )
        val sourcesFlow = MutableStateFlow<List<ContentSource>>(
            listOf(
                ContentSource.Kavita(defaultProfile),
                ContentSource.Opds(opdsProfile),
                ContentSource.Local,
            ),
        )
        val downloadsFlow = MutableStateFlow(
            listOf(
                SourceDownloadItem(
                    id = "opds:cat-1:abc",
                    kind = SourceDownloadKind.OPDS_ACQUISITION,
                    sourceId = ContentSourceIds.opds("cat-1"),
                    sourceName = "Calibre-Web",
                    title = "Dune",
                    subtitle = "EPUB",
                    format = ContentFormat.EPUB,
                    status = DownloadStatus.DOWNLOADING,
                    progressFraction = 0.4f,
                ),
            ),
        )
        val sourceRepository: SourceRepository = mockk(relaxed = true) {
            every { observeSources() } returns sourcesFlow
            every { observeDownloads() } returns downloadsFlow
        }
        val authRepository: AuthRepository = mockk(relaxed = true)
        every { authRepository.authState } returns authStateFlow
        val libraryRepository: LibraryRepository = mockk(relaxed = true)
        every { libraryRepository.observeLibraries("default") } returns librariesFlow
        coEvery { libraryRepository.refreshLibraries("default") } returns Result.success(librariesFlow.value)
        every { libraryRepository.observePagedSeries(any(), any(), any(), any(), any(), any()) } returns MutableStateFlow(PagingData.empty())
        val localComicRepository: LocalComicRepository = mockk(relaxed = true)
        every { localComicRepository.observeLocalComics() } returns localComicsFlow
        val offlineRepository: OfflineRepository = mockk(relaxed = true)
        every { offlineRepository.observePinnedChapters() } returns pinnedChaptersFlow
        val settingsRepository: SettingsRepository = mockk(relaxed = true)
        every { settingsRepository.observePreferences() } returns prefsFlow
        val networkMonitor: NetworkMonitor = mockk(relaxed = true)
        every { networkMonitor.isOnline } returns isOnlineFlow

        val viewModel = LibraryViewModel(
            initialShowLocalTab = false,
            authRepository = authRepository,
            libraryRepository = libraryRepository,
            localComicRepository = localComicRepository,
            offlineRepository = offlineRepository,
            settingsRepository = settingsRepository,
            networkMonitor = networkMonitor,
            sourceRepository = sourceRepository,
        )
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        assertEquals(3, viewModel.uiState.value.sources.size)
        assertEquals(1, viewModel.uiState.value.activeOpdsDownloads.size)
        assertEquals("Dune", viewModel.uiState.value.activeOpdsDownloads.first().title)

        viewModel.selectSource(ContentSource.Opds(opdsProfile))
        advanceUntilIdle()
        assertEquals(LibrarySegment.OPDS, viewModel.uiState.value.selectedSegment)

        viewModel.selectSource(ContentSource.Local)
        advanceUntilIdle()
        assertEquals(LibrarySegment.LOCAL_DOWNLOADS, viewModel.uiState.value.selectedSegment)

        viewModel.selectSource(ContentSource.Kavita(defaultProfile))
        advanceUntilIdle()
        assertEquals(LibrarySegment.KAVITA, viewModel.uiState.value.selectedSegment)
        coVerify { authRepository.switchActiveServer("default") }

        viewModel.cancelOpdsDownload("opds:cat-1:abc")
        advanceUntilIdle()
        coVerify { sourceRepository.cancelOpdsDownload("opds:cat-1:abc") }

        collectJob.cancel()
    }

    @Test
    fun `local comics support read status filtering and sorting`() = runTest {
        localComicsFlow.value = listOf(
            LocalComic(
                id = 1L,
                uri = "file:///a.cbz",
                title = "Zeta",
                pageCount = 20,
                currentPage = 0,
                lastOpenedAtEpochMs = 100L,
                createdAtEpochMs = 300L,
            ),
            LocalComic(
                id = 2L,
                uri = "file:///b.cbz",
                title = "Alpha",
                pageCount = 20,
                currentPage = 9,
                lastOpenedAtEpochMs = 500L,
                createdAtEpochMs = 100L,
            ),
            LocalComic(
                id = 3L,
                uri = "file:///c.cbz",
                title = "Mid",
                pageCount = 20,
                currentPage = 19,
                lastOpenedAtEpochMs = 200L,
                createdAtEpochMs = 200L,
            ),
        )
        val viewModel = createViewModel(initialShowLocalTab = true)
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        // Default: SORT_NAME ascending
        assertEquals(listOf("Alpha", "Mid", "Zeta"), viewModel.uiState.value.localComics.map { it.title })

        // Toggle descending
        viewModel.toggleSortAscending()
        advanceUntilIdle()
        assertEquals(listOf("Zeta", "Mid", "Alpha"), viewModel.uiState.value.localComics.map { it.title })

        // Sort by CREATED_DATE ascending
        viewModel.toggleSortAscending()
        viewModel.updateSortField(SeriesSortField.CREATED_DATE)
        advanceUntilIdle()
        assertEquals(listOf("Alpha", "Mid", "Zeta"), viewModel.uiState.value.localComics.map { it.title })

        // Sort by LAST_MODIFIED_DATE descending
        viewModel.updateSortField(SeriesSortField.LAST_MODIFIED_DATE)
        viewModel.toggleSortAscending()
        advanceUntilIdle()
        assertEquals(listOf("Alpha", "Mid", "Zeta"), viewModel.uiState.value.localComics.map { it.title })

        // Sort by READ_PROGRESS descending
        viewModel.updateSortField(SeriesSortField.READ_PROGRESS)
        advanceUntilIdle()
        assertEquals(listOf("Mid", "Alpha", "Zeta"), viewModel.uiState.value.localComics.map { it.title })

        // Read status filters
        viewModel.updateReadFilter(ReadStatusFilter.UNREAD)
        advanceUntilIdle()
        assertEquals(listOf("Zeta"), viewModel.uiState.value.localComics.map { it.title })

        viewModel.updateReadFilter(ReadStatusFilter.IN_PROGRESS)
        advanceUntilIdle()
        assertEquals(listOf("Alpha"), viewModel.uiState.value.localComics.map { it.title })

        viewModel.updateReadFilter(ReadStatusFilter.COMPLETED)
        advanceUntilIdle()
        assertEquals(listOf("Mid"), viewModel.uiState.value.localComics.map { it.title })

        collectJob.cancel()
    }
}
