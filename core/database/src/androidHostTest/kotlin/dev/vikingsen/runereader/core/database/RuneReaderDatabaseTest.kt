package dev.vikingsen.runereader.core.database

import android.content.Context
import androidx.paging.PagingSource
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.vikingsen.runereader.core.database.entity.ChapterDownloadEntity
import dev.vikingsen.runereader.core.database.entity.ChapterEntity
import dev.vikingsen.runereader.core.database.entity.LibraryEntity
import dev.vikingsen.runereader.core.database.entity.LocalComicEntity
import dev.vikingsen.runereader.core.database.entity.OfflinePageCacheEntity
import dev.vikingsen.runereader.core.database.entity.ReadingProgressEntity
import dev.vikingsen.runereader.core.database.entity.SeriesEntity
import dev.vikingsen.runereader.core.database.entity.SeriesReaderOverrideEntity
import dev.vikingsen.runereader.core.database.entity.VolumeEntity
import dev.vikingsen.runereader.core.database.di.coreDatabaseModule
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.ReadStatusFilter
import dev.vikingsen.runereader.core.model.SeriesSortField
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.annotation.Config

@RunWith(OfflineRobolectricRunner::class)
@Config(sdk = [34])
class RuneReaderDatabaseTest {

    private lateinit var context: Context
    private lateinit var db: RuneReaderDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, RuneReaderDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
        stopKoin()
    }

    @Test
    fun `library volume and chapter CRUD operations`() = runTest {
        val library = LibraryEntity(id = 1, name = "Manga", typeValue = 0)
        db.libraryDao().upsert(library)
        assertEquals(listOf(library), db.libraryDao().observeAll(DEFAULT_LEGACY_SERVER_ID).first())

        val series = sampleSeries(id = 10, libraryId = 1, name = "Berserk")
        db.seriesDao().upsert(series)
        assertEquals(series, db.seriesDao().getById(DEFAULT_LEGACY_SERVER_ID, 10))

        val volume = sampleVolume(id = 100, seriesId = 10, number = 1)
        db.volumeDao().upsert(volume)
        assertEquals(listOf(volume), db.volumeDao().getBySeriesId(DEFAULT_LEGACY_SERVER_ID, 10))

        val chapter = sampleChapter(id = 1000, volumeId = 100, seriesId = 10)
        db.chapterDao().upsert(chapter)
        assertEquals(chapter, db.chapterDao().getById(DEFAULT_LEGACY_SERVER_ID, 1000))
        assertEquals(listOf(chapter), db.chapterDao().getByVolumeId(DEFAULT_LEGACY_SERVER_ID, 100))
        assertEquals(listOf(chapter), db.chapterDao().getBySeriesId(DEFAULT_LEGACY_SERVER_ID, 10))
    }

    @Test
    fun `upsert on SeriesEntity does not cascade-delete child VolumeEntity rows`() = runTest {
        val initialSeries = sampleSeries(id = 10, libraryId = 1, name = "Vinland Saga", pagesRead = 0)
        val volume1 = sampleVolume(id = 101, seriesId = 10, number = 1)
        val volume2 = sampleVolume(id = 102, seriesId = 10, number = 2)

        db.seriesDao().upsert(initialSeries)
        db.volumeDao().upsertAll(listOf(volume1, volume2))
        assertEquals(2, db.volumeDao().getBySeriesId(DEFAULT_LEGACY_SERVER_ID, 10).size)

        // Upsert updated SeriesEntity with the same PK
        val updatedSeries = initialSeries.copy(pagesRead = 42, isWantToRead = true)
        db.seriesDao().upsert(updatedSeries)

        val fetchedSeries = db.seriesDao().getById(DEFAULT_LEGACY_SERVER_ID, 10)
        assertEquals(42, fetchedSeries?.pagesRead)
        assertEquals(true, fetchedSeries?.isWantToRead)

        // Child volumes MUST still be intact
        val survivingVolumes = db.volumeDao().getBySeriesId(DEFAULT_LEGACY_SERVER_ID, 10)
        assertEquals(listOf(volume1, volume2), survivingVolumes)
    }

    @Test
    fun `series pagingSource filters by library query read status and sorts`() = runTest {
        val s1 = sampleSeries(
            id = 1,
            libraryId = 1,
            name = "Alpha Unread",
            sortName = "alpha",
            pages = 100,
            pagesRead = 0,
            lastModifiedEpochMs = 1000L,
            sortIndex = 0,
        )
        val s2 = sampleSeries(
            id = 2,
            libraryId = 1,
            name = "Beta Reading",
            sortName = "beta",
            pages = 100,
            pagesRead = 50,
            lastModifiedEpochMs = 3000L,
            sortIndex = 1,
        )
        val s3 = sampleSeries(
            id = 3,
            libraryId = 1,
            name = "Gamma Complete",
            sortName = "gamma",
            pages = 100,
            pagesRead = 100,
            lastModifiedEpochMs = 2000L,
            sortIndex = 2,
        )
        val s4 = sampleSeries(
            id = 4,
            libraryId = 2,
            name = "Other Library Comic",
            sortName = "other",
            pages = 50,
            pagesRead = 10,
            lastModifiedEpochMs = 4000L,
            sortIndex = 0,
        )
        db.seriesDao().upsertAll(listOf(s1, s2, s3, s4))

        // Filter by libraryId = 1, all items, sorted by SORT_NAME DESC
        val lib1Desc = loadPaging(
            libraryId = 1,
            query = "",
            sortField = SeriesSortField.SORT_NAME,
            ascending = false,
            readFilter = ReadStatusFilter.ALL,
        )
        assertEquals(listOf(3, 2, 1), lib1Desc.map { it.id })

        // Filter by search query matching localized/name across all libraries
        val searchResult = loadPaging(
            libraryId = null,
            query = "Beta",
            sortField = SeriesSortField.SORT_NAME,
            ascending = true,
            readFilter = ReadStatusFilter.ALL,
        )
        assertEquals(listOf(2), searchResult.map { it.id })

        // Read status filters
        assertEquals(
            listOf(1),
            loadPaging(libraryId = 1, readFilter = ReadStatusFilter.UNREAD).map { it.id },
        )
        assertEquals(
            listOf(2),
            loadPaging(libraryId = 1, readFilter = ReadStatusFilter.IN_PROGRESS).map { it.id },
        )
        assertEquals(
            listOf(3),
            loadPaging(libraryId = 1, readFilter = ReadStatusFilter.COMPLETED).map { it.id },
        )

        // Sort by LAST_MODIFIED_DATE DESC
        val byModifiedDesc = loadPaging(
            libraryId = 1,
            sortField = SeriesSortField.LAST_MODIFIED_DATE,
            ascending = false,
        )
        assertEquals(listOf(2, 3, 1), byModifiedDesc.map { it.id })
    }

    @Test
    fun `localComic upsertPreservingId preserves id on uri conflict and keeps progress linked`() = runTest {
        val dao = db.localComicDao()
        val progressDao = db.readingProgressDao()

        val initial = LocalComicEntity(
            uri = "content://com.example/comic.cbz",
            title = "Original Title",
            pageCount = 24,
            coverCachePath = "/cache/cover1.jpg",
            lastOpenedAtEpochMs = 1000L,
            createdAtEpochMs = 1000L,
        )
        val firstId = dao.upsertPreservingId(initial)
        assertTrue(firstId > 0L)

        val progress = ReadingProgressEntity(
            id = ReadingProgressEntity.localKey(firstId),
            localComicId = firstId,
            pageNum = 11,
            totalPages = 24,
            updatedAtEpochMs = 1500L,
            isDirty = false,
            isCompleted = false,
        )
        progressDao.upsert(progress)

        // Re-import / upsert same URI with updated title & timestamp
        val reimported = LocalComicEntity(
            uri = "content://com.example/comic.cbz",
            title = "Updated Title",
            pageCount = 28,
            coverCachePath = "/cache/cover2.jpg",
            lastOpenedAtEpochMs = 5000L,
            createdAtEpochMs = 5000L,
        )
        val secondId = dao.upsertPreservingId(reimported)

        assertEquals(firstId, secondId)
        assertEquals(1, dao.getAll().size)

        val stored = dao.getById(firstId)!!
        assertEquals("Updated Title", stored.title)
        assertEquals(28, stored.pageCount)
        assertEquals(5000L, stored.lastOpenedAtEpochMs)
        assertEquals(1000L, stored.createdAtEpochMs)

        // Reading progress must remain linked to firstId
        val linkedProgress = progressDao.getByLocalComicId(firstId)
        assertNotNull(linkedProgress)
        assertEquals(11, linkedProgress?.pageNum)
    }

    @Test
    fun `localComic observeAll orders by lastOpenedAtEpochMs descending`() = runTest {
        val dao = db.localComicDao()
        dao.upsertPreservingId(
            LocalComicEntity(
                uri = "file:///old.cbz",
                title = "Old",
                pageCount = 10,
                lastOpenedAtEpochMs = 100L,
                createdAtEpochMs = 100L,
            ),
        )
        dao.upsertPreservingId(
            LocalComicEntity(
                uri = "file:///newest.cbz",
                title = "Newest",
                pageCount = 10,
                lastOpenedAtEpochMs = 300L,
                createdAtEpochMs = 300L,
            ),
        )
        dao.upsertPreservingId(
            LocalComicEntity(
                uri = "file:///middle.cbz",
                title = "Middle",
                pageCount = 10,
                lastOpenedAtEpochMs = 200L,
                createdAtEpochMs = 200L,
            ),
        )

        val ordered = dao.observeAll().first()
        assertEquals(listOf("Newest", "Middle", "Old"), ordered.map { it.title })
    }

    @Test
    fun `readingProgress dirty queue and clean transitions`() = runTest {
        val dao = db.readingProgressDao()
        val dirty1 = ReadingProgressEntity(
            id = ReadingProgressEntity.kavitaKey(DEFAULT_LEGACY_SERVER_ID, 101),
            serverId = DEFAULT_LEGACY_SERVER_ID,
            chapterId = 101,
            seriesId = 10,
            volumeId = 1,
            libraryId = 1,
            pageNum = 5,
            totalPages = 20,
            updatedAtEpochMs = 200L,
            isDirty = true,
        )
        val dirty2 = ReadingProgressEntity(
            id = ReadingProgressEntity.kavitaKey(DEFAULT_LEGACY_SERVER_ID, 102),
            serverId = DEFAULT_LEGACY_SERVER_ID,
            chapterId = 102,
            seriesId = 10,
            volumeId = 1,
            libraryId = 1,
            pageNum = 12,
            totalPages = 20,
            updatedAtEpochMs = 100L,
            isDirty = true,
        )
        val clean = ReadingProgressEntity(
            id = ReadingProgressEntity.kavitaKey(DEFAULT_LEGACY_SERVER_ID, 103),
            serverId = DEFAULT_LEGACY_SERVER_ID,
            chapterId = 103,
            seriesId = 10,
            volumeId = 1,
            libraryId = 1,
            pageNum = 20,
            totalPages = 20,
            updatedAtEpochMs = 300L,
            isDirty = false,
            isCompleted = true,
        )

        dao.upsertAll(listOf(dirty1, dirty2, clean))

        val dirtyRows = dao.getDirtyProgress()
        assertEquals(listOf(102, 101), dirtyRows.map { it.chapterId })

        dao.markClean(dirty2.id)
        val remainingDirty = dao.getDirtyProgress()
        assertEquals(listOf(101), remainingDirty.map { it.chapterId })
        assertEquals(false, dao.getByChapterId(DEFAULT_LEGACY_SERVER_ID, 102)?.isDirty)
    }

    @Test
    fun `offlineCache LRU eviction and sums strictly exclude pinned pages`() = runTest {
        val dao = db.offlineCacheDao()
        // Insert a pinned page with the OLDEST timestamp to ensure it is never returned or summed
        val pinnedOldest = OfflinePageCacheEntity(
            chapterId = 1,
            pageNumber = 0,
            seriesId = 10,
            volumeId = 100,
            filePath = "/files/1/0",
            sizeBytes = 5_000L,
            lastAccessedAtEpochMs = 10L,
            isPinned = true,
        )
        val unpinnedOld = OfflinePageCacheEntity(
            chapterId = 2,
            pageNumber = 0,
            seriesId = 10,
            volumeId = 100,
            filePath = "/files/2/0",
            sizeBytes = 1_000L,
            lastAccessedAtEpochMs = 100L,
            isPinned = false,
        )
        val unpinnedNewer = OfflinePageCacheEntity(
            chapterId = 2,
            pageNumber = 1,
            seriesId = 10,
            volumeId = 100,
            filePath = "/files/2/1",
            sizeBytes = 2_500L,
            lastAccessedAtEpochMs = 200L,
            isPinned = false,
        )
        val unpinnedNewest = OfflinePageCacheEntity(
            chapterId = 3,
            pageNumber = 0,
            seriesId = 20,
            volumeId = 200,
            filePath = "/files/3/0",
            sizeBytes = 3_000L,
            lastAccessedAtEpochMs = 300L,
            isPinned = false,
        )

        dao.upsertPages(listOf(pinnedOldest, unpinnedNewer, unpinnedOld, unpinnedNewest))

        assertEquals(6_500L, dao.sumUnpinnedCacheBytes())
        assertEquals(5_000L, dao.sumPinnedBytes())

        val evictionCandidates = dao.getOldestUnpinnedPages(limit = 10)
        assertEquals(3, evictionCandidates.size)
        assertTrue(evictionCandidates.none { it.isPinned })
        assertEquals(
            listOf(unpinnedOld, unpinnedNewer, unpinnedNewest),
            evictionCandidates,
        )

        // Delete unpinned cache -> pinned page must survive!
        dao.deleteUnpinned()
        assertEquals(0L, dao.sumUnpinnedCacheBytes())
        assertEquals(5_000L, dao.sumPinnedBytes())
        assertNotNull(dao.getPage(DEFAULT_LEGACY_SERVER_ID, chapterId = 1, pageNumber = 0))
        assertNull(dao.getPage(DEFAULT_LEGACY_SERVER_ID, chapterId = 2, pageNumber = 0))

        // Promote unpinned chapter to pinned
        dao.upsertPage(unpinnedNewest)
        assertEquals(3_000L, dao.sumUnpinnedCacheBytes())
        dao.promoteChapterToPinned(DEFAULT_LEGACY_SERVER_ID, chapterId = 3)
        assertEquals(0L, dao.sumUnpinnedCacheBytes())
        assertEquals(8_000L, dao.sumPinnedBytes())
    }

    @Test
    fun `clearKavitaUserData wipes Kavita tables and progress while preserving local comics`() = runTest {
        db.libraryDao().upsert(LibraryEntity(id = 1, name = "Comics", typeValue = 1))
        db.seriesDao().upsert(sampleSeries(id = 10, libraryId = 1, name = "Saga"))
        db.volumeDao().upsert(sampleVolume(id = 100, seriesId = 10, number = 1))
        db.chapterDao().upsert(sampleChapter(id = 1000, volumeId = 100, seriesId = 10))
        db.offlineCacheDao().upsertPage(
            OfflinePageCacheEntity(
                chapterId = 1000,
                pageNumber = 0,
                seriesId = 10,
                volumeId = 100,
                filePath = "/files/1000/0",
                sizeBytes = 2048L,
                lastAccessedAtEpochMs = 500L,
                isPinned = true,
            ),
        )
        db.offlineCacheDao().upsertChapterDownload(
            ChapterDownloadEntity(
                chapterId = 1000,
                seriesId = 10,
                volumeId = 100,
                seriesName = "Saga",
                chapterTitle = "Chapter 1",
                statusValue = DownloadStatus.DOWNLOADED.name,
                totalPages = 20,
                downloadedPages = 20,
                updatedAtEpochMs = 500L,
            ),
        )
        db.readingProgressDao().upsert(
            ReadingProgressEntity(
                id = ReadingProgressEntity.kavitaKey(DEFAULT_LEGACY_SERVER_ID, 1000),
                serverId = DEFAULT_LEGACY_SERVER_ID,
                chapterId = 1000,
                seriesId = 10,
                volumeId = 100,
                libraryId = 1,
                pageNum = 7,
                totalPages = 20,
                updatedAtEpochMs = 500L,
                isDirty = true,
            ),
        )
        db.seriesReaderOverrideDao().upsert(
            SeriesReaderOverrideEntity(
                id = SeriesReaderOverrideEntity.kavitaKey(DEFAULT_LEGACY_SERVER_ID, 10),
                serverId = DEFAULT_LEGACY_SERVER_ID,
                seriesId = 10,
                readerModeValue = "RTL",
                fitModeValue = "WIDTH",
                updatedAtEpochMs = 500L,
            ),
        )

        val localId = db.localComicDao().upsertPreservingId(
            LocalComicEntity(
                uri = "content://local/my_comic.cbz",
                title = "My Local Comic",
                pageCount = 30,
                lastOpenedAtEpochMs = 900L,
                createdAtEpochMs = 800L,
            ),
        )
        db.readingProgressDao().upsert(
            ReadingProgressEntity(
                id = ReadingProgressEntity.localKey(localId),
                localComicId = localId,
                pageNum = 15,
                totalPages = 30,
                updatedAtEpochMs = 950L,
            ),
        )
        db.seriesReaderOverrideDao().upsert(
            SeriesReaderOverrideEntity(
                id = SeriesReaderOverrideEntity.localKey(localId),
                localComicId = localId,
                readerModeValue = "VERTICAL",
                coverOffsetEnabled = false,
                updatedAtEpochMs = 950L,
            ),
        )

        db.clearKavitaUserData()

        // All Kavita data must be wiped
        val s = DEFAULT_LEGACY_SERVER_ID
        assertTrue(db.libraryDao().getAll(s).isEmpty())
        assertNull(db.seriesDao().getById(s, 10))
        assertTrue(db.volumeDao().getBySeriesId(s, 10).isEmpty())
        assertTrue(db.chapterDao().getBySeriesId(s, 10).isEmpty())
        assertTrue(db.offlineCacheDao().getPagesForChapter(s, 1000).isEmpty())
        assertNull(db.offlineCacheDao().getChapterDownload(s, 1000))
        assertNull(db.readingProgressDao().getByChapterId(s, 1000))
        assertTrue(db.readingProgressDao().getDirtyProgress().isEmpty())
        assertNull(db.seriesReaderOverrideDao().getBySeriesId(s, 10))

        // Local comics, local reading progress, and local reader overrides MUST survive
        val survivingLocal = db.localComicDao().getById(localId)
        assertNotNull(survivingLocal)
        assertEquals("My Local Comic", survivingLocal?.title)
        val survivingLocalProgress = db.readingProgressDao().getByLocalComicId(localId)
        assertNotNull(survivingLocalProgress)
        assertEquals(15, survivingLocalProgress?.pageNum)
        val survivingLocalOverride = db.seriesReaderOverrideDao().getByLocalComicId(localId)
        assertNotNull(survivingLocalOverride)
        assertEquals("VERTICAL", survivingLocalOverride?.readerModeValue)
        assertEquals(false, survivingLocalOverride?.coverOffsetEnabled)
    }

    @Test
    fun `seriesReaderOverrideDao supports CRUD, observe, and targeted deletes`() = runTest {
        val dao = db.seriesReaderOverrideDao()
        val s = DEFAULT_LEGACY_SERVER_ID
        val kavitaOverride = SeriesReaderOverrideEntity(
            id = SeriesReaderOverrideEntity.kavitaKey(s, 42),
            serverId = s,
            seriesId = 42,
            readerModeValue = "RTL",
            fitModeValue = "WIDTH",
            doublePageModeValue = "ALWAYS",
            coverOffsetEnabled = false,
            updatedAtEpochMs = 1000L,
        )
        dao.upsert(kavitaOverride)
        assertEquals(kavitaOverride, dao.getBySeriesId(s, 42))
        assertEquals(kavitaOverride, dao.observeBySeriesId(s, 42).first())

        val updated = kavitaOverride.copy(readerModeValue = "VERTICAL", updatedAtEpochMs = 2000L)
        dao.upsert(updated)
        assertEquals(updated, dao.getBySeriesId(s, 42))

        val localOverride = SeriesReaderOverrideEntity(
            id = SeriesReaderOverrideEntity.localKey(9L),
            localComicId = 9L,
            fitModeValue = "HEIGHT",
            updatedAtEpochMs = 1500L,
        )
        dao.upsert(localOverride)
        assertEquals(localOverride, dao.getByLocalComicId(9L))
        assertEquals(localOverride, dao.observeByLocalComicId(9L).first())

        dao.deleteBySeriesId(s, 42)
        assertNull(dao.getBySeriesId(s, 42))
        assertNotNull(dao.getByLocalComicId(9L))

        dao.deleteByLocalComicId(9L)
        assertNull(dao.getByLocalComicId(9L))
    }

    @Test
    fun `MIGRATION_2_3 creates series_reader_override schema matching Room expectations`() = runTest {
        val dbName = "migration_2_3_test.db"
        context.deleteDatabase(dbName)

        // Create a version-2 database file with all v2 tables and a sample library row
        val v2File = context.getDatabasePath(dbName)
        v2File.parentFile?.mkdirs()
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(v2File, null).use { sqlite ->
            sqlite.execSQL(
                "CREATE TABLE IF NOT EXISTS `libraries` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `typeValue` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
            sqlite.execSQL(
                "CREATE TABLE IF NOT EXISTS `series` (`id` INTEGER NOT NULL, `libraryId` INTEGER NOT NULL, `libraryName` TEXT, `name` TEXT NOT NULL, `localizedName` TEXT, `sortName` TEXT, `summary` TEXT, `formatValue` INTEGER NOT NULL, `pages` INTEGER NOT NULL, `pagesRead` INTEGER NOT NULL, `minNumber` REAL NOT NULL, `maxNumber` REAL NOT NULL, `publicationStatus` INTEGER NOT NULL, `genresJson` TEXT NOT NULL, `tagsJson` TEXT NOT NULL, `writersJson` TEXT NOT NULL, `isWantToRead` INTEGER NOT NULL, `lastModifiedEpochMs` INTEGER NOT NULL, `sortIndex` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
            sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_series_libraryId` ON `series` (`libraryId`)")
            sqlite.execSQL(
                "CREATE TABLE IF NOT EXISTS `volumes` (`id` INTEGER NOT NULL, `seriesId` INTEGER NOT NULL, `number` INTEGER NOT NULL, `minNumber` REAL NOT NULL, `maxNumber` REAL NOT NULL, `name` TEXT NOT NULL, `pages` INTEGER NOT NULL, `pagesRead` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`seriesId`) REFERENCES `series`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
            sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_volumes_seriesId` ON `volumes` (`seriesId`)")
            sqlite.execSQL(
                "CREATE TABLE IF NOT EXISTS `chapters` (`id` INTEGER NOT NULL, `volumeId` INTEGER NOT NULL, `seriesId` INTEGER NOT NULL, `number` TEXT NOT NULL, `minNumber` REAL NOT NULL, `maxNumber` REAL NOT NULL, `range` TEXT NOT NULL, `title` TEXT NOT NULL, `pages` INTEGER NOT NULL, `pagesRead` INTEGER NOT NULL, `isSpecial` INTEGER NOT NULL, `fileCount` INTEGER NOT NULL, `lastReadingProgressUtcEpochMs` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
            sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_chapters_volumeId` ON `chapters` (`volumeId`)")
            sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_chapters_seriesId` ON `chapters` (`seriesId`)")
            sqlite.execSQL(
                "CREATE TABLE IF NOT EXISTS `reading_progress` (`id` TEXT NOT NULL, `chapterId` INTEGER, `localComicId` INTEGER, `seriesId` INTEGER, `volumeId` INTEGER, `libraryId` INTEGER, `pageNum` INTEGER NOT NULL, `totalPages` INTEGER NOT NULL, `locator` TEXT, `updatedAtEpochMs` INTEGER NOT NULL, `isDirty` INTEGER NOT NULL, `isCompleted` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
            sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_progress_chapterId` ON `reading_progress` (`chapterId`)")
            sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_progress_localComicId` ON `reading_progress` (`localComicId`)")
            sqlite.execSQL(
                "CREATE TABLE IF NOT EXISTS `offline_page_cache` (`chapterId` INTEGER NOT NULL, `pageNumber` INTEGER NOT NULL, `seriesId` INTEGER NOT NULL, `volumeId` INTEGER NOT NULL, `filePath` TEXT NOT NULL, `sizeBytes` INTEGER NOT NULL, `lastAccessedAtEpochMs` INTEGER NOT NULL, `isPinned` INTEGER NOT NULL, PRIMARY KEY(`chapterId`, `pageNumber`))",
            )
            sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_offline_page_cache_seriesId` ON `offline_page_cache` (`seriesId`)")
            sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_offline_page_cache_volumeId` ON `offline_page_cache` (`volumeId`)")
            sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_offline_page_cache_lastAccessedAtEpochMs` ON `offline_page_cache` (`lastAccessedAtEpochMs`)")
            sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_offline_page_cache_isPinned` ON `offline_page_cache` (`isPinned`)")
            sqlite.execSQL(
                "CREATE TABLE IF NOT EXISTS `offline_chapter_archive` (`chapterId` INTEGER NOT NULL, `seriesId` INTEGER NOT NULL, `volumeId` INTEGER NOT NULL, `filePath` TEXT NOT NULL, `sizeBytes` INTEGER NOT NULL, `pageCount` INTEGER NOT NULL, `lastAccessedAtEpochMs` INTEGER NOT NULL, `isPinned` INTEGER NOT NULL, PRIMARY KEY(`chapterId`))",
            )
            sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_offline_chapter_archive_seriesId` ON `offline_chapter_archive` (`seriesId`)")
            sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_offline_chapter_archive_volumeId` ON `offline_chapter_archive` (`volumeId`)")
            sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_offline_chapter_archive_lastAccessedAtEpochMs` ON `offline_chapter_archive` (`lastAccessedAtEpochMs`)")
            sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_offline_chapter_archive_isPinned` ON `offline_chapter_archive` (`isPinned`)")
            sqlite.execSQL(
                "CREATE TABLE IF NOT EXISTS `chapter_downloads` (`chapterId` INTEGER NOT NULL, `seriesId` INTEGER NOT NULL, `volumeId` INTEGER NOT NULL, `seriesName` TEXT NOT NULL, `chapterTitle` TEXT NOT NULL, `statusValue` TEXT NOT NULL, `totalPages` INTEGER NOT NULL, `downloadedPages` INTEGER NOT NULL, `updatedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`chapterId`))",
            )
            sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_chapter_downloads_seriesId` ON `chapter_downloads` (`seriesId`)")
            sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_chapter_downloads_volumeId` ON `chapter_downloads` (`volumeId`)")
            sqlite.execSQL(
                "CREATE TABLE IF NOT EXISTS `local_comics` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `uri` TEXT NOT NULL, `title` TEXT NOT NULL, `pageCount` INTEGER NOT NULL, `coverCachePath` TEXT, `lastOpenedAtEpochMs` INTEGER NOT NULL, `createdAtEpochMs` INTEGER NOT NULL)",
            )
            sqlite.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_local_comics_uri` ON `local_comics` (`uri`)")
            sqlite.execSQL("INSERT INTO `libraries` (`id`, `name`, `typeValue`) VALUES (1, 'Manga', 0)")
            sqlite.version = 2
        }

        val migratedDb = Room.databaseBuilder(context, RuneReaderDatabase::class.java, dbName)
            .addMigrations(
                RuneReaderDatabase.MIGRATION_1_2,
                RuneReaderDatabase.MIGRATION_2_3,
                RuneReaderDatabase.MIGRATION_3_4,
                RuneReaderDatabase.MIGRATION_4_5,
                RuneReaderDatabase.MIGRATION_5_6,
                RuneReaderDatabase.MIGRATION_6_7,
                RuneReaderDatabase.MIGRATION_7_8,
            )
            .allowMainThreadQueries()
            .build()
        try {
            val s = DEFAULT_LEGACY_SERVER_ID
            // Room verifies full schema integrity on first query
            assertEquals(listOf(LibraryEntity(s, 1, "Manga", 0)), migratedDb.libraryDao().getAll(s))
            val override = SeriesReaderOverrideEntity(
                id = SeriesReaderOverrideEntity.kavitaKey(s, 77),
                serverId = s,
                seriesId = 77,
                readerModeValue = "RTL",
                updatedAtEpochMs = 42L,
            )
            migratedDb.seriesReaderOverrideDao().upsert(override)
            assertEquals(override, migratedDb.seriesReaderOverrideDao().getBySeriesId(s, 77))
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun `coreDatabaseModule provides RuneReaderDatabase and all DAOs via Koin`() {
        val koinApp = startKoin {
            androidContext(context)
            modules(coreDatabaseModule)
        }
        val koin = koinApp.koin
        val providedDb = koin.get<RuneReaderDatabase>()
        assertNotNull(providedDb)
        assertNotNull(koin.get<dev.vikingsen.runereader.core.database.dao.LibraryDao>())
        assertNotNull(koin.get<dev.vikingsen.runereader.core.database.dao.SeriesDao>())
        assertNotNull(koin.get<dev.vikingsen.runereader.core.database.dao.VolumeDao>())
        assertNotNull(koin.get<dev.vikingsen.runereader.core.database.dao.ChapterDao>())
        assertNotNull(koin.get<dev.vikingsen.runereader.core.database.dao.ReadingProgressDao>())
        assertNotNull(koin.get<dev.vikingsen.runereader.core.database.dao.OfflineCacheDao>())
        assertNotNull(koin.get<dev.vikingsen.runereader.core.database.dao.LocalComicDao>())
        assertNotNull(koin.get<dev.vikingsen.runereader.core.database.dao.SeriesReaderOverrideDao>())
        assertNotNull(koin.get<dev.vikingsen.runereader.core.database.dao.HomeShelfDao>())
        providedDb.close()
    }

    private suspend fun loadPaging(
        libraryId: Int? = null,
        query: String = "",
        sortField: SeriesSortField = SeriesSortField.SORT_NAME,
        ascending: Boolean = true,
        readFilter: ReadStatusFilter = ReadStatusFilter.ALL,
    ): List<SeriesEntity> {
        val pagingSource = db.seriesDao().pagingSource(
            serverId = DEFAULT_LEGACY_SERVER_ID,
            libraryId = libraryId,
            query = query,
            sortField = sortField,
            ascending = ascending,
            readFilter = readFilter,
        )
        val result = pagingSource.load(
            PagingSource.LoadParams.Refresh(
                key = null,
                loadSize = 50,
                placeholdersEnabled = false,
            ),
        )
        return (result as PagingSource.LoadResult.Page).data
    }

    private fun sampleSeries(
        id: Int,
        libraryId: Int,
        name: String,
        sortName: String? = name,
        pages: Int = 100,
        pagesRead: Int = 0,
        lastModifiedEpochMs: Long = 1000L,
        sortIndex: Int = 0,
    ) = SeriesEntity(
        id = id,
        libraryId = libraryId,
        libraryName = "Library $libraryId",
        name = name,
        localizedName = null,
        sortName = sortName,
        summary = "Summary for $name",
        formatValue = 1,
        pages = pages,
        pagesRead = pagesRead,
        minNumber = 1f,
        maxNumber = 10f,
        publicationStatus = 0,
        genresJson = "[]",
        tagsJson = "[]",
        writersJson = "[]",
        isWantToRead = false,
        lastModifiedEpochMs = lastModifiedEpochMs,
        sortIndex = sortIndex,
    )

    private fun sampleVolume(id: Int, seriesId: Int, number: Int) = VolumeEntity(
        id = id,
        seriesId = seriesId,
        number = number,
        minNumber = number.toFloat(),
        maxNumber = number.toFloat(),
        name = "Volume $number",
        pages = 50,
        pagesRead = 0,
    )

    private fun sampleChapter(id: Int, volumeId: Int, seriesId: Int) = ChapterEntity(
        id = id,
        volumeId = volumeId,
        seriesId = seriesId,
        number = "1",
        minNumber = 1f,
        maxNumber = 1f,
        range = "1",
        title = "Chapter 1",
        pages = 25,
        pagesRead = 0,
        isSpecial = false,
        fileCount = 1,
        lastReadingProgressUtcEpochMs = 0L,
    )
}
