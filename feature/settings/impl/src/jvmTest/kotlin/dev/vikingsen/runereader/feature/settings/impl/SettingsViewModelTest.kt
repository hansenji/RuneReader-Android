package dev.vikingsen.runereader.feature.settings.impl

import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.DictionaryCatalogEntry
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.FitMode
import dev.vikingsen.runereader.core.model.OfflineStorageStats
import dev.vikingsen.runereader.core.model.PageSource
import dev.vikingsen.runereader.core.model.PinnedChapterSummary
import dev.vikingsen.runereader.core.model.PrefetchScope
import dev.vikingsen.runereader.core.model.ReaderBackground
import dev.vikingsen.runereader.core.model.ReaderChapterInfo
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.model.ReaderScreenTimeout
import dev.vikingsen.runereader.core.model.ReadingProgress
import dev.vikingsen.runereader.core.model.SeriesReaderOverride
import dev.vikingsen.runereader.core.model.ServerProfile
import dev.vikingsen.runereader.domain.repository.AuthRepository
import dev.vikingsen.runereader.domain.repository.DictionaryRepository
import dev.vikingsen.runereader.domain.repository.OfflineRepository
import dev.vikingsen.runereader.domain.repository.ReaderRepository
import dev.vikingsen.runereader.domain.repository.SettingsRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private lateinit var authRepository: FakeAuthRepository
    private lateinit var settingsRepository: FakeSettingsRepository
    private lateinit var offlineRepository: FakeOfflineRepository
    private lateinit var readerRepository: FakeReaderRepository
    private lateinit var viewModel: SettingsViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        authRepository = FakeAuthRepository()
        settingsRepository = FakeSettingsRepository()
        offlineRepository = FakeOfflineRepository()
        readerRepository = FakeReaderRepository()
        viewModel = SettingsViewModel(
            authRepository = authRepository,
            settingsRepository = settingsRepository,
            offlineRepository = offlineRepository,
            readerRepository = readerRepository,
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `uiState combines auth, preferences, storage stats, and pinned chapters`() = runTest {
        val collectorJob = backgroundScope.launch { viewModel.uiState.collect {} }

        val pinned = listOf(
            PinnedChapterSummary(
                serverId = "default",
                chapterId = 42,
                seriesId = 10,
                volumeId = 20,
                seriesName = "Saga",
                chapterTitle = "Chapter 1",
                totalPages = 24,
                downloadedPages = 24,
                totalBytes = 4_096_000L,
                status = DownloadStatus.DOWNLOADED,
            ),
        )
        val profile = ServerProfile(
            id = "default",
            name = "Home Kavita",
            serverUrl = "https://example.invalid",
            username = "reader",
        )
        val expectedAuth = AuthState.Authenticated(
            profiles = listOf(profile),
            activeServerId = "default",
            expiredServerIds = setOf("default"),
        )
        authRepository.authStateFlow.value = expectedAuth
        offlineRepository.storageStatsFlow.value = OfflineStorageStats(
            pinnedBytes = 4_096_000L,
            prefetchBytes = 1_024_000L,
            pinnedChapterCount = 1,
            prefetchCacheLimitMb = 1024,
        )
        offlineRepository.pinnedChaptersFlow.value = pinned
        settingsRepository.preferencesFlow.value = AppPreferences(prefetchCacheLimitMb = 1024)

        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(expectedAuth, state.authState)
        assertEquals(pinned, state.pinnedChapters)
        assertEquals(4_096_000L, state.storageStats.pinnedBytes)
        assertEquals(1_024_000L, state.storageStats.prefetchBytes)
        assertEquals(1024, state.preferences.prefetchCacheLimitMb)

        collectorJob.cancel()
    }

    @Test
    fun `reader and offline preference updates persist via SettingsRepository`() = runTest {
        val collectorJob = backgroundScope.launch { viewModel.uiState.collect {} }

        viewModel.onReaderModeSelected(ReaderMode.RTL)
        viewModel.onFitModeSelected(FitMode.WIDTH)
        viewModel.onDoublePageModeSelected(DoublePageMode.ALWAYS)
        viewModel.onCoverOffsetChanged(false)
        viewModel.onVolumeKeysChanged(true)
        viewModel.onReaderBackgroundSelected(ReaderBackground.DARK_BG)
        viewModel.onReaderScreenTimeoutSelected(ReaderScreenTimeout.TEN_MINUTES)
        viewModel.onShowPageCounterChanged(false)
        viewModel.onPrefetchScopeSelected(PrefetchScope.CURRENT_VOLUME)
        viewModel.onPrefetchWifiOnlyChanged(false)
        viewModel.onDownloadsWifiOnlyChanged(true)
        viewModel.onPrefetchCacheLimitSelected(2048)

        advanceUntilIdle()

        val prefs = viewModel.uiState.value.preferences
        assertEquals(ReaderMode.RTL, prefs.defaultReaderMode)
        assertEquals(FitMode.WIDTH, prefs.defaultFitMode)
        assertEquals(DoublePageMode.ALWAYS, prefs.defaultDoublePageMode)
        assertFalse(prefs.coverOffsetEnabled)
        assertTrue(prefs.volumeKeysEnabled)
        assertEquals(ReaderBackground.DARK_BG, prefs.readerBackground)
        assertEquals(ReaderScreenTimeout.TEN_MINUTES, prefs.readerScreenTimeout)
        assertFalse(prefs.showPageCounterWhenHudHidden)
        assertEquals(PrefetchScope.CURRENT_VOLUME, prefs.prefetchScope)
        assertFalse(prefs.prefetchWifiOnly)
        assertTrue(prefs.downloadsWifiOnly)
        assertEquals(2048, prefs.prefetchCacheLimitMb)
        assertEquals(1, offlineRepository.evictToLimitCalls)
        assertEquals(1, offlineRepository.reschedulePendingDownloadsCalls)

        collectorJob.cancel()
    }

    @Test
    fun `onSyncProgressNow handles flushed updates, zero updates, and failure`() = runTest {
        val collectorJob = backgroundScope.launch { viewModel.uiState.collect {} }

        readerRepository.flushResult = Result.success(3)
        viewModel.onSyncProgressNow()
        advanceUntilIdle()
        assertEquals(SettingsStatusMessage.SyncSuccess(3), viewModel.uiState.value.statusMessage)
        assertFalse(viewModel.uiState.value.isSyncing)

        viewModel.onStatusMessageConsumed()
        readerRepository.flushResult = Result.success(0)
        viewModel.onSyncProgressNow()
        advanceUntilIdle()
        assertEquals(SettingsStatusMessage.SyncUpToDate, viewModel.uiState.value.statusMessage)

        viewModel.onStatusMessageConsumed()
        readerRepository.flushResult = Result.failure(IllegalStateException("offline"))
        viewModel.onSyncProgressNow()
        advanceUntilIdle()
        assertEquals(SettingsStatusMessage.SyncFailed, viewModel.uiState.value.statusMessage)
        assertFalse(viewModel.uiState.value.isSyncing)

        collectorJob.cancel()
    }

    @Test
    fun `onClearPrefetchCache clears unpinned cache and emits status`() = runTest {
        val collectorJob = backgroundScope.launch { viewModel.uiState.collect {} }

        viewModel.onClearPrefetchCache()
        advanceUntilIdle()

        assertEquals(1, offlineRepository.clearPrefetchCalls)
        assertEquals(SettingsStatusMessage.PrefetchCacheCleared, viewModel.uiState.value.statusMessage)
        assertFalse(viewModel.uiState.value.isClearingCache)

        collectorJob.cancel()
    }

    @Test
    fun `remove and cancel pinned chapter call OfflineRepository`() = runTest {
        val collectorJob = backgroundScope.launch { viewModel.uiState.collect {} }

        viewModel.onRemovePinnedChapter("default", 101)
        advanceUntilIdle()
        assertEquals(listOf("default" to 101), offlineRepository.removedChapters)
        assertEquals(SettingsStatusMessage.PinnedDownloadRemoved, viewModel.uiState.value.statusMessage)

        viewModel.onCancelChapterDownload("default", 202)
        advanceUntilIdle()
        assertEquals(listOf("default" to 202), offlineRepository.cancelledChapters)
        assertEquals(SettingsStatusMessage.DownloadCancelled, viewModel.uiState.value.statusMessage)

        collectorJob.cancel()
    }

    @Test
    fun `failed dictionary download shows its error in the open dialog, or as a status message once it is closed`() = runTest {
        val entry = DictionaryCatalogEntry(id = "it", name = "Italian", languageCode = "it", downloadUrl = "https://example.invalid/it.zip")
        val dictionaryRepository = mockk<DictionaryRepository> {
            every { observeInstalledDictionaries() } returns flowOf(emptyList())
            every { observeDownloadProgress() } returns MutableStateFlow(emptyMap())
            every { getCatalogEntries() } returns listOf(entry)
            coEvery { downloadDictionary(entry) } returns Result.failure(IllegalStateException("No connection"))
        }
        val viewModel = SettingsViewModel(
            authRepository = authRepository,
            settingsRepository = settingsRepository,
            offlineRepository = offlineRepository,
            readerRepository = readerRepository,
            dictionaryRepository = dictionaryRepository,
        )
        backgroundScope.launch { viewModel.uiState.collect {} }

        viewModel.onSetShowDictionaryCatalogDialog(true)
        viewModel.onDownloadDictionary(entry)
        advanceUntilIdle()
        assertEquals(mapOf("it" to "No connection"), viewModel.uiState.value.dictionaryDownloadErrors)
        assertEquals(null, viewModel.uiState.value.statusMessage)

        viewModel.onDownloadDictionary(entry)
        viewModel.onSetShowDictionaryCatalogDialog(false)
        advanceUntilIdle()
        assertEquals(emptyMap<String, String>(), viewModel.uiState.value.dictionaryDownloadErrors)
        assertEquals(SettingsStatusMessage.DictionaryInstallFailed("No connection"), viewModel.uiState.value.statusMessage)
    }

    @Test
    fun `disconnect confirmation dialog and remove server profile flow`() = runTest {
        val collectorJob = backgroundScope.launch { viewModel.uiState.collect {} }
        val profile = ServerProfile(
            id = "default",
            name = "Home Kavita",
            serverUrl = "https://example.invalid",
            username = "reader",
        )
        authRepository.authStateFlow.value = AuthState.Authenticated(
            profiles = listOf(profile),
            activeServerId = "default",
        )
        advanceUntilIdle()

        viewModel.onRequestDisconnect("default")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.showDisconnectConfirmDialog)

        viewModel.onDismissDisconnectDialog()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.showDisconnectConfirmDialog)
        assertTrue(authRepository.removedServerIds.isEmpty())

        viewModel.onRequestDisconnect("default")
        advanceUntilIdle()
        viewModel.onConfirmDisconnect()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.showDisconnectConfirmDialog)
        assertEquals(listOf("default"), authRepository.removedServerIds)
        assertEquals(AuthState.Unauthenticated, viewModel.uiState.value.authState)
        assertEquals(SettingsStatusMessage.Disconnected, viewModel.uiState.value.statusMessage)

        collectorJob.cancel()
    }

    @Test
    fun `connect server, switch server, and reauthenticate emit expected navigation events`() = runTest {
        viewModel.onConnectServerClick()
        assertEquals(
            SettingsNavigationEvent.OpenLogin(isReauth = false, reauthServerId = null, isAddingServer = false),
            viewModel.navigationEvents.first(),
        )

        viewModel.onSwitchServerClick()
        assertEquals(
            SettingsNavigationEvent.OpenLogin(isReauth = false, reauthServerId = null, isAddingServer = true),
            viewModel.navigationEvents.first(),
        )

        viewModel.onReauthenticateClick("default")
        assertEquals(
            SettingsNavigationEvent.OpenLogin(isReauth = true, reauthServerId = "default", isAddingServer = false),
            viewModel.navigationEvents.first(),
        )
    }

    @Test
    fun `onConfirmEditKavitaServer updates server name and kosyncEnabled`() = runTest {
        val collectorJob = backgroundScope.launch { viewModel.uiState.collect {} }

        viewModel.onConfirmEditKavitaServer("srv-1", "Home Kavita", true)
        advanceUntilIdle()

        assertEquals(Triple("srv-1", "Home Kavita", true), authRepository.lastUpdatedProfile)
        collectorJob.cancel()
    }

    private class FakeAuthRepository : AuthRepository {
        val authStateFlow = MutableStateFlow<AuthState>(AuthState.LocalOnly)
        override val authState: StateFlow<AuthState> = authStateFlow.asStateFlow()
        override val sessionExpiredEvents: Flow<String> = MutableSharedFlow()
        val logoutCalls = mutableListOf<Boolean>()
        val removedServerIds = mutableListOf<String>()
        var lastUpdatedProfile: Triple<String, String, Boolean>? = null

        override suspend fun login(
            serverUrl: String,
            username: String,
            password: String,
            displayName: String?,
            kosyncEnabled: Boolean,
        ): Result<Unit> = Result.success(Unit)

        override suspend fun switchActiveServer(serverId: String) = Unit

        override suspend fun renameServerProfile(serverId: String, newName: String) = Unit

        override suspend fun updateServerProfile(serverId: String, name: String, kosyncEnabled: Boolean) {
            lastUpdatedProfile = Triple(serverId, name, kosyncEnabled)
        }

        override suspend fun removeServerProfile(serverId: String) {
            removedServerIds += serverId
            authStateFlow.value = AuthState.Unauthenticated
        }

        override suspend fun enterLocalOnlyMode() {
            authStateFlow.value = AuthState.LocalOnly
        }

        override suspend fun logout(clearLocalServerSessionOnly: Boolean) {
            logoutCalls += clearLocalServerSessionOnly
            authStateFlow.value = AuthState.Unauthenticated
        }
    }

    private class FakeSettingsRepository : SettingsRepository {
        val preferencesFlow = MutableStateFlow(AppPreferences())

        override fun observePreferences(): Flow<AppPreferences> = preferencesFlow

        override suspend fun updatePreferences(transform: (AppPreferences) -> AppPreferences) {
            preferencesFlow.update(transform)
        }
    }

    private class FakeOfflineRepository : OfflineRepository {
        val storageStatsFlow = MutableStateFlow(
            OfflineStorageStats(
                pinnedBytes = 0L,
                prefetchBytes = 0L,
                pinnedChapterCount = 0,
                prefetchCacheLimitMb = 512,
            ),
        )
        val pinnedChaptersFlow = MutableStateFlow<List<PinnedChapterSummary>>(emptyList())

        var clearPrefetchCalls = 0
        var evictToLimitCalls = 0
        var reschedulePendingDownloadsCalls = 0
        val removedChapters = mutableListOf<Pair<String, Int>>()
        val cancelledChapters = mutableListOf<Pair<String, Int>>()

        override fun startPrefetch(chapterInfo: ReaderChapterInfo, currentPage: Int) = Unit

        override suspend fun pinChapter(serverId: String, chapterId: Int, seriesId: Int, volumeId: Int): Result<Unit> =
            Result.success(Unit)

        override suspend fun pinVolume(serverId: String, volumeId: Int, seriesId: Int): Result<Unit> = Result.success(Unit)

        override suspend fun pinSeries(serverId: String, seriesId: Int): Result<Unit> = Result.success(Unit)

        override suspend fun removeChapterDownload(serverId: String, chapterId: Int) {
            removedChapters += serverId to chapterId
            pinnedChaptersFlow.update { list -> list.filterNot { it.serverId == serverId && it.chapterId == chapterId } }
        }

        override suspend fun removeVolumeDownload(serverId: String, volumeId: Int) = Unit

        override suspend fun removeSeriesDownload(serverId: String, seriesId: Int) = Unit

        override suspend fun cancelDownload(serverId: String, chapterId: Int) {
            cancelledChapters += serverId to chapterId
            pinnedChaptersFlow.update { list -> list.filterNot { it.serverId == serverId && it.chapterId == chapterId } }
        }

        override suspend fun reschedulePendingDownloads() {
            reschedulePendingDownloadsCalls++
        }

        override fun observeDownloadStates(serverId: String): Flow<Map<Int, DownloadStatus>> = MutableStateFlow(emptyMap())

        override fun observePinnedChapters(): Flow<List<PinnedChapterSummary>> = pinnedChaptersFlow

        override fun observeStorageStats(): Flow<OfflineStorageStats> = storageStatsFlow

        override suspend fun clearUnpinnedPrefetchCache() {
            clearPrefetchCalls++
            storageStatsFlow.update { it.copy(prefetchBytes = 0L) }
        }

        override suspend fun evictUnpinnedToLimit() {
            evictToLimitCalls++
        }
    }

    private class FakeReaderRepository : ReaderRepository {
        var flushResult: Result<Int> = Result.success(0)

        override suspend fun loadKavitaChapter(
            serverId: String,
            chapterId: Int,
            seriesId: Int,
            volumeId: Int,
            libraryId: Int,
        ): Result<ReaderChapterInfo> = Result.failure(UnsupportedOperationException())

        override suspend fun loadLocalComic(localComicId: Long): Result<ReaderChapterInfo> =
            Result.failure(UnsupportedOperationException())

        override suspend fun resolvePage(chapterInfo: ReaderChapterInfo, pageIndex: Int): PageSource =
            PageSource.LocalFile(pageIndex, "")

        override fun observeProgress(serverId: String?, chapterId: Int?, localComicId: Long?): Flow<ReadingProgress?> =
            MutableStateFlow(null)

        override suspend fun saveProgress(progress: ReadingProgress, immediate: Boolean) = Unit

        override suspend fun flushDirtyProgress(serverId: String?): Result<Int> = flushResult

        override suspend fun getSeriesReaderOverride(
            serverId: String?,
            seriesId: Int?,
            localComicId: Long?,
        ): SeriesReaderOverride? = null

        override suspend fun saveSeriesReaderOverride(override: SeriesReaderOverride) = Unit

        override suspend fun clearSeriesReaderOverride(
            serverId: String?,
            seriesId: Int?,
            localComicId: Long?,
        ) = Unit
    }
}
