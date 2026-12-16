package dev.vikingsen.runereader.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.vikingsen.runereader.core.archive.ArchivePageExtractor
import dev.vikingsen.runereader.core.archive.CbzArchiveExtractor
import dev.vikingsen.runereader.core.database.RuneReaderDatabase
import dev.vikingsen.runereader.core.database.entity.OfflineChapterArchiveEntity
import dev.vikingsen.runereader.core.database.entity.OfflinePageCacheEntity
import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.PageSource
import dev.vikingsen.runereader.core.model.PrefetchScope
import dev.vikingsen.runereader.core.model.ReaderChapterInfo
import dev.vikingsen.runereader.core.network.KavitaHttpException
import dev.vikingsen.runereader.core.network.KavitaRemoteDataSource
import dev.vikingsen.runereader.core.network.dto.ChapterInfoDto
import dev.vikingsen.runereader.data.offline.AppStorageProvider
import dev.vikingsen.runereader.data.offline.ChapterArchiveDownloader
import dev.vikingsen.runereader.data.offline.OfflineStorageHelper
import dev.vikingsen.runereader.data.offline.PinnedDownloadManager
import dev.vikingsen.runereader.data.offline.TwoTierPrefetchEngine
import dev.vikingsen.runereader.data.repository.OfflineRepositoryImpl
import dev.vikingsen.runereader.data.repository.ReaderRepositoryImpl
import dev.vikingsen.runereader.data.sync.ProgressSyncEngine
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(OfflineRobolectricRunner::class)
@Config(sdk = [34])
class OfflineAndPageResolverTest {

    private lateinit var context: Context
    private lateinit var db: RuneReaderDatabase
    private lateinit var remoteDataSource: KavitaRemoteDataSource
    private lateinit var prefs: FakePreferencesManager
    private lateinit var networkMonitor: FakeNetworkMonitor
    private lateinit var storageHelper: OfflineStorageHelper
    private lateinit var archiveExtractor: ArchivePageExtractor
    private lateinit var archiveDownloader: ChapterArchiveDownloader
    private lateinit var offlineRepo: OfflineRepositoryImpl
    private lateinit var readerRepo: ReaderRepositoryImpl
    private lateinit var testScope: CoroutineScope
    private var currentTime = 1_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        File(context.filesDir, "offline_pages").deleteRecursively()
        db = Room.inMemoryDatabaseBuilder(context, RuneReaderDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        remoteDataSource = mockk(relaxed = true)
        prefs = FakePreferencesManager(AppPreferences(prefetchCacheLimitMb = 1))
        networkMonitor = FakeNetworkMonitor(initialOnline = true, unmetered = true)
        testScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        storageHelper = OfflineStorageHelper(
            context = context,
            offlineCacheDao = db.offlineCacheDao(),
            preferencesManager = prefs,
            clock = { currentTime },
        )
        archiveExtractor = CbzArchiveExtractor(context)
        archiveDownloader = ChapterArchiveDownloader(
            offlineCacheDao = db.offlineCacheDao(),
            remoteDataSource = remoteDataSource,
            archiveExtractor = archiveExtractor,
            storageHelper = storageHelper,
            clock = { currentTime },
        )
        val prefetchEngine = TwoTierPrefetchEngine(
            offlineCacheDao = db.offlineCacheDao(),
            chapterDao = db.chapterDao(),
            remoteDataSource = remoteDataSource,
            preferencesManager = prefs,
            networkMonitor = networkMonitor,
            storageHelper = storageHelper,
            archiveDownloader = archiveDownloader,
            scope = testScope,
            clock = { currentTime },
        )
        val downloadManager = PinnedDownloadManager(
            offlineCacheDao = db.offlineCacheDao(),
            chapterDao = db.chapterDao(),
            seriesDao = db.seriesDao(),
            remoteDataSource = remoteDataSource,
            storageHelper = storageHelper,
            archiveDownloader = archiveDownloader,
            clock = { currentTime },
        )
        offlineRepo = OfflineRepositoryImpl(
            offlineCacheDao = db.offlineCacheDao(),
            preferencesManager = prefs,
            storageHelper = storageHelper,
            prefetchEngine = prefetchEngine,
            downloadManager = downloadManager,
        )
        val syncEngine = ProgressSyncEngine(
            readingProgressDao = db.readingProgressDao(),
            chapterDao = db.chapterDao(),
            remoteDataSource = remoteDataSource,
            scope = testScope,
            clock = { currentTime },
            localDebounceMs = 0L,
            remoteDebounceMs = 0L,
        )
        readerRepo = ReaderRepositoryImpl(
            remoteDataSource = remoteDataSource,
            chapterDao = db.chapterDao(),
            seriesDao = db.seriesDao(),
            libraryDao = db.libraryDao(),
            offlineCacheDao = db.offlineCacheDao(),
            readingProgressDao = db.readingProgressDao(),
            localComicDao = db.localComicDao(),
            seriesReaderOverrideDao = db.seriesReaderOverrideDao(),
            archiveExtractor = archiveExtractor,
            progressSyncEngine = syncEngine,
            clock = { currentTime },
        )
    }

    @After
    fun tearDown() {
        testScope.cancel()
        db.close()
        File(context.filesDir, "offline_pages").deleteRecursively()
    }

    @Test
    fun `UnifiedPageResolver resolves pinned, then unpinned prefetch with LRU touch, then KavitaStream`() = runTest {
        val chapterInfo = ReaderChapterInfo(
            chapterId = 50,
            seriesId = 5,
            volumeId = 10,
            libraryId = 1,
            seriesName = "Series",
            chapterTitle = "Ch 50",
            format = ContentFormat.ARCHIVE,
            pageCount = 5,
            pageDimensions = emptyList(),
            nextChapterId = null,
            prevChapterId = null,
        )

        val pinnedFile = storageHelper.writePageBytes("default", 50, 0, byteArrayOf(1, 2, 3))
        db.offlineCacheDao().upsertPage(
            OfflinePageCacheEntity(
                chapterId = 50,
                pageNumber = 0,
                seriesId = 5,
                volumeId = 10,
                filePath = pinnedFile.toString(),
                sizeBytes = FileSystem.SYSTEM.metadata(pinnedFile).size ?: 0L,
                lastAccessedAtEpochMs = 100L,
                isPinned = true,
            ),
        )

        val prefetchFile = storageHelper.writePageBytes("default", 50, 1, byteArrayOf(4, 5, 6))
        db.offlineCacheDao().upsertPage(
            OfflinePageCacheEntity(
                chapterId = 50,
                pageNumber = 1,
                seriesId = 5,
                volumeId = 10,
                filePath = prefetchFile.toString(),
                sizeBytes = FileSystem.SYSTEM.metadata(prefetchFile).size ?: 0L,
                lastAccessedAtEpochMs = 200L,
                isPinned = false,
            ),
        )

        currentTime = 9_999L
        val page0 = readerRepo.resolvePage(chapterInfo, 0)
        val page1 = readerRepo.resolvePage(chapterInfo, 1)
        val page2 = readerRepo.resolvePage(chapterInfo, 2)

        assertEquals(PageSource.LocalFile(0, pinnedFile.toString()), page0)
        assertEquals(PageSource.LocalFile(1, prefetchFile.toString()), page1)
        assertEquals(PageSource.KavitaStream(pageNumber = 2, chapterId = 50, serverId = "default"), page2)

        // Pinned page does not need LRU touch; unpinned prefetch page MUST be touched
        assertEquals(100L, db.offlineCacheDao().getPage("default", 50, 0)?.lastAccessedAtEpochMs)
        assertEquals(9_999L, db.offlineCacheDao().getPage("default", 50, 1)?.lastAccessedAtEpochMs)
    }

    @Test
    fun `pinChapter reuses already-prefetched pages without duplicate network fetch`() = runTest {
        // Pre-populate pages 0 and 1 as unpinned prefetch cache
        for (p in 0..1) {
            val f = storageHelper.writePageBytes("default", 77, p, byteArrayOf(p.toByte(), 9))
            db.offlineCacheDao().upsertPage(
                OfflinePageCacheEntity(
                    chapterId = 77,
                    pageNumber = p,
                    seriesId = 7,
                    volumeId = 70,
                    filePath = f.toString(),
                    sizeBytes = FileSystem.SYSTEM.metadata(f).size ?: 0L,
                    lastAccessedAtEpochMs = 500L,
                    isPinned = false,
                ),
            )
        }

        coEvery { remoteDataSource.getChapterInfo("default", 77, includeDimensions = false) } returns ChapterInfoDto(
            seriesId = 7,
            volumeId = 70,
            seriesName = "Frieren",
            chapterTitle = "Chapter 77",
            pages = 4,
        )
        coEvery { remoteDataSource.getReaderImage("default", 77, any()) } answers {
            val page = arg<Int>(2)
            byteArrayOf(page.toByte(), 42)
        }

        val result = offlineRepo.pinChapter(serverId = "default", chapterId = 77, seriesId = 7, volumeId = 70)
        assertTrue(result.isSuccess)

        // Pages 0 and 1 MUST NOT be re-fetched
        coVerify(exactly = 0) { remoteDataSource.getReaderImage("default", 77, 0) }
        coVerify(exactly = 0) { remoteDataSource.getReaderImage("default", 77, 1) }
        // Pages 2 and 3 MUST be fetched
        coVerify(exactly = 1) { remoteDataSource.getReaderImage("default", 77, 2) }
        coVerify(exactly = 1) { remoteDataSource.getReaderImage("default", 77, 3) }

        val pages = db.offlineCacheDao().getPagesForChapter("default", 77)
        assertEquals(4, pages.size)
        assertTrue(pages.all { it.isPinned && File(it.filePath).exists() })

        val downloadState = offlineRepo.observeDownloadStates("default").first()
        assertEquals(DownloadStatus.DOWNLOADED, downloadState[77])
    }

    @Test
    fun `LRU eviction removes oldest unpinned files to limit while strictly preserving pinned pages`() = runTest {
        // Set limit to 1 MB = 1_048_576 bytes
        prefs.updatePreferences { it.copy(prefetchCacheLimitMb = 1) }

        // Pinned file = 900 KB with oldest timestamp
        val pinnedBytes = ByteArray(900 * 1024) { 1 }
        val pinnedFile = storageHelper.writePageBytes("default", 1, 0, pinnedBytes)
        db.offlineCacheDao().upsertPage(
            OfflinePageCacheEntity(
                chapterId = 1,
                pageNumber = 0,
                seriesId = 1,
                volumeId = 1,
                filePath = pinnedFile.toString(),
                sizeBytes = FileSystem.SYSTEM.metadata(pinnedFile).size ?: 0L,
                lastAccessedAtEpochMs = 10L,
                isPinned = true,
            ),
        )

        // Two unpinned files of 600 KB each -> total unpinned 1.2 MB > 1 MB limit
        val oldUnpinnedBytes = ByteArray(600 * 1024) { 2 }
        val oldUnpinnedFile = storageHelper.writePageBytes("default", 2, 0, oldUnpinnedBytes)
        db.offlineCacheDao().upsertPage(
            OfflinePageCacheEntity(
                chapterId = 2,
                pageNumber = 0,
                seriesId = 1,
                volumeId = 1,
                filePath = oldUnpinnedFile.toString(),
                sizeBytes = FileSystem.SYSTEM.metadata(oldUnpinnedFile).size ?: 0L,
                lastAccessedAtEpochMs = 100L,
                isPinned = false,
            ),
        )

        val newUnpinnedFile = storageHelper.writePageBytes("default", 2, 1, oldUnpinnedBytes)
        db.offlineCacheDao().upsertPage(
            OfflinePageCacheEntity(
                chapterId = 2,
                pageNumber = 1,
                seriesId = 1,
                volumeId = 1,
                filePath = newUnpinnedFile.toString(),
                sizeBytes = FileSystem.SYSTEM.metadata(newUnpinnedFile).size ?: 0L,
                lastAccessedAtEpochMs = 200L,
                isPinned = false,
            ),
        )

        offlineRepo.evictUnpinnedToLimit()

        // Oldest unpinned evicted from DB and disk
        assertNull(db.offlineCacheDao().getPage("default", 2, 0))
        assertFalse(FileSystem.SYSTEM.exists(oldUnpinnedFile))
        // Newer unpinned fits within 1 MB limit so it survives
        assertNotNull(db.offlineCacheDao().getPage("default", 2, 1))
        assertTrue(FileSystem.SYSTEM.exists(newUnpinnedFile))
        // Pinned page MUST survive untouched
        assertNotNull(db.offlineCacheDao().getPage("default", 1, 0))
        assertTrue(FileSystem.SYSTEM.exists(pinnedFile))

        // Clearing prefetch cache deletes remaining unpinned while leaving pinned intact
        offlineRepo.clearUnpinnedPrefetchCache()
        assertNull(db.offlineCacheDao().getPage("default", 2, 1))
        assertFalse(FileSystem.SYSTEM.exists(newUnpinnedFile))
        assertNotNull(db.offlineCacheDao().getPage("default", 1, 0))
        assertTrue(FileSystem.SYSTEM.exists(pinnedFile))
    }

    @Test
    fun `cancelDownload cancels active download job and clears chapter_downloads row`() = runTest {
        coEvery { remoteDataSource.getChapterInfo("default", 88, includeDimensions = false) } returns ChapterInfoDto(
            seriesId = 8,
            volumeId = 80,
            seriesName = "Dune",
            chapterTitle = "Ch 88",
            pages = 10,
        )
        coEvery { remoteDataSource.getReaderImage("default", 88, any()) } coAnswers {
            delay(500)
            byteArrayOf(1, 2, 3)
        }

        val job = launch {
            offlineRepo.pinChapter("default", 88, 8, 80)
        }
        offlineRepo.observeDownloadStates("default").first { it[88] == DownloadStatus.DOWNLOADING }
        offlineRepo.cancelDownload("default", 88)
        job.join()

        assertTrue(job.isCancelled)
        assertNull(db.offlineCacheDao().getChapterDownload("default", 88))
    }

    @Test
    fun `page promoted to pinned under withPageLock is never deleted by clearUnpinnedPrefetchCache or evictUnpinnedToLimit`() = runBlocking {
        prefs.updatePreferences { it.copy(prefetchCacheLimitMb = 0) }

        val promotedForClearFile = storageHelper.writePageBytes("default", 99, 0, ByteArray(1024) { 1 })
        db.offlineCacheDao().upsertPage(
            OfflinePageCacheEntity(
                chapterId = 99,
                pageNumber = 0,
                seriesId = 9,
                volumeId = 90,
                filePath = promotedForClearFile.toString(),
                sizeBytes = FileSystem.SYSTEM.metadata(promotedForClearFile).size ?: 0L,
                lastAccessedAtEpochMs = 10L,
                isPinned = false,
            ),
        )

        // Hold pageLock("default", 99, 0) while clearUnpinnedPrefetchCache() runs, promote to pinned before releasing lock
        val lockAcquired = CompletableDeferred<Unit>()
        val allowPromoteAndRelease = CompletableDeferred<Unit>()
        val pinJob = launch(Dispatchers.IO) {
            storageHelper.withPageLock("default", 99, 0) {
                lockAcquired.complete(Unit)
                allowPromoteAndRelease.await()
                db.offlineCacheDao().promotePageToPinned("default", 99, 0)
            }
        }
        lockAcquired.await()
        val clearJob = launch(Dispatchers.IO) {
            offlineRepo.clearUnpinnedPrefetchCache()
        }
        delay(50)
        allowPromoteAndRelease.complete(Unit)
        pinJob.join()
        clearJob.join()

        val afterClear = db.offlineCacheDao().getPage("default", 99, 0)
        assertNotNull("Promoted page must remain in DB after clearUnpinnedPrefetchCache", afterClear)
        assertTrue(afterClear!!.isPinned)
        assertTrue("Promoted page file must remain on disk after clearUnpinnedPrefetchCache", FileSystem.SYSTEM.exists(promotedForClearFile))

        // Now test evictUnpinnedToLimit() with one promoted page and one unpinned page
        val promotedForEvictFile = storageHelper.writePageBytes("default", 99, 1, ByteArray(1024) { 2 })
        db.offlineCacheDao().upsertPage(
            OfflinePageCacheEntity(
                chapterId = 99,
                pageNumber = 1,
                seriesId = 9,
                volumeId = 90,
                filePath = promotedForEvictFile.toString(),
                sizeBytes = FileSystem.SYSTEM.metadata(promotedForEvictFile).size ?: 0L,
                lastAccessedAtEpochMs = 20L,
                isPinned = false,
            ),
        )
        val unpinnedFile = storageHelper.writePageBytes("default", 99, 2, ByteArray(1024) { 3 })
        db.offlineCacheDao().upsertPage(
            OfflinePageCacheEntity(
                chapterId = 99,
                pageNumber = 2,
                seriesId = 9,
                volumeId = 90,
                filePath = unpinnedFile.toString(),
                sizeBytes = FileSystem.SYSTEM.metadata(unpinnedFile).size ?: 0L,
                lastAccessedAtEpochMs = 30L,
                isPinned = false,
            ),
        )

        val lockAcquiredEvict = CompletableDeferred<Unit>()
        val allowPromoteEvict = CompletableDeferred<Unit>()
        val pinEvictJob = launch(Dispatchers.IO) {
            storageHelper.withPageLock("default", 99, 1) {
                lockAcquiredEvict.complete(Unit)
                allowPromoteEvict.await()
                db.offlineCacheDao().promotePageToPinned("default", 99, 1)
            }
        }
        lockAcquiredEvict.await()
        val evictJob = launch(Dispatchers.IO) {
            offlineRepo.evictUnpinnedToLimit()
        }
        delay(50)
        allowPromoteEvict.complete(Unit)
        pinEvictJob.join()
        evictJob.join()

        val afterEvict = db.offlineCacheDao().getPage("default", 99, 1)
        assertNotNull("Promoted page must remain in DB after evictUnpinnedToLimit", afterEvict)
        assertTrue(afterEvict!!.isPinned)
        assertTrue("Promoted page file must remain on disk after evictUnpinnedToLimit", FileSystem.SYSTEM.exists(promotedForEvictFile))

        assertNull("Unpinned page should still be evicted", db.offlineCacheDao().getPage("default", 99, 2))
        assertFalse(FileSystem.SYSTEM.exists(unpinnedFile))
    }

    @Test
    fun prefetchHaltsWhenDiskSpaceBelowHeadroom() = runTest {
        val lowSpaceHelper = OfflineStorageHelper(
            context = context,
            offlineCacheDao = db.offlineCacheDao(),
            preferencesManager = prefs,
            clock = { currentTime },
            usableSpaceProvider = { 10L * 1024L * 1024L }, // 10 MB < 64 MB headroom
        )
        val lowSpaceArchiveDownloader = ChapterArchiveDownloader(
            offlineCacheDao = db.offlineCacheDao(),
            remoteDataSource = remoteDataSource,
            archiveExtractor = archiveExtractor,
            storageHelper = lowSpaceHelper,
            clock = { currentTime },
        )
        val lowSpacePrefetch = TwoTierPrefetchEngine(
            offlineCacheDao = db.offlineCacheDao(),
            chapterDao = db.chapterDao(),
            remoteDataSource = remoteDataSource,
            preferencesManager = prefs,
            networkMonitor = networkMonitor,
            storageHelper = lowSpaceHelper,
            archiveDownloader = lowSpaceArchiveDownloader,
            scope = testScope,
            clock = { currentTime },
        )

        val chapter = ReaderChapterInfo(
            chapterId = 777,
            seriesId = 77,
            volumeId = 770,
            libraryId = 1,
            seriesName = "Low Disk Series",
            chapterTitle = "Ch 1",
            pageCount = 5,
            pageDimensions = emptyList(),
            nextChapterId = null,
            prevChapterId = null,
            isLocal = false,
            format = ContentFormat.ARCHIVE,
        )
        lowSpacePrefetch.startPrefetch(chapter, currentPage = 0)

        coVerify(exactly = 0) { remoteDataSource.getReaderImage("default", 777, any()) }
        assertNull(db.offlineCacheDao().getPage("default", 777, 0))
    }

    @Test
    fun evictUnpinnedToLimitEvictsWhenDiskSpaceLowEvenBelowCacheLimit() = runTest {
        prefs.updatePreferences { it.copy(prefetchCacheLimitMb = 512) }
        var simulatedFreeBytes = 10L * 1024L * 1024L // 10 MB < 64 MB headroom
        val lowSpaceHelper = OfflineStorageHelper(
            context = context,
            offlineCacheDao = db.offlineCacheDao(),
            preferencesManager = prefs,
            clock = { currentTime },
            usableSpaceProvider = { simulatedFreeBytes },
        )

        val unpinnedFile = lowSpaceHelper.writePageBytes("default", 88, 0, ByteArray(1024) { 1 })
        lowSpaceHelper.upsertPageRecord("default", 88, 0, seriesId = 8, volumeId = 80, path = unpinnedFile, isPinned = false)
        val pinnedFile = lowSpaceHelper.writePageBytes("default", 88, 1, ByteArray(1024) { 2 })
        lowSpaceHelper.upsertPageRecord("default", 88, 1, seriesId = 8, volumeId = 80, path = pinnedFile, isPinned = true)

        lowSpaceHelper.evictUnpinnedToLimit()

        assertNull("Unpinned page should be evicted under low disk space", db.offlineCacheDao().getPage("default", 88, 0))
        assertFalse(FileSystem.SYSTEM.exists(unpinnedFile))
        assertNotNull("Pinned page must be preserved under low disk space", db.offlineCacheDao().getPage("default", 88, 1))
        assertTrue(FileSystem.SYSTEM.exists(pinnedFile))
    }

    @Test
    fun nextChapterPrefetchWaitsUntilNearEndOfCurrentChapter() = runTest {
        prefs.updatePreferences {
            it.copy(
                prefetchScope = PrefetchScope.NEXT_CHAPTER,
                prefetchCacheLimitMb = 10,
            )
        }
        coEvery { remoteDataSource.getReaderImage("default", any(), any()) } returns ByteArray(128) { 7 }
        coEvery { remoteDataSource.getChapterInfo("default", 502, includeDimensions = false) } returns ChapterInfoDto(
            seriesId = 50,
            volumeId = 501,
            seriesName = "Volume Series",
            chapterTitle = "Vol 2",
            pages = 3,
        )

        val chapter = ReaderChapterInfo(
            chapterId = 501,
            seriesId = 50,
            volumeId = 500,
            libraryId = 1,
            seriesName = "Volume Series",
            chapterTitle = "Vol 1",
            pageCount = 20,
            pageDimensions = emptyList(),
            nextChapterId = 502,
            prevChapterId = null,
            isLocal = false,
            format = ContentFormat.ARCHIVE,
        )

        // At page 0 of 20: active chapter prefetches, next chapter/volume must NOT start yet
        offlineRepo.startPrefetch(chapter, currentPage = 0)
        coVerify(exactly = 0) { remoteDataSource.getReaderImage("default", 502, any()) }
        assertNull(db.offlineCacheDao().getPage("default", 502, 0))

        // At page 16 of 20 (3 pages left <= 4): next chapter/volume prefetch triggers
        offlineRepo.startPrefetch(chapter, currentPage = 16)
        coVerify(timeout = 3_000, atLeast = 1) { remoteDataSource.getReaderImage("default", 502, 0) }
        var cachedNextPage = db.offlineCacheDao().getPage("default", 502, 0)
        repeat(50) {
            if (cachedNextPage != null) return@repeat
            Thread.sleep(20)
            cachedNextPage = db.offlineCacheDao().getPage("default", 502, 0)
        }
        assertNotNull(cachedNextPage)

        // Verify 200-page volume threshold caps at 10 remaining pages
        assertFalse(TwoTierPrefetchEngine.isNearEnd(currentPage = 188, pageCount = 200))
        assertTrue(TwoTierPrefetchEngine.isNearEnd(currentPage = 189, pageCount = 200))
    }

    @Test
    fun offlineStorageHelperWorksWithOkioFakeFileSystem() = runTest {
        val fakeFs = FakeFileSystem()
        val provider = object : AppStorageProvider {
            override val fileSystem: FileSystem = fakeFs
            override val filesDir: Path = "/app/files".toPath()
            override val cacheDir: Path = "/app/cache".toPath()
            override fun usableSpaceBytes(path: Path): Long = 512L * 1024L * 1024L
        }
        val helper = OfflineStorageHelper(
            storageProvider = provider,
            offlineCacheDao = db.offlineCacheDao(),
            preferencesManager = prefs,
            clock = { currentTime },
        )

        val written = helper.writePageBytes("default", 300, 0, byteArrayOf(10, 20, 30, 40))
        assertTrue(fakeFs.exists(written))
        assertTrue(helper.exists(written.toString()))
        helper.upsertPageRecord("default", 300, 0, seriesId = 3, volumeId = 30, path = written, isPinned = false)
        assertEquals(4L, db.offlineCacheDao().getPage("default", 300, 0)?.sizeBytes)

        helper.clearUnpinnedPrefetchCache()
        assertFalse(fakeFs.exists(written))
        assertNull(db.offlineCacheDao().getPage("default", 300, 0))
    }

    @Test
    fun `cbz prefetcher fetches startup pages then active chapter CBZ then next chapter CBZ near end`() = runTest {
        prefs.updatePreferences {
            it.copy(
                prefetchScope = PrefetchScope.NEXT_CHAPTER,
                prefetchCacheLimitMb = 50,
            )
        }
        val ch1Cbz = createTestCbz(pageCount = 20)
        val ch2Cbz = createTestCbz(pageCount = 12)
        coEvery { remoteDataSource.getReaderImage("default", any(), any()) } returns ByteArray(64) { 3 }
        coEvery { remoteDataSource.downloadChapterArchive("default", 601, any()) } coAnswers {
            val onChunk = arg<suspend (ByteArray, Int) -> Unit>(2)
            onChunk(ch1Cbz, ch1Cbz.size)
            ch1Cbz.size.toLong()
        }
        coEvery { remoteDataSource.downloadChapterArchive("default", 602, any()) } coAnswers {
            val onChunk = arg<suspend (ByteArray, Int) -> Unit>(2)
            onChunk(ch2Cbz, ch2Cbz.size)
            ch2Cbz.size.toLong()
        }
        coEvery { remoteDataSource.getChapterInfo("default", 602, includeDimensions = false) } returns ChapterInfoDto(
            seriesId = 60,
            volumeId = 600,
            seriesName = "Chapter Series",
            chapterTitle = "Ch 2",
            pages = 12,
        )

        val chapter = ReaderChapterInfo(
            chapterId = 601,
            seriesId = 60,
            volumeId = 600,
            libraryId = 1,
            seriesName = "Chapter Series",
            chapterTitle = "Ch 1",
            pageCount = 20,
            pageDimensions = emptyList(),
            nextChapterId = 602,
            prevChapterId = null,
            isLocal = false,
            format = ContentFormat.ARCHIVE,
        )

        // Page 0: downloads startup window + active chapter CBZ, does NOT download next chapter yet
        offlineRepo.startPrefetch(chapter, currentPage = 0)
        val ch1Archive = awaitNotNull { db.offlineCacheDao().getChapterArchive("default", 601) }
        assertNotNull("Active chapter CBZ should be cached", ch1Archive)
        assertEquals(20, ch1Archive!!.pageCount)
        assertTrue(File(ch1Archive.filePath).exists())
        assertNull("Next chapter CBZ should not download at page 0", db.offlineCacheDao().getChapterArchive("default", 602))
        coVerify(exactly = 0) { remoteDataSource.downloadChapterArchive("default", 602, any()) }

        // Resolve page 10 from the cached CBZ archive
        currentTime = 5_000L
        val resolvedPage10 = readerRepo.resolvePage(chapter, 10)
        assertTrue("Expected LocalCbzArchive, got $resolvedPage10", resolvedPage10 is PageSource.LocalCbzArchive)
        val cbzSource = resolvedPage10 as PageSource.LocalCbzArchive
        assertEquals(ch1Archive.filePath, cbzSource.uri)
        assertEquals("page_011.jpg", cbzSource.entryName)
        assertEquals(5_000L, db.offlineCacheDao().getChapterArchive("default", 601)?.lastAccessedAtEpochMs)

        // Near end (page 16 of 20): skips individual pages for 601 (CBZ cached) and downloads next chapter 602 CBZ
        offlineRepo.startPrefetch(chapter, currentPage = 16)
        val ch2Archive = awaitNotNull { db.offlineCacheDao().getChapterArchive("default", 602) }
        assertNotNull("Next chapter CBZ should be cached near end", ch2Archive)
        assertEquals(12, ch2Archive!!.pageCount)
        assertTrue(File(ch2Archive.filePath).exists())
        coVerify(exactly = 0) { remoteDataSource.getReaderImage("default", 601, 16) }
        coVerify(exactly = 0) { remoteDataSource.getReaderImage("default", 602, any()) }
    }

    @Test
    fun `cbz prefetcher falls back to page-by-page when server returns CBR or HTTP 403`() = runTest {
        prefs.updatePreferences {
            it.copy(
                prefetchScope = PrefetchScope.ACTIVE_CHAPTER,
                prefetchCacheLimitMb = 50,
            )
        }
        val rarBytes = byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x01, 0x00) // Rar! header
        coEvery { remoteDataSource.downloadChapterArchive("default", 611, any()) } coAnswers {
            val onChunk = arg<suspend (ByteArray, Int) -> Unit>(2)
            onChunk(rarBytes, rarBytes.size)
            rarBytes.size.toLong()
        }
        coEvery { remoteDataSource.downloadChapterArchive("default", 612, any()) } throws
            KavitaHttpException(statusCode = 403, message = "Forbidden")
        coEvery { remoteDataSource.getReaderImage("default", any(), any()) } returns ByteArray(32) { 9 }

        val cbrChapter = ReaderChapterInfo(
            chapterId = 611,
            seriesId = 61,
            volumeId = 610,
            libraryId = 1,
            seriesName = "CBR Series",
            chapterTitle = "Ch 1",
            pageCount = 5,
            pageDimensions = emptyList(),
            nextChapterId = null,
            prevChapterId = null,
            isLocal = false,
            format = ContentFormat.ARCHIVE,
        )
        offlineRepo.startPrefetch(cbrChapter, currentPage = 0)
        awaitCondition { db.offlineCacheDao().getPagesForChapter("default", 611).size == 5 }
        assertNull("Non-CBZ archive must not be stored", db.offlineCacheDao().getChapterArchive("default", 611))
        assertEquals(5, db.offlineCacheDao().getPagesForChapter("default", 611).size)

        val forbiddenChapter = cbrChapter.copy(chapterId = 612, pageCount = 4)
        offlineRepo.startPrefetch(forbiddenChapter, currentPage = 0)
        awaitCondition { db.offlineCacheDao().getPagesForChapter("default", 612).size == 4 }
        assertNull(db.offlineCacheDao().getChapterArchive("default", 612))
        assertEquals(4, db.offlineCacheDao().getPagesForChapter("default", 612).size)
    }

    @Test
    fun `pinChapter promotes already-prefetched CBZ without re-downloading and tracks storage stats`() = runTest {
        prefs.updatePreferences { it.copy(prefetchCacheLimitMb = 50) }
        val cbzBytes = createTestCbz(pageCount = 6)
        coEvery { remoteDataSource.getReaderImage("default", any(), any()) } returns ByteArray(32) { 1 }
        coEvery { remoteDataSource.downloadChapterArchive("default", 620, any()) } coAnswers {
            val onChunk = arg<suspend (ByteArray, Int) -> Unit>(2)
            onChunk(cbzBytes, cbzBytes.size)
            cbzBytes.size.toLong()
        }
        coEvery { remoteDataSource.getChapterInfo("default", 620, includeDimensions = false) } returns ChapterInfoDto(
            seriesId = 62,
            volumeId = 620,
            seriesName = "Pin Series",
            chapterTitle = "Ch 1",
            pages = 6,
        )

        val chapter = ReaderChapterInfo(
            chapterId = 620,
            seriesId = 62,
            volumeId = 620,
            libraryId = 1,
            seriesName = "Pin Series",
            chapterTitle = "Ch 1",
            pageCount = 6,
            pageDimensions = emptyList(),
            nextChapterId = null,
            prevChapterId = null,
            isLocal = false,
            format = ContentFormat.ARCHIVE,
        )

        // Prefetch caches CBZ as unpinned
        offlineRepo.startPrefetch(chapter, currentPage = 0)
        val prefetchedArchive = awaitNotNull { db.offlineCacheDao().getChapterArchive("default", 620) }
        assertNotNull(prefetchedArchive)
        assertFalse(prefetchedArchive!!.isPinned)
        coVerify(exactly = 1) { remoteDataSource.downloadChapterArchive("default", 620, any()) }

        // Pin promotes existing CBZ without a second archive download
        val pinResult = offlineRepo.pinChapter(serverId = "default", chapterId = 620, seriesId = 62, volumeId = 620)
        assertTrue(pinResult.isSuccess)
        coVerify(exactly = 1) { remoteDataSource.downloadChapterArchive("default", 620, any()) }
        assertTrue(db.offlineCacheDao().getChapterArchive("default", 620)!!.isPinned)

        val stats = offlineRepo.observeStorageStats().first()
        assertTrue("Pinned bytes should include CBZ archive size", stats.pinnedBytes >= cbzBytes.size.toLong())
        assertEquals(1, stats.pinnedChapterCount)

        val pinnedList = offlineRepo.observePinnedChapters().first()
        assertEquals(1, pinnedList.size)
        assertEquals(DownloadStatus.DOWNLOADED, pinnedList.first().status)
        assertTrue(pinnedList.first().totalBytes >= cbzBytes.size.toLong())
    }

    @Test
    fun `offline chapter open works from cached CBZ and LRU eviction removes oldest unpinned CBZ`() = runTest {
        prefs.updatePreferences { it.copy(prefetchCacheLimitMb = 1) }

        val pinnedCbz = createTestCbz(pageCount = 3, payloadSizePerPage = 300 * 1024)
        val pinnedPath = storageHelper.writeChapterArchive("default", 701) { it.write(pinnedCbz) }
        db.offlineCacheDao().upsertChapterArchive(
            OfflineChapterArchiveEntity(
                chapterId = 701,
                seriesId = 70,
                volumeId = 700,
                filePath = pinnedPath.toString(),
                sizeBytes = pinnedCbz.size.toLong(),
                pageCount = 3,
                lastAccessedAtEpochMs = 10L,
                isPinned = true,
            ),
        )

        val oldUnpinnedCbz = createTestCbz(pageCount = 3, payloadSizePerPage = 250 * 1024)
        val oldPath = storageHelper.writeChapterArchive("default", 702) { it.write(oldUnpinnedCbz) }
        db.offlineCacheDao().upsertChapterArchive(
            OfflineChapterArchiveEntity(
                chapterId = 702,
                seriesId = 70,
                volumeId = 700,
                filePath = oldPath.toString(),
                sizeBytes = oldUnpinnedCbz.size.toLong(),
                pageCount = 3,
                lastAccessedAtEpochMs = 100L,
                isPinned = false,
            ),
        )

        val newUnpinnedCbz = createTestCbz(pageCount = 3, payloadSizePerPage = 250 * 1024)
        val newPath = storageHelper.writeChapterArchive("default", 703) { it.write(newUnpinnedCbz) }
        db.offlineCacheDao().upsertChapterArchive(
            OfflineChapterArchiveEntity(
                chapterId = 703,
                seriesId = 70,
                volumeId = 700,
                filePath = newPath.toString(),
                sizeBytes = newUnpinnedCbz.size.toLong(),
                pageCount = 3,
                lastAccessedAtEpochMs = 200L,
                isPinned = false,
            ),
        )

        // Evict unpinned CBZ over 1 MB limit: 702 (oldest) evicted, 703 (newer) and 701 (pinned) survive
        offlineRepo.evictUnpinnedToLimit()
        assertNull(db.offlineCacheDao().getChapterArchive("default", 702))
        assertFalse(FileSystem.SYSTEM.exists(oldPath))
        assertNotNull(db.offlineCacheDao().getChapterArchive("default", 703))
        assertTrue(FileSystem.SYSTEM.exists(newPath))
        assertNotNull(db.offlineCacheDao().getChapterArchive("default", 701))
        assertTrue(FileSystem.SYSTEM.exists(pinnedPath))

        // Offline chapter load succeeds from cached CBZ when network fails
        coEvery { remoteDataSource.getChapterInfo("default", 703, includeDimensions = true) } throws RuntimeException("Offline")
        val loaded = readerRepo.loadKavitaChapter(serverId = "default", chapterId = 703, seriesId = 70, volumeId = 700, libraryId = 1)
        assertTrue(loaded.isSuccess)
        assertEquals(3, loaded.getOrThrow().pageCount)
    }

    private fun createTestCbz(pageCount: Int, payloadSizePerPage: Int = 64): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            zos.setLevel(java.util.zip.Deflater.NO_COMPRESSION)
            for (i in 1..pageCount) {
                val entryName = "page_%03d.jpg".format(i)
                zos.putNextEntry(ZipEntry(entryName))
                zos.write(ByteArray(payloadSizePerPage) { (i % 127).toByte() })
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private suspend fun <T> awaitNotNull(block: suspend () -> T?): T? {
        repeat(100) {
            val value = block()
            if (value != null) return value
            Thread.sleep(20)
        }
        return block()
    }

    private suspend fun awaitCondition(predicate: suspend () -> Boolean) {
        repeat(100) {
            if (predicate()) return
            Thread.sleep(20)
        }
    }
}
