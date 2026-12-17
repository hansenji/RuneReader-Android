package dev.vikingsen.runereader.data

import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ForegroundInfo
import androidx.work.ForegroundUpdater
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.google.common.util.concurrent.Futures
import dev.vikingsen.runereader.core.archive.CbzArchiveExtractor
import dev.vikingsen.runereader.core.database.RuneReaderDatabase
import dev.vikingsen.runereader.core.database.entity.ChapterDownloadEntity
import dev.vikingsen.runereader.core.database.entity.OfflineChapterArchiveEntity
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.network.AuthEventBus
import dev.vikingsen.runereader.core.network.KavitaHttpException
import dev.vikingsen.runereader.core.network.KavitaRemoteDataSource
import dev.vikingsen.runereader.core.network.UnauthenticatedException
import dev.vikingsen.runereader.core.network.dto.ChapterDto
import dev.vikingsen.runereader.core.network.dto.ChapterInfoDto
import dev.vikingsen.runereader.core.network.dto.VolumeDto
import dev.vikingsen.runereader.data.offline.ChapterArchiveDownloader
import dev.vikingsen.runereader.data.offline.DownloadCancelReceiver
import dev.vikingsen.runereader.data.offline.DownloadNotificationHelper
import dev.vikingsen.runereader.data.offline.OfflineStorageHelper
import dev.vikingsen.runereader.data.offline.PinnedDownloadManager
import dev.vikingsen.runereader.data.offline.PinnedDownloadScheduler
import dev.vikingsen.runereader.data.offline.PinnedDownloadWorker
import dev.vikingsen.runereader.data.offline.WorkManagerPinnedDownloadScheduler
import dev.vikingsen.runereader.data.repository.AuthRepositoryImpl
import dev.vikingsen.runereader.data.sync.ProgressSyncEngine
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(OfflineRobolectricRunner::class)
@Config(sdk = [34])
class PinnedDownloadWorkerTest {

    private lateinit var context: Context
    private lateinit var db: RuneReaderDatabase
    private lateinit var prefs: FakePreferencesManager
    private lateinit var remoteDataSource: KavitaRemoteDataSource
    private lateinit var storageHelper: OfflineStorageHelper
    private lateinit var archiveDownloader: ChapterArchiveDownloader
    private lateinit var fakeScheduler: RecordingDownloadScheduler
    private lateinit var downloadManager: PinnedDownloadManager
    private var currentTime = 1_000L

    private class RecordingDownloadScheduler : PinnedDownloadScheduler {
        var scheduleCalls = 0
        var cancelCalls = 0
        var lastWifiOnly: Boolean? = null
        var lastReplaceExisting: Boolean? = null
        override fun scheduleDownloads(wifiOnly: Boolean, replaceExisting: Boolean) {
            scheduleCalls++
            lastWifiOnly = wifiOnly
            lastReplaceExisting = replaceExisting
        }

        override fun cancelDownloads() {
            cancelCalls++
        }
    }

    @Before
    fun setUp() {
        stopKoin()
        context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        db = Room.inMemoryDatabaseBuilder(context, RuneReaderDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = FakePreferencesManager()
        remoteDataSource = mockk(relaxed = true)
        currentTime = 1_000L
        storageHelper = OfflineStorageHelper(
            context = context,
            offlineCacheDao = db.offlineCacheDao(),
            preferencesManager = prefs,
            clock = { currentTime },
            usableSpaceProvider = { 10L * 1024L * 1024L * 1024L },
        )
        storageHelper.clearAllOfflinePages()
        archiveDownloader = ChapterArchiveDownloader(
            offlineCacheDao = db.offlineCacheDao(),
            remoteDataSource = remoteDataSource,
            archiveExtractor = CbzArchiveExtractor(context),
            storageHelper = storageHelper,
            clock = { currentTime },
        )
        fakeScheduler = RecordingDownloadScheduler()
        downloadManager = PinnedDownloadManager(
            offlineCacheDao = db.offlineCacheDao(),
            chapterDao = db.chapterDao(),
            seriesDao = db.seriesDao(),
            remoteDataSource = remoteDataSource,
            storageHelper = storageHelper,
            archiveDownloader = archiveDownloader,
            preferencesManager = prefs,
            downloadScheduler = fakeScheduler,
            clock = { currentTime },
        )
        startKoin {
            modules(module { single { downloadManager } })
        }
    }

    @After
    fun tearDown() {
        stopKoin()
        storageHelper.clearAllOfflinePages()
        db.close()
    }

    @Test
    fun `pinVolume enqueues chapters and worker drains queue with foreground updates`() = runTest {
        val cbz1 = createTestCbz(pageCount = 10)
        val cbz2 = createTestCbz(pageCount = 8)

        coEvery { remoteDataSource.getVolumes("default", 1) } returns listOf(
            VolumeDto(
                id = 10,
                number = 1,
                name = "Vol 1",
                chapters = listOf(
                    ChapterDto(id = 101, number = "1", title = "Chapter 1", pages = 10),
                    ChapterDto(id = 102, number = "2", title = "Chapter 2", pages = 8),
                ),
            ),
        )
        coEvery { remoteDataSource.getChapterInfo("default", 101, includeDimensions = false) } returns ChapterInfoDto(
            seriesId = 1,
            volumeId = 10,
            seriesName = "Vinland Saga",
            chapterTitle = "Chapter 1",
            pages = 10,
        )
        coEvery { remoteDataSource.getChapterInfo("default", 102, includeDimensions = false) } returns ChapterInfoDto(
            seriesId = 1,
            volumeId = 10,
            seriesName = "Vinland Saga",
            chapterTitle = "Chapter 2",
            pages = 8,
        )
        stubCbzDownload(101, cbz1, chunks = 2)
        stubCbzDownload(102, cbz2, chunks = 2)

        val enqueueResult = downloadManager.pinVolume(serverId = "default", volumeId = 10, seriesId = 1)
        assertTrue(enqueueResult.isSuccess)
        assertEquals(1, fakeScheduler.scheduleCalls)
        assertEquals(DownloadStatus.QUEUED.name, db.offlineCacheDao().getChapterDownload("default", 101)?.statusValue)
        assertEquals(DownloadStatus.QUEUED.name, db.offlineCacheDao().getChapterDownload("default", 102)?.statusValue)

        val foregroundUpdates = mutableListOf<ForegroundInfo>()
        val worker = buildWorker(foregroundUpdates)

        val workResult = worker.doWork()
        assertEquals(ListenableWorker.Result.success(), workResult)

        assertEquals(DownloadStatus.DOWNLOADED.name, db.offlineCacheDao().getChapterDownload("default", 101)?.statusValue)
        assertEquals(DownloadStatus.DOWNLOADED.name, db.offlineCacheDao().getChapterDownload("default", 102)?.statusValue)
        assertTrue(db.offlineCacheDao().getChapterArchive("default", 101)?.isPinned == true)
        assertTrue(db.offlineCacheDao().getChapterArchive("default", 102)?.isPinned == true)
        assertTrue("Worker should emit foreground updates", foregroundUpdates.isNotEmpty())
        assertTrue(
            foregroundUpdates.all {
                it.notificationId == DownloadNotificationHelper.NOTIFICATION_ID &&
                    it.foregroundServiceType == ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            },
        )
    }

    @Test
    fun `pinChapter promotes already-prefetched CBZ immediately without scheduling worker`() = runTest {
        val cbz = createTestCbz(pageCount = 6)
        val path = storageHelper.writeChapterArchive("default", 201) { sink -> sink.write(cbz) }
        db.offlineCacheDao().upsertChapterArchive(
            OfflineChapterArchiveEntity(
                chapterId = 201,
                seriesId = 2,
                volumeId = 20,
                filePath = path.toString(),
                sizeBytes = FileSystem.SYSTEM.metadata(path).size ?: 0L,
                pageCount = 6,
                lastAccessedAtEpochMs = 500L,
                isPinned = false,
            ),
        )

        val result = downloadManager.pinChapter(serverId = "default", chapterId = 201, seriesId = 2, volumeId = 20)
        assertTrue(result.isSuccess)
        assertEquals(0, fakeScheduler.scheduleCalls)
        assertEquals(DownloadStatus.DOWNLOADED.name, db.offlineCacheDao().getChapterDownload("default", 201)?.statusValue)
        assertTrue(db.offlineCacheDao().getChapterArchive("default", 201)?.isPinned == true)
    }

    @Test
    fun `worker exits immediately without foreground notification when queue is empty`() = runTest {
        val foregroundUpdates = mutableListOf<ForegroundInfo>()
        val worker = buildWorker(foregroundUpdates)

        assertEquals(ListenableWorker.Result.success(), worker.doWork())
        assertTrue(foregroundUpdates.isEmpty())
    }

    @Test
    fun `worker resumes leftover DOWNLOADING and QUEUED rows after process death`() = runTest {
        val cbz1 = createTestCbz(pageCount = 5)
        val cbz2 = createTestCbz(pageCount = 5)

        db.offlineCacheDao().upsertChapterDownload(
            ChapterDownloadEntity(
                chapterId = 301,
                seriesId = 3,
                volumeId = 30,
                seriesName = "Berserk",
                chapterTitle = "Ch 1",
                statusValue = DownloadStatus.DOWNLOADING.name,
                totalPages = 5,
                downloadedPages = 2,
                updatedAtEpochMs = 100L,
            ),
        )
        db.offlineCacheDao().upsertChapterDownload(
            ChapterDownloadEntity(
                chapterId = 302,
                seriesId = 3,
                volumeId = 30,
                seriesName = "Berserk",
                chapterTitle = "Ch 2",
                statusValue = DownloadStatus.QUEUED.name,
                totalPages = 5,
                downloadedPages = 0,
                updatedAtEpochMs = 200L,
            ),
        )
        coEvery { remoteDataSource.getChapterInfo("default", 301, includeDimensions = false) } returns ChapterInfoDto(
            seriesId = 3,
            volumeId = 30,
            seriesName = "Berserk",
            chapterTitle = "Ch 1",
            pages = 5,
        )
        coEvery { remoteDataSource.getChapterInfo("default", 302, includeDimensions = false) } returns ChapterInfoDto(
            seriesId = 3,
            volumeId = 30,
            seriesName = "Berserk",
            chapterTitle = "Ch 2",
            pages = 5,
        )
        stubCbzDownload(301, cbz1)
        stubCbzDownload(302, cbz2)

        downloadManager.resumePendingDownloadsIfAny()
        assertEquals(1, fakeScheduler.scheduleCalls)

        val worker = buildWorker(mutableListOf())
        assertEquals(ListenableWorker.Result.success(), worker.doWork())
        assertEquals(DownloadStatus.DOWNLOADED.name, db.offlineCacheDao().getChapterDownload("default", 301)?.statusValue)
        assertEquals(DownloadStatus.DOWNLOADED.name, db.offlineCacheDao().getChapterDownload("default", 302)?.statusValue)
    }

    @Test
    fun `cancelling one active chapter lets worker continue to remaining queued chapters`() = runTest {
        val cbz2 = createTestCbz(pageCount = 4)
        val ch1Started = CompletableDeferred<Unit>()

        coEvery { remoteDataSource.getChapterInfo("default", 401, includeDimensions = false) } returns ChapterInfoDto(
            seriesId = 4,
            volumeId = 40,
            seriesName = "Saga",
            chapterTitle = "Issue 1",
            pages = 4,
        )
        coEvery { remoteDataSource.getChapterInfo("default", 402, includeDimensions = false) } returns ChapterInfoDto(
            seriesId = 4,
            volumeId = 40,
            seriesName = "Saga",
            chapterTitle = "Issue 2",
            pages = 4,
        )
        coEvery { remoteDataSource.downloadChapterArchive("default", 401, any(), any()) } coAnswers {
            ch1Started.complete(Unit)
            delay(10_000L)
            0L
        }
        stubCbzDownload(402, cbz2)

        downloadManager.pinChapter("default", 401, 4, 40)
        currentTime += 10L
        downloadManager.pinChapter("default", 402, 4, 40)

        val workerJob = launch {
            val worker = buildWorker(mutableListOf())
            assertEquals(ListenableWorker.Result.success(), worker.doWork())
        }

        ch1Started.await()
        downloadManager.cancelDownload("default", 401)
        workerJob.join()

        assertNull("Cancelled chapter row should be deleted", db.offlineCacheDao().getChapterDownload("default", 401))
        assertEquals(
            "Subsequent queued chapter should finish",
            DownloadStatus.DOWNLOADED.name,
            db.offlineCacheDao().getChapterDownload("default", 402)?.statusValue,
        )
    }

    @Test
    fun `worker handles transient IOException with retry and UnauthenticatedException with failure`() = runTest {
        coEvery { remoteDataSource.getChapterInfo("default", 501, includeDimensions = false) } returns ChapterInfoDto(
            seriesId = 5,
            volumeId = 50,
            seriesName = "Dune",
            chapterTitle = "Ch 1",
            pages = 3,
        )
        coEvery { remoteDataSource.downloadChapterArchive("default", 501, any(), any()) } throws IOException("Network down")
        coEvery { remoteDataSource.getReaderImage("default", 501, any()) } throws IOException("Network down")

        downloadManager.pinChapter("default", 501, 5, 50)

        val retryWorker = buildWorker(mutableListOf())
        assertEquals(ListenableWorker.Result.retry(), retryWorker.doWork())
        assertEquals(
            "Transient failure should keep chapter QUEUED for retry",
            DownloadStatus.QUEUED.name,
            db.offlineCacheDao().getChapterDownload("default", 501)?.statusValue,
        )

        coEvery { remoteDataSource.downloadChapterArchive("default", 501, any(), any()) } throws UnauthenticatedException()
        coEvery { remoteDataSource.getReaderImage("default", 501, any()) } throws UnauthenticatedException()

        val authFailWorker = buildWorker(mutableListOf())
        assertEquals(ListenableWorker.Result.failure(), authFailWorker.doWork())
        assertEquals(
            DownloadStatus.FAILED.name,
            db.offlineCacheDao().getChapterDownload("default", 501)?.statusValue,
        )
    }

    @Test
    fun `worker retries PDF and EPUB chapters after transient errors but not permanent ones`() = runTest {
        val pdf = "%PDF-1.7".encodeToByteArray()
        val epub = createTestCbz(pageCount = 1) // Any zip passes: no EPUB parser is configured here.
        var error: Exception? = null
        for ((chapterId, format) in listOf(511 to ContentFormat.PDF, 512 to ContentFormat.EPUB)) {
            coEvery { remoteDataSource.getChapterInfo("default", chapterId, includeDimensions = false) } returns
                ChapterInfoDto(seriesId = 5, volumeId = 50, seriesFormat = if (format == ContentFormat.PDF) 4 else 3, pages = 3)
            coEvery { remoteDataSource.downloadChapterPdf("default", chapterId, any(), any()) } coAnswers {
                error?.let { throw it }
                arg<suspend (ByteArray, Int) -> Unit>(3)(pdf, pdf.size)
                pdf.size.toLong()
            }
            coEvery { remoteDataSource.downloadChapterArchive("default", chapterId, any(), any()) } coAnswers {
                error?.let { throw it }
                arg<suspend (ByteArray, Int) -> Unit>(3)(epub, epub.size)
                epub.size.toLong()
            }
            suspend fun status() = db.offlineCacheDao().getChapterDownload("default", chapterId)?.statusValue

            error = KavitaHttpException(404, "Not found")
            downloadManager.pinChapter("default", chapterId, 5, 50)
            assertEquals("$format", ListenableWorker.Result.success(), buildWorker(mutableListOf()).doWork())
            assertEquals("$format", DownloadStatus.FAILED.name, status())

            downloadManager.pinChapter("default", chapterId, 5, 50)
            val transientErrors = listOf(
                KavitaHttpException(503, "Unavailable"),
                KavitaHttpException(429, "Too many requests"),
                IOException("Network down"),
            )
            for (transientError in transientErrors) {
                error = transientError
                assertEquals("$format $error", ListenableWorker.Result.retry(), buildWorker(mutableListOf()).doWork())
                assertEquals("$format $error", DownloadStatus.QUEUED.name, status())
            }

            error = null
            assertEquals("$format", ListenableWorker.Result.success(), buildWorker(mutableListOf()).doWork())
            assertEquals("$format", DownloadStatus.DOWNLOADED.name, status())
        }
    }

    @Test
    fun `CBR chapter falls back to page-by-page download inside worker`() = runTest {
        val rarBytes = byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x01, 0x00)
        coEvery { remoteDataSource.getChapterInfo("default", 601, includeDimensions = false) } returns ChapterInfoDto(
            seriesId = 6,
            volumeId = 60,
            seriesName = "CBR Comic",
            chapterTitle = "Issue 1",
            pages = 3,
        )
        coEvery { remoteDataSource.downloadChapterArchive("default", 601, any(), any()) } coAnswers {
            val onChunk = arg<suspend (ByteArray, Int) -> Unit>(3)
            onChunk(rarBytes, rarBytes.size)
            rarBytes.size.toLong()
        }
        coEvery { remoteDataSource.getReaderImage("default", 601, any()) } returns ByteArray(32) { 7 }

        downloadManager.pinChapter("default", 601, 6, 60)

        val worker = buildWorker(mutableListOf())
        assertEquals(ListenableWorker.Result.success(), worker.doWork())

        assertNull(db.offlineCacheDao().getChapterArchive("default", 601))
        val pages = db.offlineCacheDao().getPagesForChapter("default", 601)
        assertEquals(3, pages.size)
        assertTrue(pages.all { it.isPinned })
        assertEquals(DownloadStatus.DOWNLOADED.name, db.offlineCacheDao().getChapterDownload("default", 601)?.statusValue)
    }

    @Test
    fun `CBZ streaming progress updates downloadedPages proportionally during download`() = runTest {
        val cbz = createTestCbz(pageCount = 10)
        val observedDownloadedPages = mutableListOf<Int>()

        coEvery { remoteDataSource.getChapterInfo("default", 701, includeDimensions = false) } returns ChapterInfoDto(
            seriesId = 7,
            volumeId = 70,
            seriesName = "Watchmen",
            chapterTitle = "Issue 1",
            pages = 10,
        )
        coEvery { remoteDataSource.downloadChapterArchive("default", 701, any(), any()) } coAnswers {
            val onContentLength = arg<(Long?) -> Unit>(2)
            val onChunk = arg<suspend (ByteArray, Int) -> Unit>(3)
            onContentLength(cbz.size.toLong())
            val mid = cbz.size / 2
            currentTime += 500L
            onChunk(cbz.copyOfRange(0, mid), mid)
            db.offlineCacheDao().getChapterDownload("default", 701)?.downloadedPages?.let { observedDownloadedPages.add(it) }
            currentTime += 500L
            onChunk(cbz.copyOfRange(mid, cbz.size), cbz.size - mid)
            cbz.size.toLong()
        }

        downloadManager.pinChapter("default", 701, 7, 70)

        val worker = buildWorker(mutableListOf())
        assertEquals(ListenableWorker.Result.success(), worker.doWork())

        assertTrue(
            "Expected intermediate proportional progress before completion, got $observedDownloadedPages",
            observedDownloadedPages.any { it in 1..9 },
        )
        val finalRow = db.offlineCacheDao().getChapterDownload("default", 701)
        assertEquals(DownloadStatus.DOWNLOADED.name, finalRow?.statusValue)
        assertEquals(10, finalRow?.downloadedPages)
    }

    @Test
    fun `cancelAllPendingDownloads and cancel receiver clear pending rows while preserving completed`() = runTest {
        db.offlineCacheDao().upsertChapterDownload(
            ChapterDownloadEntity(
                chapterId = 801,
                seriesId = 8,
                volumeId = 80,
                seriesName = "Completed",
                chapterTitle = "Ch 1",
                statusValue = DownloadStatus.DOWNLOADED.name,
                totalPages = 10,
                downloadedPages = 10,
                updatedAtEpochMs = 100L,
            ),
        )
        db.offlineCacheDao().upsertChapterDownload(
            ChapterDownloadEntity(
                chapterId = 802,
                seriesId = 8,
                volumeId = 80,
                seriesName = "Pending",
                chapterTitle = "Ch 2",
                statusValue = DownloadStatus.QUEUED.name,
                totalPages = 10,
                downloadedPages = 0,
                updatedAtEpochMs = 200L,
            ),
        )

        downloadManager.cancelAllPendingDownloads()

        assertNotNull(db.offlineCacheDao().getChapterDownload("default", 801))
        assertNull(db.offlineCacheDao().getChapterDownload("default", 802))
        assertEquals(1, fakeScheduler.cancelCalls)

        // Verify receiver ignores unrelated actions cleanly
        val receiver = DownloadCancelReceiver()
        receiver.onReceive(context, Intent("unrelated.action"))
        assertEquals(1, fakeScheduler.cancelCalls)
    }

    @Test
    fun `WorkManagerPinnedDownloadScheduler enqueues and cancels unique connected work`() {
        val scheduler = WorkManagerPinnedDownloadScheduler(context)
        scheduler.scheduleDownloads()

        val wm = WorkManager.getInstance(context)
        val enqueued = wm.getWorkInfosForUniqueWork(WorkManagerPinnedDownloadScheduler.UNIQUE_WORK_NAME).get()
        assertEquals(1, enqueued.size)
        assertEquals(WorkInfo.State.ENQUEUED, enqueued.first().state)
        assertEquals(NetworkType.CONNECTED, enqueued.first().constraints.requiredNetworkType)

        scheduler.cancelDownloads()
        val afterCancel = wm.getWorkInfosForUniqueWork(WorkManagerPinnedDownloadScheduler.UNIQUE_WORK_NAME).get()
        assertEquals(WorkInfo.State.CANCELLED, afterCancel.first().state)
    }

    @Test
    fun `WorkManagerPinnedDownloadScheduler uses UNMETERED constraint when wifiOnly is true and replaces on update`() {
        val scheduler = WorkManagerPinnedDownloadScheduler(context)
        val wm = WorkManager.getInstance(context)

        scheduler.scheduleDownloads(wifiOnly = true)
        val unmetered = wm.getWorkInfosForUniqueWork(WorkManagerPinnedDownloadScheduler.UNIQUE_WORK_NAME).get()
        assertEquals(1, unmetered.size)
        assertEquals(NetworkType.UNMETERED, unmetered.first().constraints.requiredNetworkType)

        scheduler.scheduleDownloads(wifiOnly = false, replaceExisting = true)
        val replaced = wm.getWorkInfosForUniqueWork(WorkManagerPinnedDownloadScheduler.UNIQUE_WORK_NAME).get()
        val active = replaced.filter { it.state == WorkInfo.State.ENQUEUED }
        assertEquals(1, active.size)
        assertEquals(NetworkType.CONNECTED, active.first().constraints.requiredNetworkType)
    }

    @Test
    fun `pinChapter and reschedulePendingDownloads use downloadsWifiOnly independently from prefetchWifiOnly`() = runTest {
        prefs.updatePreferences { it.copy(prefetchWifiOnly = true, downloadsWifiOnly = false) }
        downloadManager.pinChapter(serverId = "default", chapterId = 951, seriesId = 95, volumeId = 950)
        assertEquals(false, fakeScheduler.lastWifiOnly)
        assertEquals(false, fakeScheduler.lastReplaceExisting)

        prefs.updatePreferences { it.copy(prefetchWifiOnly = false, downloadsWifiOnly = true) }
        downloadManager.reschedulePendingDownloads()
        assertEquals(true, fakeScheduler.lastWifiOnly)
        assertEquals(true, fakeScheduler.lastReplaceExisting)

        downloadManager.pinChapter(serverId = "default", chapterId = 952, seriesId = 95, volumeId = 950)
        assertEquals(true, fakeScheduler.lastWifiOnly)
        assertEquals(false, fakeScheduler.lastReplaceExisting)
    }

    @Test
    fun `logout invokes download cancellation hook before clearing Kavita data`() = runTest {
        db.offlineCacheDao().upsertChapterDownload(
            ChapterDownloadEntity(
                chapterId = 901,
                seriesId = 9,
                volumeId = 90,
                seriesName = "Series",
                chapterTitle = "Ch 1",
                statusValue = DownloadStatus.QUEUED.name,
                totalPages = 5,
                downloadedPages = 0,
                updatedAtEpochMs = 100L,
            ),
        )
        val authRepo = AuthRepositoryImpl(
            context = context,
            remoteDataSource = remoteDataSource,
            preferencesManager = prefs,
            tokenStorage = FakeTokenStorage(),
            authEventBus = AuthEventBus(),
            database = db,
            progressSyncEngine = ProgressSyncEngine(
                readingProgressDao = db.readingProgressDao(),
                chapterDao = db.chapterDao(),
                remoteDataSource = remoteDataSource,
            ),
            onClearKavitaDownloads = { downloadManager.cancelAllPendingDownloads() },
        )

        authRepo.logout(clearLocalServerSessionOnly = false)

        assertEquals(1, fakeScheduler.cancelCalls)
        assertFalse(downloadManager.hasPendingDownloads())
    }

    private fun buildWorker(capturedForeground: MutableList<ForegroundInfo>): PinnedDownloadWorker {
        val updater = ForegroundUpdater { _, _, foregroundInfo ->
            capturedForeground.add(foregroundInfo)
            Futures.immediateFuture(null)
        }
        return TestListenableWorkerBuilder<PinnedDownloadWorker>(context)
            .setForegroundUpdater(updater)
            .build()
    }

    private fun stubCbzDownload(chapterId: Int, cbzBytes: ByteArray, chunks: Int = 1) {
        coEvery { remoteDataSource.downloadChapterArchive("default", chapterId, any(), any()) } coAnswers {
            val onContentLength = arg<(Long?) -> Unit>(2)
            val onChunk = arg<suspend (ByteArray, Int) -> Unit>(3)
            onContentLength(cbzBytes.size.toLong())
            val chunkSize = (cbzBytes.size / chunks).coerceAtLeast(1)
            var offset = 0
            while (offset < cbzBytes.size) {
                val end = minOf(offset + chunkSize, cbzBytes.size)
                currentTime += 300L
                onChunk(cbzBytes.copyOfRange(offset, end), end - offset)
                offset = end
            }
            cbzBytes.size.toLong()
        }
    }

    private fun createTestCbz(pageCount: Int): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for (i in 1..pageCount) {
                zip.putNextEntry(ZipEntry("page_%03d.jpg".format(i)))
                zip.write(ByteArray(32) { (i % 127).toByte() })
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
