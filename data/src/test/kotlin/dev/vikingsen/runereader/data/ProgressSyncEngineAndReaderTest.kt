package dev.vikingsen.runereader.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.vikingsen.runereader.core.archive.CbzArchiveExtractor
import dev.vikingsen.runereader.core.database.RuneReaderDatabase
import dev.vikingsen.runereader.core.database.entity.ChapterEntity
import dev.vikingsen.runereader.core.database.entity.LocalComicEntity
import dev.vikingsen.runereader.core.database.entity.OfflinePageCacheEntity
import dev.vikingsen.runereader.core.database.entity.ReadingProgressEntity
import dev.vikingsen.runereader.core.database.entity.SeriesEntity
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.ReadingProgress
import dev.vikingsen.runereader.core.network.KavitaRemoteDataSource
import dev.vikingsen.runereader.core.network.dto.ChapterInfoDto
import dev.vikingsen.runereader.core.network.dto.ProgressDto
import dev.vikingsen.runereader.data.repository.ReaderRepositoryImpl
import dev.vikingsen.runereader.data.sync.ProgressSyncEngine
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@RunWith(OfflineRobolectricRunner::class)
@Config(sdk = [34])
class ProgressSyncEngineAndReaderTest {

    private lateinit var context: Context
    private lateinit var db: RuneReaderDatabase
    private lateinit var remoteDataSource: KavitaRemoteDataSource
    private lateinit var syncEngine: ProgressSyncEngine
    private lateinit var readerRepo: ReaderRepositoryImpl
    private lateinit var testScope: CoroutineScope
    private var nowMs = 1_700_000_000_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, RuneReaderDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        remoteDataSource = mockk(relaxed = true)
        testScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        syncEngine = ProgressSyncEngine(
            readingProgressDao = db.readingProgressDao(),
            chapterDao = db.chapterDao(),
            remoteDataSource = remoteDataSource,
            scope = testScope,
            clock = { nowMs },
            localDebounceMs = 0L,
            remoteDebounceMs = 0L,
        )
        readerRepo = ReaderRepositoryImpl(
            remoteDataSource = remoteDataSource,
            chapterDao = db.chapterDao(),
            seriesDao = db.seriesDao(),
            offlineCacheDao = db.offlineCacheDao(),
            readingProgressDao = db.readingProgressDao(),
            localComicDao = db.localComicDao(),
            archiveExtractor = CbzArchiveExtractor(context),
            progressSyncEngine = syncEngine,
            clock = { nowMs },
        )
    }

    @After
    fun tearDown() {
        testScope.cancel()
        db.close()
    }

    @Test
    fun `offline saveProgress keeps isDirty true and flushDirtyProgress clears it on reconnect`() = runTest {
        coEvery { remoteDataSource.saveProgress(any()) } throws IOException("Offline")

        readerRepo.saveProgress(
            ReadingProgress(
                id = ReadingProgressEntity.kavitaKey(201),
                chapterId = 201,
                seriesId = 20,
                volumeId = 2,
                libraryId = 1,
                pageNum = 9,
                totalPages = 30,
                updatedAtEpochMs = nowMs,
            ),
            immediate = true,
        )

        val dirtyRow = db.readingProgressDao().getByChapterId(201)!!
        assertTrue(dirtyRow.isDirty)
        assertEquals(9, dirtyRow.pageNum)

        // Come back online
        coEvery { remoteDataSource.saveProgress(any()) } returns Unit
        val flushResult = readerRepo.flushDirtyProgress()
        assertEquals(Result.success(1), flushResult)

        val cleaned = db.readingProgressDao().getByChapterId(201)!!
        assertFalse(cleaned.isDirty)
        assertEquals(9, cleaned.pageNum)
    }

    @Test
    fun `conflict resolution prefers dirty local progress when flush fails or server is older`() = runTest {
        // Local dirty progress at page 14, timestamp 2024-01-02T00:00:00Z
        val localTs = 1_704_153_600_000L
        db.readingProgressDao().upsert(
            ReadingProgressEntity(
                id = ReadingProgressEntity.kavitaKey(301),
                chapterId = 301,
                seriesId = 30,
                volumeId = 3,
                libraryId = 1,
                pageNum = 14,
                totalPages = 25,
                updatedAtEpochMs = localTs,
                isDirty = true,
            ),
        )

        coEvery { remoteDataSource.getChapterInfo(301, includeDimensions = true) } returns ChapterInfoDto(
            seriesId = 30,
            volumeId = 3,
            libraryId = 1,
            seriesName = "Monster",
            chapterTitle = "Ch 1",
            seriesFormat = ContentFormat.ARCHIVE.kavitaValue,
            pages = 25,
        )
        coEvery { remoteDataSource.getNextChapter(any(), any(), any()) } returns -1
        coEvery { remoteDataSource.getPrevChapter(any(), any(), any()) } returns -1
        // Flush fails offline, or server returns older timestamp (2024-01-01)
        coEvery { remoteDataSource.saveProgress(any()) } throws IOException("Timeout")
        coEvery { remoteDataSource.getProgress(301) } returns ProgressDto(
            chapterId = 301,
            pageNum = 5,
            lastModifiedUtc = "2024-01-01T00:00:00Z",
        )

        val loaded = readerRepo.loadKavitaChapter(301, 30, 3, 1)
        assertTrue(loaded.isSuccess)
        // Local dirty page 14 MUST win over older server page 5
        assertEquals(14, db.readingProgressDao().getByChapterId(301)?.pageNum)
    }

    @Test
    fun `conflict resolution prefers server progress when local is clean`() = runTest {
        db.readingProgressDao().upsert(
            ReadingProgressEntity(
                id = ReadingProgressEntity.kavitaKey(302),
                chapterId = 302,
                seriesId = 30,
                volumeId = 3,
                libraryId = 1,
                pageNum = 3,
                totalPages = 25,
                updatedAtEpochMs = 1_700_000_000_000L,
                isDirty = false,
            ),
        )

        coEvery { remoteDataSource.getChapterInfo(302, includeDimensions = true) } returns ChapterInfoDto(
            seriesId = 30,
            volumeId = 3,
            libraryId = 1,
            seriesName = "Monster",
            chapterTitle = "Ch 2",
            seriesFormat = ContentFormat.ARCHIVE.kavitaValue,
            pages = 25,
        )
        coEvery { remoteDataSource.getNextChapter(any(), any(), any()) } returns -1
        coEvery { remoteDataSource.getPrevChapter(any(), any(), any()) } returns -1
        coEvery { remoteDataSource.getProgress(302) } returns ProgressDto(
            chapterId = 302,
            pageNum = 18,
            lastModifiedUtc = "2024-02-01T00:00:00Z",
        )

        val loaded = readerRepo.loadKavitaChapter(302, 30, 3, 1)
        assertTrue(loaded.isSuccess)
        assertEquals(18, db.readingProgressDao().getByChapterId(302)?.pageNum)
        coVerify(exactly = 0) { remoteDataSource.saveProgress(any()) }
    }

    @Test
    fun `loadKavitaChapter falls back to cached DB and offline pages when network fails`() = runTest {
        db.seriesDao().upsert(
            SeriesEntity(
                id = 40,
                libraryId = 1,
                libraryName = "Manga",
                name = "Offline Manga",
                localizedName = null,
                sortName = null,
                summary = null,
                formatValue = ContentFormat.ARCHIVE.kavitaValue,
                pages = 20,
                pagesRead = 0,
                minNumber = 1f,
                maxNumber = 1f,
                publicationStatus = 0,
                genresJson = "[]",
                tagsJson = "[]",
                writersJson = "[]",
                isWantToRead = false,
                lastModifiedEpochMs = 0L,
                sortIndex = 0,
            ),
        )
        db.chapterDao().upsert(
            ChapterEntity(
                id = 401,
                volumeId = 400,
                seriesId = 40,
                number = "1",
                minNumber = 1f,
                maxNumber = 1f,
                range = "1",
                title = "Offline Ch 1",
                pages = 2,
                pagesRead = 0,
                isSpecial = false,
                fileCount = 1,
                lastReadingProgressUtcEpochMs = 0L,
            ),
        )
        val pageFile = File(context.cacheDir, "offline_p0.png").apply {
            writeBytes(createPngBytes(100, 200))
        }
        db.offlineCacheDao().upsertPage(
            OfflinePageCacheEntity(
                chapterId = 401,
                pageNumber = 0,
                seriesId = 40,
                volumeId = 400,
                filePath = pageFile.absolutePath,
                sizeBytes = pageFile.length(),
                lastAccessedAtEpochMs = 100L,
                isPinned = true,
            ),
        )

        coEvery { remoteDataSource.getChapterInfo(401, includeDimensions = true) } throws IOException("No network")

        val result = readerRepo.loadKavitaChapter(401, 40, 400, 1)
        assertTrue(result.isSuccess)
        val info = result.getOrThrow()
        assertEquals("Offline Manga", info.seriesName)
        assertEquals("Offline Ch 1", info.chapterTitle)
        assertEquals(2, info.pageCount)
        assertEquals(1, info.pageDimensions.size)
        assertFalse(info.pageDimensions.first().isWide)
        pageFile.delete()
    }

    @Test
    fun `loadLocalComic decodes page dimensions so wide splash pages are detected`() = runTest {
        val cbzFile = createTestCbz(
            destFile = File(context.cacheDir, "bounds_test.cbz"),
            pages = listOf(
                "001.png" to createPngBytes(800, 1200),
                "002.png" to createPngBytes(1600, 1000), // wide page
            ),
        )

        val localId = db.localComicDao().upsertPreservingId(
            LocalComicEntity(
                uri = cbzFile.toURI().toString(),
                title = "Bounds Test",
                pageCount = 2,
                lastOpenedAtEpochMs = 1000L,
                createdAtEpochMs = 1000L,
            ),
        )

        val result = readerRepo.loadLocalComic(localId)
        assertTrue(result.isSuccess)
        val info = result.getOrThrow()
        assertTrue(info.isLocal)
        assertEquals(2, info.pageCount)
        assertEquals(2, info.pageDimensions.size)
        assertFalse(info.pageDimensions[0].isWide)
        assertTrue(info.pageDimensions[1].isWide)
        assertEquals(1600, info.pageDimensions[1].width)
        assertEquals(1000, info.pageDimensions[1].height)

        cbzFile.delete()
    }
}
