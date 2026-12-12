package dev.vikingsen.runereader.feature.library.impl

import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.PinnedChapterSummary
import dev.vikingsen.runereader.core.model.ReadingListItem
import dev.vikingsen.runereader.core.model.Series
import dev.vikingsen.runereader.domain.network.NetworkMonitor
import dev.vikingsen.runereader.domain.repository.LibraryRepository
import dev.vikingsen.runereader.domain.repository.OfflineRepository
import dev.vikingsen.runereader.domain.repository.SettingsRepository
import dev.vikingsen.runereader.feature.library.impl.ui.CollectionDetailViewModel
import dev.vikingsen.runereader.feature.library.impl.ui.ReadingListDetailViewModel
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CollectionAndReadingListViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    @Test
    fun `CollectionDetailViewModel loads collection series and merges download status`() = runTest {
        val libraryRepository: LibraryRepository = mockk(relaxed = true)
        val offlineRepository: OfflineRepository = mockk(relaxed = true)
        val settingsRepository: SettingsRepository = mockk(relaxed = true)
        val networkMonitor: NetworkMonitor = mockk(relaxed = true)

        val series = Series(
            serverId = "default",
            id = 7,
            libraryId = 1,
            name = "Collected Series",
            format = ContentFormat.ARCHIVE,
            pages = 100,
            pagesRead = 10,
        )
        val seriesFlow = MutableStateFlow<List<Series>>(emptyList())
        every { libraryRepository.observeSeriesInCollection("default", 11) } returns seriesFlow
        coEvery { libraryRepository.getSeriesInCollection("default", 11) } coAnswers {
            seriesFlow.value = listOf(series)
            Result.success(listOf(series))
        }
        every { offlineRepository.observePinnedChapters() } returns MutableStateFlow(
            listOf(
                PinnedChapterSummary(
                    serverId = "default",
                    chapterId = 701,
                    seriesId = 7,
                    volumeId = 70,
                    seriesName = "Collected Series",
                    chapterTitle = "Ch. 1",
                    totalPages = 20,
                    downloadedPages = 20,
                    totalBytes = 1000L,
                    status = DownloadStatus.DOWNLOADED,
                ),
            ),
        )
        every { settingsRepository.observePreferences() } returns MutableStateFlow(AppPreferences())
        every { networkMonitor.isOnline } returns MutableStateFlow(true)

        val viewModel = CollectionDetailViewModel(
            serverId = "default",
            collectionId = 11,
            title = "Favorites",
            libraryRepository = libraryRepository,
            offlineRepository = offlineRepository,
            settingsRepository = settingsRepository,
            networkMonitor = networkMonitor,
        )
        val job = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("Favorites", state.title)
        assertFalse(state.isLoading)
        assertEquals(1, state.series.size)
        assertEquals(DownloadStatus.DOWNLOADED, state.series.first().downloadStatus)
        job.cancel()
    }

    @Test
    fun `ReadingListDetailViewModel loads items and recovers from error on refresh`() = runTest {
        val libraryRepository: LibraryRepository = mockk(relaxed = true)
        val items = listOf(
            ReadingListItem(
                serverId = "default",
                id = 1,
                readingListId = 22,
                seriesId = 5,
                seriesName = "Crossover",
                volumeId = 50,
                volumeNumber = "1",
                chapterId = 500,
                chapterNumber = "1",
                title = "Part 1",
                sortOrder = 0,
            ),
        )
        val itemsFlow = MutableStateFlow<List<ReadingListItem>>(emptyList())
        every { libraryRepository.observeReadingListItems("default", 22) } returns itemsFlow
        var attempt = 0
        coEvery { libraryRepository.getReadingListItems("default", 22) } coAnswers {
            attempt++
            if (attempt == 1) {
                Result.failure(RuntimeException("offline"))
            } else {
                itemsFlow.value = items
                Result.success(items)
            }
        }

        val viewModel = ReadingListDetailViewModel(
            serverId = "default",
            readingListId = 22,
            title = "Event Order",
            libraryRepository = libraryRepository,
        )
        val job = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.hasError)
        viewModel.refresh()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.hasError)
        assertEquals(1, viewModel.uiState.value.items.size)
        assertEquals("Crossover", viewModel.uiState.value.items.first().seriesName)
        job.cancel()
    }

    @Test
    fun `CollectionDetailViewModel and ReadingListDetailViewModel render cached Room data offline`() = runTest {
        val libraryRepository: LibraryRepository = mockk(relaxed = true)
        val offlineRepository: OfflineRepository = mockk(relaxed = true)
        val settingsRepository: SettingsRepository = mockk(relaxed = true)
        val networkMonitor: NetworkMonitor = mockk(relaxed = true)

        val cachedSeries = listOf(
            Series(serverId = "default", id = 7, libraryId = 1, name = "Cached Series", format = ContentFormat.ARCHIVE, pages = 50, pagesRead = 5),
        )
        val cachedItems = listOf(
            ReadingListItem(
                serverId = "default",
                id = 1,
                readingListId = 22,
                seriesId = 7,
                seriesName = "Cached Series",
                volumeId = 70,
                chapterId = 700,
                sortOrder = 0,
            ),
        )
        every { libraryRepository.observeSeriesInCollection("default", 11) } returns MutableStateFlow(cachedSeries)
        every { libraryRepository.observeReadingListItems("default", 22) } returns MutableStateFlow(cachedItems)
        coEvery { libraryRepository.getSeriesInCollection("default", 11) } returns Result.failure(RuntimeException("offline"))
        coEvery { libraryRepository.getReadingListItems("default", 22) } returns Result.failure(RuntimeException("offline"))
        every { offlineRepository.observePinnedChapters() } returns MutableStateFlow(emptyList())
        every { settingsRepository.observePreferences() } returns MutableStateFlow(AppPreferences())
        every { networkMonitor.isOnline } returns MutableStateFlow(false)

        val collectionVm = CollectionDetailViewModel(
            serverId = "default",
            collectionId = 11,
            title = "Favorites",
            libraryRepository = libraryRepository,
            offlineRepository = offlineRepository,
            settingsRepository = settingsRepository,
            networkMonitor = networkMonitor,
        )
        val readingListVm = ReadingListDetailViewModel(
            serverId = "default",
            readingListId = 22,
            title = "Event Order",
            libraryRepository = libraryRepository,
        )
        val j1 = launch { collectionVm.uiState.collect {} }
        val j2 = launch { readingListVm.uiState.collect {} }
        advanceUntilIdle()

        assertFalse(collectionVm.uiState.value.isLoading)
        assertFalse(collectionVm.uiState.value.hasError)
        assertEquals(cachedSeries, collectionVm.uiState.value.series)

        assertFalse(readingListVm.uiState.value.isLoading)
        assertFalse(readingListVm.uiState.value.hasError)
        assertEquals(cachedItems, readingListVm.uiState.value.items)

        j1.cancel()
        j2.cancel()
    }
}
