package dev.vikingsen.runereader.feature.library.impl

import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.Chapter
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.PinnedChapterSummary
import dev.vikingsen.runereader.core.model.Series
import dev.vikingsen.runereader.core.model.Volume
import dev.vikingsen.runereader.domain.model.SeriesDetail
import dev.vikingsen.runereader.domain.network.NetworkMonitor
import dev.vikingsen.runereader.domain.repository.LibraryRepository
import dev.vikingsen.runereader.domain.repository.OfflineRepository
import dev.vikingsen.runereader.domain.repository.SettingsRepository
import dev.vikingsen.runereader.feature.library.impl.ui.SeriesDetailTab
import dev.vikingsen.runereader.feature.library.impl.ui.SeriesDetailViewModel
import io.mockk.coEvery
import io.mockk.coVerify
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
class SeriesDetailViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val downloadStatesFlow = MutableStateFlow<Map<Int, DownloadStatus>>(emptyMap())
    private val pinnedChaptersFlow = MutableStateFlow<List<PinnedChapterSummary>>(emptyList())
    private val isOnlineFlow = MutableStateFlow(true)
    private val seriesDetailFlow = MutableStateFlow<SeriesDetail?>(null)

    private fun sampleDetail(): SeriesDetail {
        val ch1 = Chapter(
            serverId = "default",
            id = 101,
            volumeId = 10,
            seriesId = 1,
            number = "1",
            minNumber = 1f,
            maxNumber = 1f,
            range = "1",
            title = "Chapter 1",
            pages = 20,
            pagesRead = 20,
            isSpecial = false,
        )
        val ch2 = Chapter(
            serverId = "default",
            id = 102,
            volumeId = 10,
            seriesId = 1,
            number = "2",
            minNumber = 2f,
            maxNumber = 2f,
            range = "2",
            title = "Chapter 2",
            pages = 30,
            pagesRead = 12,
            isSpecial = false,
        )
        val ch3 = Chapter(
            serverId = "default",
            id = 103,
            volumeId = 10,
            seriesId = 1,
            number = "3",
            minNumber = 3f,
            maxNumber = 3f,
            range = "3",
            title = "Chapter 3",
            pages = 25,
            pagesRead = 0,
            isSpecial = false,
        )
        val special = Chapter(
            serverId = "default",
            id = 104,
            volumeId = 0,
            seriesId = 1,
            number = "0",
            minNumber = 0f,
            maxNumber = 0f,
            range = "0",
            title = "Omake",
            pages = 8,
            pagesRead = 0,
            isSpecial = true,
        )
        return SeriesDetail(
            series = Series(
                serverId = "default",
                id = 1,
                libraryId = 3,
                libraryName = "Manga",
                name = "Test Manga",
                summary = "Synopsis text",
                format = ContentFormat.ARCHIVE,
                pages = 83,
                pagesRead = 32,
                isWantToRead = false,
            ),
            volumes = listOf(
                Volume(
                    serverId = "default",
                    id = 10,
                    seriesId = 1,
                    number = 1,
                    minNumber = 1f,
                    maxNumber = 3f,
                    name = "Volume 1",
                    pages = 75,
                    pagesRead = 32,
                    chapters = listOf(ch1, ch2, ch3),
                ),
            ),
            specials = listOf(special),
        )
    }

    private fun createViewModel(
        serverId: String = "default",
        seriesId: Int = 1,
        libraryRepository: LibraryRepository = mockk(relaxed = true),
        offlineRepository: OfflineRepository = mockk(relaxed = true),
        settingsRepository: SettingsRepository = mockk<SettingsRepository>(relaxed = true).also {
            every { it.observePreferences() } returns MutableStateFlow(AppPreferences())
        },
        networkMonitor: NetworkMonitor = mockk(relaxed = true),
    ): SeriesDetailViewModel {
        every { libraryRepository.observeSeriesDetail(serverId, seriesId) } returns seriesDetailFlow
        every { offlineRepository.observeDownloadStates(serverId) } returns downloadStatesFlow
        every { offlineRepository.observePinnedChapters() } returns pinnedChaptersFlow
        every { networkMonitor.isOnline } returns isOnlineFlow

        return SeriesDetailViewModel(
            serverId = serverId,
            seriesId = seriesId,
            libraryRepository = libraryRepository,
            offlineRepository = offlineRepository,
            settingsRepository = settingsRepository,
            networkMonitor = networkMonitor,
        )
    }

    @Test
    fun `loads series detail and selects in-progress chapter as primaryChapter`() = runTest {
        val libraryRepository: LibraryRepository = mockk(relaxed = true)
        val detail = sampleDetail()
        coEvery { libraryRepository.getSeriesDetail("default", 1) } coAnswers {
            seriesDetailFlow.value = detail
            Result.success(detail)
        }

        val viewModel = createViewModel(libraryRepository = libraryRepository)
        val job = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertFalse(state.hasError)
        assertEquals(SeriesDetailTab.VOLUMES, state.selectedTab)
        assertEquals(102, state.primaryChapter?.id)
        job.cancel()
    }

    @Test
    fun `merges live download states into chapters volumes and series`() = runTest {
        val libraryRepository: LibraryRepository = mockk(relaxed = true)
        val initialDetail = sampleDetail()
        coEvery { libraryRepository.getSeriesDetail("default", 1) } coAnswers {
            seriesDetailFlow.value = initialDetail
            Result.success(initialDetail)
        }

        val viewModel = createViewModel(libraryRepository = libraryRepository)
        val job = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        downloadStatesFlow.value = mapOf(
            101 to DownloadStatus.DOWNLOADED,
            102 to DownloadStatus.DOWNLOADING,
        )
        advanceUntilIdle()

        val detail = viewModel.uiState.value.detail!!
        val volume = detail.volumes.first()
        assertEquals(DownloadStatus.DOWNLOADED, volume.chapters[0].downloadStatus)
        assertEquals(DownloadStatus.DOWNLOADING, volume.chapters[1].downloadStatus)
        assertEquals(DownloadStatus.DOWNLOADING, volume.downloadStatus)
        assertEquals(DownloadStatus.DOWNLOADING, detail.series.downloadStatus)
        job.cancel()
    }

    @Test
    fun `toggleWantToRead markRead download and resetProgress delegate to repositories`() = runTest {
        val libraryRepository: LibraryRepository = mockk(relaxed = true)
        val offlineRepository: OfflineRepository = mockk(relaxed = true)
        val detail = sampleDetail()
        coEvery { libraryRepository.getSeriesDetail("default", 1) } coAnswers {
            if (seriesDetailFlow.value == null) {
                seriesDetailFlow.value = detail
            }
            Result.success(seriesDetailFlow.value!!)
        }
        coEvery { libraryRepository.setWantToRead("default", 1, true) } coAnswers {
            seriesDetailFlow.value = seriesDetailFlow.value?.let {
                it.copy(series = it.series.copy(isWantToRead = true))
            }
            Result.success(Unit)
        }
        coEvery { libraryRepository.markSeriesRead("default", 1, true) } returns Result.success(Unit)
        coEvery { libraryRepository.markVolumeRead("default", 1, 10, true) } returns Result.success(Unit)
        coEvery { libraryRepository.markChapterRead("default", 1, 10, 102, true) } returns Result.success(Unit)
        coEvery { libraryRepository.resetProgress("default", 1, 10, 102) } returns Result.success(Unit)
        coEvery { offlineRepository.pinSeries("default", 1) } returns Result.success(Unit)
        coEvery { offlineRepository.pinVolume("default", 10, 1) } returns Result.success(Unit)
        coEvery { offlineRepository.pinChapter("default", 102, 1, 10) } returns Result.success(Unit)

        val viewModel = createViewModel(
            libraryRepository = libraryRepository,
            offlineRepository = offlineRepository,
        )
        val job = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        viewModel.toggleWantToRead()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.detail!!.series.isWantToRead)

        viewModel.downloadSeries()
        viewModel.downloadVolume(10)
        viewModel.downloadChapter(102, 10)
        viewModel.cancelChapterDownload(102)
        viewModel.removeChapterDownload(102)
        viewModel.removeVolumeDownload(10)
        viewModel.removeSeriesDownload()
        viewModel.markSeriesRead(true)
        viewModel.markVolumeRead(10, true)
        viewModel.markChapterRead(10, 102, true)
        viewModel.resetProgress(10, 102)
        advanceUntilIdle()

        coVerify { libraryRepository.setWantToRead("default", 1, true) }
        coVerify { offlineRepository.pinSeries("default", 1) }
        coVerify { offlineRepository.pinVolume("default", 10, 1) }
        coVerify { offlineRepository.pinChapter("default", 102, 1, 10) }
        coVerify { offlineRepository.cancelDownload("default", 102) }
        coVerify { offlineRepository.removeChapterDownload("default", 102) }
        coVerify { offlineRepository.removeVolumeDownload("default", 10) }
        coVerify { offlineRepository.removeSeriesDownload("default", 1) }
        coVerify { libraryRepository.markSeriesRead("default", 1, true) }
        coVerify { libraryRepository.markVolumeRead("default", 1, 10, true) }
        coVerify { libraryRepository.markChapterRead("default", 1, 10, 102, true) }
        coVerify { libraryRepository.resetProgress("default", 1, 10, 102) }
        job.cancel()
    }

    @Test
    fun `error state recovers on refresh`() = runTest {
        val libraryRepository: LibraryRepository = mockk(relaxed = true)
        val detail = sampleDetail()
        var attempt = 0
        coEvery { libraryRepository.getSeriesDetail("default", 1) } coAnswers {
            attempt++
            if (attempt == 1) {
                Result.failure(RuntimeException("Network down"))
            } else {
                seriesDetailFlow.value = detail
                Result.success(detail)
            }
        }

        val viewModel = createViewModel(libraryRepository = libraryRepository)
        val job = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.hasError)
        viewModel.refresh()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.hasError)
        assertEquals("Test Manga", viewModel.uiState.value.detail?.series?.name)
        job.cancel()
    }

    @Test
    fun `renders cached Room SeriesDetail immediately even when offline refresh fails`() = runTest {
        val libraryRepository: LibraryRepository = mockk(relaxed = true)
        seriesDetailFlow.value = sampleDetail()
        isOnlineFlow.value = false
        coEvery { libraryRepository.getSeriesDetail("default", 1) } returns Result.failure(RuntimeException("Offline"))

        val viewModel = createViewModel(libraryRepository = libraryRepository)
        val job = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertFalse(state.hasError)
        assertEquals("Test Manga", state.detail?.series?.name)
        assertEquals(102, state.primaryChapter?.id)
        job.cancel()
    }

    @Test
    fun `markDownloadNotificationPromptShown persists via SettingsRepository`() = runTest {
        val libraryRepository: LibraryRepository = mockk(relaxed = true)
        coEvery { libraryRepository.getSeriesDetail("default", 1) } returns Result.success(sampleDetail())
        val prefsFlow = MutableStateFlow(AppPreferences())
        val settingsRepository = object : SettingsRepository {
            override fun observePreferences() = prefsFlow
            override suspend fun updatePreferences(transform: (AppPreferences) -> AppPreferences) {
                prefsFlow.value = transform(prefsFlow.value)
            }
        }

        val viewModel = createViewModel(
            libraryRepository = libraryRepository,
            settingsRepository = settingsRepository,
        )
        val job = launch { viewModel.downloadNotificationPromptShown.collect {} }
        advanceUntilIdle()
        assertEquals(false, viewModel.downloadNotificationPromptShown.value)

        viewModel.markDownloadNotificationPromptShown()
        advanceUntilIdle()
        assertEquals(true, viewModel.downloadNotificationPromptShown.value)
        assertTrue(prefsFlow.value.downloadNotificationPromptShown)
        job.cancel()
    }
}
