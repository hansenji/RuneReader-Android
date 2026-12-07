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
            id = 7,
            libraryId = 1,
            name = "Collected Series",
            format = ContentFormat.ARCHIVE,
            pages = 100,
            pagesRead = 10,
        )
        coEvery { libraryRepository.getSeriesInCollection(11) } returns Result.success(listOf(series))
        every { offlineRepository.observePinnedChapters() } returns MutableStateFlow(
            listOf(
                PinnedChapterSummary(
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
        coEvery { libraryRepository.getReadingListItems(22) } returnsMany listOf(
            Result.failure(RuntimeException("offline")),
            Result.success(items),
        )

        val viewModel = ReadingListDetailViewModel(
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
}
