package dev.vikingsen.runereader.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.vikingsen.runereader.core.archive.CbzArchiveExtractor
import dev.vikingsen.runereader.core.database.RuneReaderDatabase
import dev.vikingsen.runereader.core.database.entity.ChapterEntity
import dev.vikingsen.runereader.core.database.entity.LibraryEntity
import dev.vikingsen.runereader.core.database.entity.LocalComicEntity
import dev.vikingsen.runereader.core.database.entity.OfflinePageCacheEntity
import dev.vikingsen.runereader.core.database.entity.ReadingProgressEntity
import dev.vikingsen.runereader.core.database.entity.SeriesEntity
import dev.vikingsen.runereader.core.database.entity.SeriesReaderOverrideEntity
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.FitMode
import dev.vikingsen.runereader.core.model.LibraryType
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.model.ReadingProgress
import dev.vikingsen.runereader.core.model.SeriesReaderOverride
import dev.vikingsen.runereader.core.network.KavitaRemoteDataSource
import dev.vikingsen.runereader.core.network.dto.ChapterInfoDto
import dev.vikingsen.runereader.core.network.dto.ProgressDto
import dev.vikingsen.runereader.core.network.dto.ReadingProfileDto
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
import org.junit.Assert.assertNull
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
            libraryDao = db.libraryDao(),
            offlineCacheDao = db.offlineCacheDao(),
            readingProgressDao = db.readingProgressDao(),
            localComicDao = db.localComicDao(),
            seriesReaderOverrideDao = db.seriesReaderOverrideDao(),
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
        coEvery { remoteDataSource.saveProgress("default", any()) } throws IOException("Offline")

        readerRepo.saveProgress(
            ReadingProgress(
                id = ReadingProgressEntity.kavitaKey("default", 201),
                serverId = "default",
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

        val dirtyRow = db.readingProgressDao().getByChapterId("default", 201)!!
        assertTrue(dirtyRow.isDirty)
        assertEquals(9, dirtyRow.pageNum)

        // Come back online
        coEvery { remoteDataSource.saveProgress("default", any()) } returns Unit
        val flushResult = readerRepo.flushDirtyProgress()
        assertEquals(Result.success(1), flushResult)

        val cleaned = db.readingProgressDao().getByChapterId("default", 201)!!
        assertFalse(cleaned.isDirty)
        assertEquals(9, cleaned.pageNum)
    }

    @Test
    fun `multi-server flushDirtyProgress routes each row to its own serverId and isolates failures`() = runTest {
        db.readingProgressDao().upsert(
            ReadingProgressEntity(
                id = ReadingProgressEntity.kavitaKey("server-a", 10),
                serverId = "server-a",
                chapterId = 10,
                seriesId = 1,
                volumeId = 1,
                libraryId = 1,
                pageNum = 5,
                totalPages = 20,
                updatedAtEpochMs = nowMs,
                isDirty = true,
            ),
        )
        db.readingProgressDao().upsert(
            ReadingProgressEntity(
                id = ReadingProgressEntity.kavitaKey("server-b", 10),
                serverId = "server-b",
                chapterId = 10,
                seriesId = 1,
                volumeId = 1,
                libraryId = 1,
                pageNum = 12,
                totalPages = 20,
                updatedAtEpochMs = nowMs,
                isDirty = true,
            ),
        )

        coEvery { remoteDataSource.saveProgress("server-a", any()) } throws IOException("Server A offline")
        coEvery { remoteDataSource.saveProgress("server-b", any()) } returns Unit

        val flushResult = readerRepo.flushDirtyProgress()
        assertEquals(Result.success(1), flushResult)

        // Server A remains dirty, Server B flushed cleanly!
        assertTrue(db.readingProgressDao().getByChapterId("server-a", 10)!!.isDirty)
        assertFalse(db.readingProgressDao().getByChapterId("server-b", 10)!!.isDirty)
        coVerify(exactly = 1) { remoteDataSource.saveProgress("server-a", match { it.chapterId == 10 && it.pageNum == 5 }) }
        coVerify(exactly = 1) { remoteDataSource.saveProgress("server-b", match { it.chapterId == 10 && it.pageNum == 12 }) }
    }

    @Test
    fun `completed chapter progress updates local chapter pagesRead and remote pageNum to totalPages`() = runTest {
        db.chapterDao().upsertAll(
            listOf(
                ChapterEntity(
                    id = 205,
                    volumeId = 2,
                    seriesId = 20,
                    number = "1",
                    minNumber = 1f,
                    maxNumber = 1f,
                    range = "1",
                    title = "Chapter 1",
                    pages = 20,
                    pagesRead = 0,
                    isSpecial = false,
                    fileCount = 1,
                    lastReadingProgressUtcEpochMs = 0L,
                ),
            ),
        )
        coEvery { remoteDataSource.saveProgress("default", any()) } returns Unit

        readerRepo.saveProgress(
            ReadingProgress(
                id = ReadingProgressEntity.kavitaKey("default", 205),
                serverId = "default",
                chapterId = 205,
                seriesId = 20,
                volumeId = 2,
                libraryId = 1,
                pageNum = 19,
                totalPages = 20,
                updatedAtEpochMs = nowMs,
                isCompleted = true,
            ),
            immediate = true,
        )

        assertEquals(20, db.chapterDao().getById("default", 205)?.pagesRead)
        coVerify(exactly = 1) {
            remoteDataSource.saveProgress(
                "default",
                match { it.chapterId == 205 && it.pageNum == 20 },
            )
        }
        val row = db.readingProgressDao().getByChapterId("default", 205)!!
        assertTrue(row.isCompleted)
        assertFalse(row.isDirty)
    }

    @Test
    fun `offline completed chapter flushes pageNum equal to totalPages on reconnect`() = runTest {
        db.chapterDao().upsertAll(
            listOf(
                ChapterEntity(
                    id = 206,
                    volumeId = 2,
                    seriesId = 20,
                    number = "2",
                    minNumber = 2f,
                    maxNumber = 2f,
                    range = "2",
                    title = "Chapter 2",
                    pages = 15,
                    pagesRead = 0,
                    isSpecial = false,
                    fileCount = 1,
                    lastReadingProgressUtcEpochMs = 0L,
                ),
            ),
        )
        coEvery { remoteDataSource.saveProgress("default", any()) } throws IOException("Offline")

        readerRepo.saveProgress(
            ReadingProgress(
                id = ReadingProgressEntity.kavitaKey("default", 206),
                serverId = "default",
                chapterId = 206,
                seriesId = 20,
                volumeId = 2,
                libraryId = 1,
                pageNum = 14,
                totalPages = 15,
                updatedAtEpochMs = nowMs,
                isCompleted = true,
            ),
            immediate = true,
        )

        assertEquals(15, db.chapterDao().getById("default", 206)?.pagesRead)
        assertTrue(db.readingProgressDao().getByChapterId("default", 206)!!.isDirty)

        coEvery { remoteDataSource.saveProgress("default", any()) } returns Unit
        assertEquals(Result.success(1), readerRepo.flushDirtyProgress())
        coVerify(exactly = 2) {
            remoteDataSource.saveProgress(
                "default",
                match { it.chapterId == 206 && it.pageNum == 15 },
            )
        }
        assertFalse(db.readingProgressDao().getByChapterId("default", 206)!!.isDirty)
    }

    @Test
    fun `conflict resolution prefers dirty local progress when flush fails or server is older`() = runTest {
        // Local dirty progress at page 14, timestamp 2024-01-02T00:00:00Z
        val localTs = 1_704_153_600_000L
        db.readingProgressDao().upsert(
            ReadingProgressEntity(
                id = ReadingProgressEntity.kavitaKey("default", 301),
                serverId = "default",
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

        coEvery { remoteDataSource.getChapterInfo("default", 301, includeDimensions = true) } returns ChapterInfoDto(
            seriesId = 30,
            volumeId = 3,
            libraryId = 1,
            seriesName = "Monster",
            chapterTitle = "Ch 1",
            seriesFormat = ContentFormat.ARCHIVE.kavitaValue,
            pages = 25,
        )
        coEvery { remoteDataSource.getNextChapter("default", any(), any(), any()) } returns -1
        coEvery { remoteDataSource.getPrevChapter("default", any(), any(), any()) } returns -1
        // Flush fails offline, or server returns older timestamp (2024-01-01)
        coEvery { remoteDataSource.saveProgress("default", any()) } throws IOException("Timeout")
        coEvery { remoteDataSource.getProgress("default", 301) } returns ProgressDto(
            chapterId = 301,
            pageNum = 5,
            lastModifiedUtc = "2024-01-01T00:00:00Z",
        )

        val loaded = readerRepo.loadKavitaChapter("default", 301, 30, 3, 1)
        assertTrue(loaded.isSuccess)
        // Local dirty page 14 MUST win over older server page 5
        assertEquals(14, db.readingProgressDao().getByChapterId("default", 301)?.pageNum)
    }

    @Test
    fun `conflict resolution prefers server progress when local is clean`() = runTest {
        db.readingProgressDao().upsert(
            ReadingProgressEntity(
                id = ReadingProgressEntity.kavitaKey("default", 302),
                serverId = "default",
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

        coEvery { remoteDataSource.getChapterInfo("default", 302, includeDimensions = true) } returns ChapterInfoDto(
            seriesId = 30,
            volumeId = 3,
            libraryId = 1,
            seriesName = "Monster",
            chapterTitle = "Ch 2",
            seriesFormat = ContentFormat.ARCHIVE.kavitaValue,
            pages = 25,
        )
        coEvery { remoteDataSource.getNextChapter("default", any(), any(), any()) } returns -1
        coEvery { remoteDataSource.getPrevChapter("default", any(), any(), any()) } returns -1
        coEvery { remoteDataSource.getProgress("default", 302) } returns ProgressDto(
            chapterId = 302,
            pageNum = 18,
            lastModifiedUtc = "2024-02-01T00:00:00Z",
        )

        val loaded = readerRepo.loadKavitaChapter("default", 302, 30, 3, 1)
        assertTrue(loaded.isSuccess)
        assertEquals(18, db.readingProgressDao().getByChapterId("default", 302)?.pageNum)
        coVerify(exactly = 0) { remoteDataSource.saveProgress(any(), any()) }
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

        coEvery { remoteDataSource.getChapterInfo("default", 401, includeDimensions = true) } throws IOException("No network")

        val result = readerRepo.loadKavitaChapter("default", 401, 40, 400, 1)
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

    @Test
    fun `loadLocalComic autodetects RTL, LTR, and VERTICAL from ComicInfo xml`() = runTest {
        val mangaRtlCbz = createTestCbz(
            destFile = File(context.cacheDir, "manga_rtl_meta.cbz"),
            pages = listOf(
                "ComicInfo.xml" to "<ComicInfo><Manga>YesAndRightToLeft</Manga></ComicInfo>".toByteArray(),
                "001.png" to createPngBytes(400, 600),
            ),
        )
        val mangaRtlId = db.localComicDao().upsertPreservingId(
            LocalComicEntity(
                uri = mangaRtlCbz.toURI().toString(),
                title = "Manga RTL Meta",
                pageCount = 1,
                lastOpenedAtEpochMs = 1000L,
                createdAtEpochMs = 1000L,
            ),
        )
        val mangaRtlInfo = readerRepo.loadLocalComic(mangaRtlId).getOrThrow()
        assertEquals(ReaderMode.RTL, mangaRtlInfo.detectedReaderMode)
        mangaRtlCbz.delete()

        val mangaLtrCbz = createTestCbz(
            destFile = File(context.cacheDir, "manga_ltr_meta.cbz"),
            pages = listOf(
                "ComicInfo.xml" to "<ComicInfo><Manga>Yes</Manga></ComicInfo>".toByteArray(),
                "001.png" to createPngBytes(400, 600),
            ),
        )
        val mangaLtrId = db.localComicDao().upsertPreservingId(
            LocalComicEntity(
                uri = mangaLtrCbz.toURI().toString(),
                title = "Manga LTR Meta",
                pageCount = 1,
                lastOpenedAtEpochMs = 1000L,
                createdAtEpochMs = 1000L,
            ),
        )
        val mangaLtrInfo = readerRepo.loadLocalComic(mangaLtrId).getOrThrow()
        assertEquals(ReaderMode.LTR, mangaLtrInfo.detectedReaderMode)
        mangaLtrCbz.delete()

        val webtoonCbz = createTestCbz(
            destFile = File(context.cacheDir, "webtoon_meta.cbz"),
            pages = listOf(
                "ComicInfo.xml" to "<ComicInfo><Manga>YesAndRightToLeft</Manga><Format>Webtoon</Format></ComicInfo>".toByteArray(),
                "001.png" to createPngBytes(400, 1200),
            ),
        )
        val webtoonId = db.localComicDao().upsertPreservingId(
            LocalComicEntity(
                uri = webtoonCbz.toURI().toString(),
                title = "Webtoon Meta",
                pageCount = 1,
                lastOpenedAtEpochMs = 1000L,
                createdAtEpochMs = 1000L,
            ),
        )
        val webtoonInfo = readerRepo.loadLocalComic(webtoonId).getOrThrow()
        assertEquals(ReaderMode.VERTICAL, webtoonInfo.detectedReaderMode)
        webtoonCbz.delete()
    }

    @Test
    fun `loadKavitaChapter autodetects from explicit ReadingProfile and falls back to LibraryType on default profile`() = runTest {
        coEvery { remoteDataSource.getChapterInfo("default", 501, includeDimensions = true) } returns ChapterInfoDto(
            seriesId = 50,
            volumeId = 5,
            libraryId = 1,
            libraryType = LibraryType.MANGA.kavitaValue,
            seriesName = "Default Profile Manga",
            chapterTitle = "Ch 1",
            seriesFormat = ContentFormat.ARCHIVE.kavitaValue,
            pages = 10,
        )
        coEvery { remoteDataSource.getNextChapter("default", any(), any(), any()) } returns -1
        coEvery { remoteDataSource.getPrevChapter("default", any(), any(), any()) } returns -1
        coEvery { remoteDataSource.getProgress("default", 501) } returns ProgressDto(chapterId = 501, pageNum = 0)
        // Default profile (kind = 0) should NOT override LibraryType.MANGA
        coEvery { remoteDataSource.getReadingProfile("default", 1, 50) } returns ReadingProfileDto(
            id = 1,
            name = "Default",
            kind = ReadingProfileDto.KIND_DEFAULT,
            readingDirection = ReadingProfileDto.DIRECTION_LEFT_TO_RIGHT,
            readerMode = ReadingProfileDto.READER_MODE_LEFT_RIGHT,
        )

        val defaultProfileResult = readerRepo.loadKavitaChapter("default", 501, 50, 5, 1).getOrThrow()
        assertEquals(ReaderMode.RTL, defaultProfileResult.detectedReaderMode)

        // Explicit user profile (kind = 1) with Webtoon overrides LibraryType.MANGA
        coEvery { remoteDataSource.getReadingProfile("default", 1, 50) } returns ReadingProfileDto(
            id = 2,
            name = "Webtoon Profile",
            kind = ReadingProfileDto.KIND_USER,
            readingDirection = ReadingProfileDto.DIRECTION_LEFT_TO_RIGHT,
            readerMode = ReadingProfileDto.READER_MODE_WEBTOON,
        )

        val explicitProfileResult = readerRepo.loadKavitaChapter("default", 501, 50, 5, 1).getOrThrow()
        assertEquals(ReaderMode.VERTICAL, explicitProfileResult.detectedReaderMode)
    }

    @Test
    fun `loadKavitaChapter prefers cached LibraryEntity type over ChapterInfoDto libraryType and avoids RTL fallback when omitted`() = runTest {
        // When ChapterInfoDto omits libraryType (null) and no LibraryEntity is cached,
        // detectedReaderMode should be null so user defaults apply rather than assuming MANGA/RTL.
        coEvery { remoteDataSource.getChapterInfo("default", 502, includeDimensions = true) } returns ChapterInfoDto(
            seriesId = 51,
            volumeId = 6,
            libraryId = 99,
            libraryType = null,
            seriesName = "Omitted LibraryType Comic",
            chapterTitle = "Ch 1",
            seriesFormat = ContentFormat.ARCHIVE.kavitaValue,
            pages = 10,
        )
        coEvery { remoteDataSource.getNextChapter("default", any(), any(), any()) } returns -1
        coEvery { remoteDataSource.getPrevChapter("default", any(), any(), any()) } returns -1
        coEvery { remoteDataSource.getProgress("default", 502) } returns ProgressDto(chapterId = 502, pageNum = 0)
        coEvery { remoteDataSource.getReadingProfile("default", 99, 51) } returns ReadingProfileDto(
            id = 1,
            name = "Default",
            kind = ReadingProfileDto.KIND_DEFAULT,
            readingDirection = ReadingProfileDto.DIRECTION_LEFT_TO_RIGHT,
            readerMode = ReadingProfileDto.READER_MODE_LEFT_RIGHT,
        )

        val omittedResult = readerRepo.loadKavitaChapter("default", 502, 51, 6, 99).getOrThrow()
        assertEquals(null, omittedResult.detectedReaderMode)

        // When ChapterInfoDto reports 0 (Manga) but cached LibraryEntity is COMIC (1),
        // cached LibraryEntity takes precedence so Western comics open LTR.
        db.libraryDao().upsert(LibraryEntity(id = 1, name = "Comics", typeValue = LibraryType.COMIC.kavitaValue))
        coEvery { remoteDataSource.getChapterInfo("default", 503, includeDimensions = true) } returns ChapterInfoDto(
            seriesId = 52,
            volumeId = 7,
            libraryId = 1,
            libraryType = 0,
            seriesName = "Dune Graphic Novel",
            chapterTitle = "Issue #1",
            seriesFormat = ContentFormat.ARCHIVE.kavitaValue,
            pages = 182,
        )
        coEvery { remoteDataSource.getProgress("default", 503) } returns ProgressDto(chapterId = 503, pageNum = 0)
        coEvery { remoteDataSource.getReadingProfile("default", 1, 52) } returns ReadingProfileDto(
            id = 1,
            name = "Default",
            kind = ReadingProfileDto.KIND_DEFAULT,
            readingDirection = ReadingProfileDto.DIRECTION_LEFT_TO_RIGHT,
            readerMode = ReadingProfileDto.READER_MODE_LEFT_RIGHT,
        )

        val comicLibResult = readerRepo.loadKavitaChapter("default", 503, 52, 7, 1).getOrThrow()
        assertEquals(ReaderMode.LTR, comicLibResult.detectedReaderMode)
    }

    @Test
    fun `loadKavitaChapter offline autodetects from cached LibraryEntity`() = runTest {
        db.libraryDao().upsert(LibraryEntity(id = 7, name = "Manga Lib", typeValue = LibraryType.MANGA.kavitaValue))
        db.seriesDao().upsert(
            SeriesEntity(
                id = 70,
                libraryId = 7,
                libraryName = "Manga Lib",
                name = "Offline Manga",
                localizedName = null,
                sortName = null,
                summary = null,
                formatValue = ContentFormat.ARCHIVE.kavitaValue,
                pages = 10,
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
                id = 701,
                volumeId = 700,
                seriesId = 70,
                number = "1",
                minNumber = 1f,
                maxNumber = 1f,
                range = "1",
                title = "Offline Ch 1",
                pages = 5,
                pagesRead = 0,
                isSpecial = false,
                fileCount = 1,
                lastReadingProgressUtcEpochMs = 0L,
            ),
        )
        coEvery { remoteDataSource.getChapterInfo("default", 701, includeDimensions = true) } throws IOException("Offline")

        val offlineInfo = readerRepo.loadKavitaChapter("default", 701, 70, 700, 7).getOrThrow()
        assertEquals(ReaderMode.RTL, offlineInfo.detectedReaderMode)
    }

    @Test
    fun `committed test-fixtures CBZs autodetect expected reading directions`() = runTest {
        val fixturesDir = locateTestFixturesDir()
            ?: error("Could not locate test-fixtures directory")

        val expected = listOf(
            Triple("test_rtl_manga.cbz", ReaderMode.RTL, 5),
            Triple("test_ltr_comic.cbz", ReaderMode.LTR, 5),
            Triple("test_vertical_webtoon.cbz", ReaderMode.VERTICAL, 4),
            Triple("test_fallback.cbz", null, 5),
        )

        for ((fileName, expectedMode, expectedPages) in expected) {
            val file = File(fixturesDir, fileName)
            assertTrue("Missing fixture $fileName", file.isFile)
            val id = db.localComicDao().upsertPreservingId(
                LocalComicEntity(
                    uri = file.toURI().toString(),
                    title = fileName,
                    pageCount = expectedPages,
                    lastOpenedAtEpochMs = 1000L,
                    createdAtEpochMs = 1000L,
                ),
            )
            val info = readerRepo.loadLocalComic(id).getOrThrow()
            assertEquals("Unexpected mode for $fileName", expectedMode, info.detectedReaderMode)
            assertEquals("Unexpected page count for $fileName", expectedPages, info.pageCount)
            assertEquals("Expected decoded bounds for all pages of $fileName", expectedPages, info.pageDimensions.size)
        }
    }

    @Test
    fun `seriesReaderOverride saves, loads, updates, clears, and handles empty or unknown values`() = runTest {
        assertNull(readerRepo.getSeriesReaderOverride(serverId = "default", seriesId = 10))

        val initial = SeriesReaderOverride(
            id = "",
            serverId = "default",
            seriesId = 10,
            readerMode = ReaderMode.RTL,
            fitMode = FitMode.WIDTH,
            doublePageMode = DoublePageMode.ALWAYS,
            coverOffsetEnabled = false,
        )
        readerRepo.saveSeriesReaderOverride(initial)

        val loaded = readerRepo.getSeriesReaderOverride(serverId = "default", seriesId = 10)!!
        assertEquals(SeriesReaderOverrideEntity.kavitaKey("default", 10), loaded.id)
        assertEquals(10, loaded.seriesId)
        assertEquals(ReaderMode.RTL, loaded.readerMode)
        assertEquals(FitMode.WIDTH, loaded.fitMode)
        assertEquals(DoublePageMode.ALWAYS, loaded.doublePageMode)
        assertEquals(false, loaded.coverOffsetEnabled)
        assertEquals(nowMs, loaded.updatedAtEpochMs)

        // Saving an override with all nullable fields cleared removes the row
        readerRepo.saveSeriesReaderOverride(
            SeriesReaderOverride(id = loaded.id, serverId = "default", seriesId = 10),
        )
        assertNull(readerRepo.getSeriesReaderOverride(serverId = "default", seriesId = 10))
        assertNull(db.seriesReaderOverrideDao().getBySeriesId("default", 10))

        // Local comic override round-trips and clears independently
        val localOverride = SeriesReaderOverride(
            id = "",
            localComicId = 55L,
            readerMode = ReaderMode.VERTICAL,
            fitMode = FitMode.HEIGHT,
        )
        readerRepo.saveSeriesReaderOverride(localOverride)
        val loadedLocal = readerRepo.getSeriesReaderOverride(localComicId = 55L)!!
        assertEquals(SeriesReaderOverrideEntity.localKey(55L), loadedLocal.id)
        assertEquals(ReaderMode.VERTICAL, loadedLocal.readerMode)
        assertEquals(FitMode.HEIGHT, loadedLocal.fitMode)
        assertNull(loadedLocal.doublePageMode)
        assertNull(loadedLocal.coverOffsetEnabled)

        readerRepo.clearSeriesReaderOverride(localComicId = 55L)
        assertNull(readerRepo.getSeriesReaderOverride(localComicId = 55L))

        // Unknown enum values in DB decode safely to null without throwing
        db.seriesReaderOverrideDao().upsert(
            SeriesReaderOverrideEntity(
                id = SeriesReaderOverrideEntity.kavitaKey("default", 99),
                serverId = "default",
                seriesId = 99,
                readerModeValue = "FUTURE_MODE",
                fitModeValue = "WIDTH",
                doublePageModeValue = "UNKNOWN_SPREAD",
                coverOffsetEnabled = true,
                updatedAtEpochMs = nowMs,
            ),
        )
        val resilient = readerRepo.getSeriesReaderOverride(serverId = "default", seriesId = 99)!!
        assertNull(resilient.readerMode)
        assertEquals(FitMode.WIDTH, resilient.fitMode)
        assertNull(resilient.doublePageMode)
        assertEquals(true, resilient.coverOffsetEnabled)
    }

    private fun locateTestFixturesDir(): File? {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        repeat(4) {
            val current = dir ?: return null
            val candidate = File(current, "test-fixtures")
            if (candidate.isDirectory) return candidate
            dir = current.parentFile
        }
        return null
    }
}
