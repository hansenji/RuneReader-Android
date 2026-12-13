package dev.vikingsen.runereader.data

import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.ContentSource
import dev.vikingsen.runereader.core.model.ContentSourceIds
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.LocalComic
import dev.vikingsen.runereader.core.model.OfflineStorageStats
import dev.vikingsen.runereader.core.model.OpdsAcquisition
import dev.vikingsen.runereader.core.model.OpdsCatalogProfile
import dev.vikingsen.runereader.core.model.OpdsEntry
import dev.vikingsen.runereader.core.model.OpdsFeed
import dev.vikingsen.runereader.core.model.OpdsSearchLink
import dev.vikingsen.runereader.core.model.OpdsServerType
import dev.vikingsen.runereader.core.model.PinnedChapterSummary
import dev.vikingsen.runereader.core.model.ReaderChapterInfo
import dev.vikingsen.runereader.core.model.ServerProfile
import dev.vikingsen.runereader.core.model.SourceDownloadKind
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.data.offline.DownloadQueueOutcome
import dev.vikingsen.runereader.data.offline.OpdsDownloadManager
import dev.vikingsen.runereader.data.offline.PinnedDownloadScheduler
import dev.vikingsen.runereader.data.repository.SourceRepositoryImpl
import dev.vikingsen.runereader.domain.repository.OfflineRepository
import dev.vikingsen.runereader.domain.repository.OpdsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SourceRepositoryAndOpdsDownloadTest {

    private class FakePreferencesManager(initial: AppPreferences = AppPreferences()) : PreferencesManager {
        private val flow = MutableStateFlow(initial)
        override val preferencesFlow: Flow<AppPreferences> = flow.asStateFlow()
        override suspend fun getPreferences(): AppPreferences = flow.value
        override suspend fun updatePreferences(transform: (AppPreferences) -> AppPreferences) {
            flow.value = transform(flow.value)
        }
        override suspend fun getServerProfile(serverId: String): ServerProfile? =
            flow.value.serverProfiles.firstOrNull { it.id == serverId }
        override suspend fun getOpdsCatalog(catalogId: String): OpdsCatalogProfile? =
            flow.value.opdsCatalogs.firstOrNull { it.id == catalogId }
        override suspend fun getServerUrl(): String? = flow.value.activeServerProfile?.serverUrl
        override suspend fun getServerUrl(serverId: String): String? = getServerProfile(serverId)?.serverUrl
        override suspend fun setSessionMetadata(serverUrl: String, username: String, isLocalOnly: Boolean) = Unit
    }

    private class FakeOfflineRepository(
        private val pinnedChapters: MutableStateFlow<List<PinnedChapterSummary>> = MutableStateFlow(emptyList()),
    ) : OfflineRepository {
        override fun startPrefetch(chapterInfo: ReaderChapterInfo, currentPage: Int) = Unit
        override suspend fun pinChapter(serverId: String, chapterId: Int, seriesId: Int, volumeId: Int) = Result.success(Unit)
        override suspend fun pinVolume(serverId: String, volumeId: Int, seriesId: Int) = Result.success(Unit)
        override suspend fun pinSeries(serverId: String, seriesId: Int) = Result.success(Unit)
        override suspend fun removeChapterDownload(serverId: String, chapterId: Int) = Unit
        override suspend fun removeVolumeDownload(serverId: String, volumeId: Int) = Unit
        override suspend fun removeSeriesDownload(serverId: String, seriesId: Int) = Unit
        override suspend fun cancelDownload(serverId: String, chapterId: Int) = Unit
        override suspend fun reschedulePendingDownloads() = Unit
        override fun observeDownloadStates(serverId: String): Flow<Map<Int, DownloadStatus>> = MutableStateFlow(emptyMap())
        override fun observePinnedChapters(): Flow<List<PinnedChapterSummary>> = pinnedChapters
        override fun observeStorageStats(): Flow<OfflineStorageStats> =
            MutableStateFlow(OfflineStorageStats(0L, 0L, 0, 200))
        override suspend fun clearUnpinnedPrefetchCache() = Unit
        override suspend fun evictUnpinnedToLimit() = Unit
    }

    private class FakeOpdsRepository(
        private val downloadHandler: suspend (
            catalogId: String,
            entry: OpdsEntry,
            acquisition: OpdsAcquisition,
            onProgress: (Float?) -> Unit,
        ) -> Result<LocalComic>,
    ) : OpdsRepository {
        override fun observeCatalogs(): Flow<List<OpdsCatalogProfile>> = MutableStateFlow(emptyList())
        override fun observeActiveCatalogId(): Flow<String?> = MutableStateFlow(null)
        override suspend fun setActiveCatalog(catalogId: String) = Unit
        override suspend fun addOrUpdateCatalog(
            name: String,
            catalogUrl: String,
            username: String?,
            password: String?,
            editingCatalogId: String?,
            serverType: OpdsServerType,
            kosyncEnabled: Boolean,
            kosyncUrlOverride: String?,
        ): Result<OpdsCatalogProfile> = Result.failure(UnsupportedOperationException())
        override suspend fun removeCatalog(catalogId: String) = Unit
        override suspend fun fetchFeed(catalogId: String, url: String): Result<OpdsFeed> =
            Result.failure(UnsupportedOperationException())
        override suspend fun searchFeed(catalogId: String, searchLink: OpdsSearchLink, query: String): Result<OpdsFeed> =
            Result.failure(UnsupportedOperationException())
        override suspend fun downloadAndImport(
            catalogId: String,
            entry: OpdsEntry,
            acquisition: OpdsAcquisition,
            onProgress: (Float?) -> Unit,
        ): Result<LocalComic> = downloadHandler(catalogId, entry, acquisition, onProgress)
    }

    private class RecordingScheduler : PinnedDownloadScheduler {
        var scheduleCalls = 0
        var lastWifiOnly: Boolean? = null
        var cancelCalls = 0

        override fun scheduleDownloads(wifiOnly: Boolean, replaceExisting: Boolean) {
            scheduleCalls++
            lastWifiOnly = wifiOnly
        }

        override fun cancelDownloads() {
            cancelCalls++
        }
    }

    private fun sampleEntry(title: String = "Dune") = OpdsEntry(
        id = "urn:book:1",
        title = title,
        acquisitions = listOf(sampleAcquisition()),
    )

    private fun sampleAcquisition(
        href: String = "https://books.example.com/dune.epub",
        format: ContentFormat? = ContentFormat.EPUB,
    ) = OpdsAcquisition(
        href = href,
        mimeType = "application/epub+zip",
        format = format,
    )

    @Test
    fun `SourceRepository observes Kavita servers, OPDS catalogs, and Local in deterministic order`() = runTest {
        val kavita = ServerProfile(
            id = "srv-1",
            name = "Home Kavita",
            serverUrl = "https://kavita.example.com",
            username = "reader",
        )
        val opds = OpdsCatalogProfile(
            id = "cat-1",
            name = "Calibre-Web",
            catalogUrl = "https://books.example.com/opds",
            username = "alice",
        )
        val preferencesManager = FakePreferencesManager(
            AppPreferences(
                serverProfiles = listOf(kavita),
                opdsCatalogs = listOf(opds),
            ),
        )
        val opdsManager = OpdsDownloadManager(
            opdsRepository = FakeOpdsRepository { _, _, _, _ -> Result.failure(IllegalStateException()) },
        )
        val repo = SourceRepositoryImpl(
            preferencesManager = preferencesManager,
            offlineRepository = FakeOfflineRepository(),
            opdsDownloadManager = opdsManager,
        )

        val sources = repo.observeSources().first()
        assertEquals(3, sources.size)
        assertEquals(ContentSource.Kavita(kavita), sources[0])
        assertEquals(ContentSource.Opds(opds), sources[1])
        assertEquals(ContentSource.Local, sources[2])

        assertEquals(ContentSource.Opds(opds), repo.observeSource(ContentSourceIds.opds("cat-1")).first())
        assertEquals(ContentSource.Local, repo.observeSource(ContentSourceIds.LOCAL).first())
    }

    @Test
    fun `OpdsDownloadManager schedules worker and processes pending downloads with progress`() = runTest {
        val scheduler = RecordingScheduler()
        val preferencesManager = FakePreferencesManager(
            AppPreferences(
                downloadsWifiOnly = true,
                opdsCatalogs = listOf(
                    OpdsCatalogProfile(
                        id = "cat-1",
                        name = "Standard Ebooks",
                        catalogUrl = "https://standardebooks.org/feeds/opds",
                    ),
                ),
            ),
        )
        val opdsRepo = FakeOpdsRepository { _, entry, _, onProgress ->
            onProgress(0.5f)
            onProgress(1.0f)
            Result.success(
                LocalComic(
                    id = 77L,
                    uri = "file:///dune.epub",
                    title = entry.title,
                    pageCount = 12,
                    lastOpenedAtEpochMs = 1L,
                    createdAtEpochMs = 1L,
                    sourceOpdsCatalogId = "cat-1",
                ),
            )
        }
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val manager = OpdsDownloadManager(
            opdsRepository = opdsRepo,
            preferencesManager = preferencesManager,
            downloadScheduler = scheduler,
            executeInlineWhenNoScheduler = false,
            dispatcher = testDispatcher,
            clock = { 1000L },
        )

        val taskId = manager.enqueue("cat-1", sampleEntry(), sampleAcquisition()).getOrThrow()
        assertEquals(1, scheduler.scheduleCalls)
        assertEquals(true, scheduler.lastWifiOnly)
        assertTrue(manager.hasPendingDownloads())

        val notifications = mutableListOf<Int>()
        val outcome = manager.processPendingDownloads { state ->
            notifications.add(state.chapterProgressPercent)
        }
        assertEquals(DownloadQueueOutcome.COMPLETED, outcome)
        assertFalse(manager.hasPendingDownloads())
        assertTrue(notifications.contains(100))

        val completed = manager.downloads.value.first { it.id == taskId }
        assertEquals(DownloadStatus.DOWNLOADED, completed.status)
        assertEquals(77L, completed.localComicId)
        assertEquals(1f, completed.progressFraction)
    }

    @Test
    fun `SourceRepository combines OPDS downloads and Kavita pinned chapters into unified stream`() = runTest {
        val kavita = ServerProfile(
            id = "srv-1",
            name = "Home Kavita",
            serverUrl = "https://kavita.example.com",
            username = "reader",
        )
        val opds = OpdsCatalogProfile(
            id = "cat-1",
            name = "Calibre-Web",
            catalogUrl = "https://books.example.com/opds",
        )
        val preferencesManager = FakePreferencesManager(
            AppPreferences(
                serverProfiles = listOf(kavita),
                opdsCatalogs = listOf(opds),
            ),
        )
        val offlineRepository = FakeOfflineRepository(
            MutableStateFlow(
                listOf(
                    PinnedChapterSummary(
                        serverId = "srv-1",
                        chapterId = 10,
                        seriesId = 5,
                        volumeId = 2,
                        seriesName = "Saga",
                        chapterTitle = "Issue 1",
                        totalPages = 20,
                        downloadedPages = 20,
                        totalBytes = 2048L,
                        status = DownloadStatus.DOWNLOADED,
                    ),
                ),
            ),
        )
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val opdsManager = OpdsDownloadManager(
            opdsRepository = FakeOpdsRepository { _, entry, _, _ ->
                Result.success(
                    LocalComic(
                        id = 55L,
                        uri = "file:///dune.epub",
                        title = entry.title,
                        pageCount = 10,
                        lastOpenedAtEpochMs = 1L,
                        createdAtEpochMs = 1L,
                        sourceOpdsCatalogId = "cat-1",
                    ),
                )
            },
            preferencesManager = preferencesManager,
            executeInlineWhenNoScheduler = true,
            dispatcher = testDispatcher,
            clock = { 500L },
        )
        val repo = SourceRepositoryImpl(
            preferencesManager = preferencesManager,
            offlineRepository = offlineRepository,
            opdsDownloadManager = opdsManager,
        )

        repo.enqueueOpdsDownload("cat-1", sampleEntry("Dune"), sampleAcquisition()).getOrThrow()
        advanceUntilIdle()

        val downloads = repo.observeDownloads().first()
        assertEquals(2, downloads.size)

        val opdsDownload = downloads.first { it.kind == SourceDownloadKind.OPDS_ACQUISITION }
        assertEquals("Calibre-Web", opdsDownload.sourceName)
        assertEquals("Dune", opdsDownload.title)
        assertEquals(DownloadStatus.DOWNLOADED, opdsDownload.status)
        assertEquals(55L, opdsDownload.localComicId)

        val kavitaDownload = downloads.first { it.kind == SourceDownloadKind.KAVITA_CHAPTER }
        assertEquals("Home Kavita", kavitaDownload.sourceName)
        assertEquals("Saga", kavitaDownload.title)
        assertEquals(DownloadStatus.DOWNLOADED, kavitaDownload.status)

        repo.dismissOpdsDownload(opdsDownload.id)
        val afterDismiss = repo.observeDownloads().first()
        assertEquals(1, afterDismiss.size)
        assertEquals(SourceDownloadKind.KAVITA_CHAPTER, afterDismiss.first().kind)
    }
}
