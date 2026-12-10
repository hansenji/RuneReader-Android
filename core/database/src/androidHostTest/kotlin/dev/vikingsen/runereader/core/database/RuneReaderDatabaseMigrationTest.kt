package dev.vikingsen.runereader.core.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.vikingsen.runereader.core.database.entity.CollectionEntity
import dev.vikingsen.runereader.core.database.entity.CollectionSeriesEntity
import dev.vikingsen.runereader.core.database.entity.HomeShelfSeriesEntity
import dev.vikingsen.runereader.core.database.entity.OfflineChapterArchiveEntity
import dev.vikingsen.runereader.core.database.entity.ReadingListEntity
import dev.vikingsen.runereader.core.database.entity.ReadingListItemEntity
import dev.vikingsen.runereader.core.database.entity.SeriesReaderOverrideEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(OfflineRobolectricRunner::class)
@Config(sdk = [34])
class RuneReaderDatabaseMigrationTest {

    private lateinit var context: Context
    private val createdDatabases = mutableListOf<String>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        createdDatabases.forEach { context.deleteDatabase(it) }
        createdDatabases.clear()
    }

    @Test
    fun `exported schema snapshots exist for versions 1 through 4`() {
        for (version in 1..4) {
            val schema = loadSchemaJson(version)
            assertEquals(version, schema.getJSONObject("database").getInt("version"))
        }
    }

    @Test
    fun `migrate 1 to 2 to 3 preserves all v1 data and validates schema`() = runTest {
        val dbName = "migration_test_1_to_3.db"
        createDatabaseFromSchema(dbName, version = 1) { db ->
            db.execSQL("INSERT INTO libraries (id, name, typeValue) VALUES (1, 'Manga', 0)")
            db.execSQL(
                """
                INSERT INTO series (
                    id, libraryId, libraryName, name, localizedName, sortName, summary,
                    formatValue, pages, pagesRead, minNumber, maxNumber, publicationStatus,
                    genresJson, tagsJson, writersJson, isWantToRead, lastModifiedEpochMs, sortIndex
                ) VALUES (
                    10, 1, 'Manga', 'Berserk', NULL, 'berserk', 'Dark fantasy',
                    1, 200, 42, 1.0, 41.0, 0,
                    '["Action"]', '[]', '["Kentaro Miura"]', 1, 1700000000000, 0
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO volumes (id, seriesId, number, minNumber, maxNumber, name, pages, pagesRead)
                VALUES (100, 10, 1, 1.0, 1.0, 'Volume 1', 200, 42)
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO chapters (
                    id, volumeId, seriesId, number, minNumber, maxNumber, range, title,
                    pages, pagesRead, isSpecial, fileCount, lastReadingProgressUtcEpochMs
                ) VALUES (
                    1000, 100, 10, '1', 1.0, 1.0, '1', 'The Black Swordsman',
                    50, 12, 0, 1, 1700000000000
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO reading_progress (
                    id, chapterId, localComicId, seriesId, volumeId, libraryId,
                    pageNum, totalPages, locator, updatedAtEpochMs, isDirty, isCompleted
                ) VALUES (
                    'kavita:1000', 1000, NULL, 10, 100, 1,
                    12, 50, NULL, 1700000001000, 1, 0
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO offline_page_cache (
                    chapterId, pageNumber, seriesId, volumeId, filePath,
                    sizeBytes, lastAccessedAtEpochMs, isPinned
                ) VALUES (
                    1000, 0, 10, 100, '/cache/1000/0.jpg', 1024, 1700000002000, 1
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO chapter_downloads (
                    chapterId, seriesId, volumeId, seriesName, chapterTitle,
                    statusValue, totalPages, downloadedPages, updatedAtEpochMs
                ) VALUES (
                    1000, 10, 100, 'Berserk', 'The Black Swordsman',
                    'DOWNLOADED', 50, 50, 1700000003000
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO local_comics (
                    id, uri, title, pageCount, coverCachePath, lastOpenedAtEpochMs, createdAtEpochMs
                ) VALUES (
                    7, 'content://local/comic.cbz', 'Local Issue', 32, NULL, 1700000004000, 1700000000000
                )
                """.trimIndent(),
            )
        }

        val migratedDb = Room.databaseBuilder(context, RuneReaderDatabase::class.java, dbName)
            .addMigrations(
                RuneReaderDatabase.MIGRATION_1_2,
                RuneReaderDatabase.MIGRATION_2_3,
                RuneReaderDatabase.MIGRATION_3_4,
            )
            .allowMainThreadQueries()
            .build()

        try {
            // Existing v1 data must survive intact after 1 -> 2 -> 3 migration
            assertEquals("Manga", migratedDb.libraryDao().getAll().single().name)
            val series = migratedDb.seriesDao().getById(10)
            assertNotNull(series)
            assertEquals("Berserk", series?.name)
            assertEquals(42, series?.pagesRead)
            assertEquals(1, migratedDb.volumeDao().getBySeriesId(10).size)
            assertEquals("The Black Swordsman", migratedDb.chapterDao().getById(1000)?.title)
            assertEquals(12, migratedDb.readingProgressDao().getByChapterId(1000)?.pageNum)
            assertTrue(migratedDb.readingProgressDao().getByChapterId(1000)?.isDirty == true)
            assertNotNull(migratedDb.offlineCacheDao().getPage(1000, 0))
            assertNotNull(migratedDb.offlineCacheDao().getChapterDownload(1000))
            assertEquals("Local Issue", migratedDb.localComicDao().getById(7)?.title)

            // New v2 table (offline_chapter_archive) must be usable
            val archive = OfflineChapterArchiveEntity(
                chapterId = 1000,
                seriesId = 10,
                volumeId = 100,
                filePath = "/files/archives/1000.cbz",
                sizeBytes = 5_000_000L,
                pageCount = 50,
                lastAccessedAtEpochMs = 1700000005000L,
                isPinned = true,
            )
            migratedDb.offlineCacheDao().upsertChapterArchive(archive)
            assertEquals(archive, migratedDb.offlineCacheDao().getChapterArchive(1000))

            // New v3 table (series_reader_override) must be usable
            val override = SeriesReaderOverrideEntity(
                id = SeriesReaderOverrideEntity.kavitaKey(10),
                seriesId = 10,
                readerModeValue = "RTL",
                fitModeValue = "WIDTH",
                doublePageModeValue = "ALWAYS",
                coverOffsetEnabled = false,
                updatedAtEpochMs = 1700000006000L,
            )
            migratedDb.seriesReaderOverrideDao().upsert(override)
            assertEquals(override, migratedDb.seriesReaderOverrideDao().getBySeriesId(10))
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun `migrate 2 to 3 preserves v2 chapter archive data and validates schema`() = runTest {
        val dbName = "migration_test_2_to_3.db"
        createDatabaseFromSchema(dbName, version = 2) { db ->
            db.execSQL(
                """
                INSERT INTO offline_chapter_archive (
                    chapterId, seriesId, volumeId, filePath, sizeBytes,
                    pageCount, lastAccessedAtEpochMs, isPinned
                ) VALUES (
                    2000, 20, 200, '/files/archives/2000.cbz', 2048000, 24, 1700000005000, 1
                )
                """.trimIndent(),
            )
        }

        val migratedDb = Room.databaseBuilder(context, RuneReaderDatabase::class.java, dbName)
            .addMigrations(
                RuneReaderDatabase.MIGRATION_2_3,
                RuneReaderDatabase.MIGRATION_3_4,
            )
            .allowMainThreadQueries()
            .build()

        try {
            val archive = migratedDb.offlineCacheDao().getChapterArchive(2000)
            assertNotNull(archive)
            assertEquals("/files/archives/2000.cbz", archive?.filePath)
            assertEquals(24, archive?.pageCount)
            assertEquals(true, archive?.isPinned)

            val override = SeriesReaderOverrideEntity(
                id = SeriesReaderOverrideEntity.localKey(99L),
                localComicId = 99L,
                readerModeValue = "WEBTOON",
                updatedAtEpochMs = 1700000007000L,
            )
            migratedDb.seriesReaderOverrideDao().upsert(override)
            assertEquals(override, migratedDb.seriesReaderOverrideDao().getByLocalComicId(99L))
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun `migrate 3 to 4 preserves v3 data and enables home shelf tables`() = runTest {
        val dbName = "migration_test_3_to_4.db"
        createDatabaseFromSchema(dbName, version = 3) { db ->
            db.execSQL(
                """
                INSERT INTO series (
                    id, libraryId, libraryName, name, localizedName, sortName, summary,
                    formatValue, pages, pagesRead, minNumber, maxNumber, publicationStatus,
                    genresJson, tagsJson, writersJson, isWantToRead, lastModifiedEpochMs, sortIndex
                ) VALUES (
                    30, 1, 'Comics', 'Saga', NULL, 'saga', 'Space opera',
                    1, 150, 20, 1.0, 10.0, 0,
                    '["Sci-Fi"]', '[]', '["Brian K. Vaughan"]', 1, 1700000000000, 0
                )
                """.trimIndent(),
            )
        }

        val migratedDb = Room.databaseBuilder(context, RuneReaderDatabase::class.java, dbName)
            .addMigrations(RuneReaderDatabase.MIGRATION_3_4)
            .allowMainThreadQueries()
            .build()

        try {
            assertEquals("Saga", migratedDb.seriesDao().getById(30)?.name)

            migratedDb.homeShelfDao().replaceShelf(
                HomeShelfSeriesEntity.SHELF_ON_DECK,
                listOf(HomeShelfSeriesEntity(HomeShelfSeriesEntity.SHELF_ON_DECK, seriesId = 30, position = 0)),
            )
            migratedDb.homeShelfDao().replaceCollections(
                listOf(CollectionEntity(id = 1, title = "Sci-Fi", summary = null, seriesCount = 5, promoted = true, sortIndex = 0)),
            )
            migratedDb.homeShelfDao().replaceReadingLists(
                listOf(ReadingListEntity(id = 2, title = "Must Read", summary = null, itemCount = 3, promoted = false, sortIndex = 0)),
            )
            migratedDb.homeShelfDao().replaceCollectionSeries(
                collectionId = 1,
                entries = listOf(CollectionSeriesEntity(collectionId = 1, seriesId = 30, position = 0)),
            )
            migratedDb.homeShelfDao().replaceReadingListItems(
                readingListId = 2,
                items = listOf(
                    ReadingListItemEntity(
                        id = 100,
                        readingListId = 2,
                        seriesId = 30,
                        seriesName = "Saga",
                        volumeId = 1,
                        volumeNumber = "1",
                        chapterId = 10,
                        chapterNumber = "1",
                        title = "Issue 1",
                        sortOrder = 0,
                    ),
                ),
            )

            assertEquals(listOf(30), migratedDb.homeShelfDao().observeShelfSeries(HomeShelfSeriesEntity.SHELF_ON_DECK).first().map { it.id })
            assertEquals(listOf("Sci-Fi"), migratedDb.homeShelfDao().observeCollections().first().map { it.title })
            assertEquals(listOf("Must Read"), migratedDb.homeShelfDao().observeReadingLists().first().map { it.title })
            assertEquals(listOf(30), migratedDb.homeShelfDao().observeCollectionSeries(1).first().map { it.id })
            assertEquals(listOf(100), migratedDb.homeShelfDao().observeReadingListItems(2).first().map { it.id })
        } finally {
            migratedDb.close()
        }
    }

    private fun createDatabaseFromSchema(
        dbName: String,
        version: Int,
        seedData: (SQLiteDatabase) -> Unit,
    ) {
        context.deleteDatabase(dbName)
        createdDatabases.add(dbName)
        val schema = loadSchemaJson(version).getJSONObject("database")

        val helper = object : SQLiteOpenHelper(context, dbName, null, version) {
            override fun onCreate(db: SQLiteDatabase) {
                val entities = schema.getJSONArray("entities")
                for (i in 0 until entities.length()) {
                    val entity = entities.getJSONObject(i)
                    val tableName = entity.getString("tableName")
                    val createSql = entity.getString("createSql").replace("\${TABLE_NAME}", tableName)
                    db.execSQL(createSql)
                    val indices = entity.optJSONArray("indices")
                    if (indices != null) {
                        for (j in 0 until indices.length()) {
                            val indexSql = indices.getJSONObject(j)
                                .getString("createSql")
                                .replace("\${TABLE_NAME}", tableName)
                            db.execSQL(indexSql)
                        }
                    }
                }
                val setupQueries = schema.optJSONArray("setupQueries")
                if (setupQueries != null) {
                    for (i in 0 until setupQueries.length()) {
                        db.execSQL(setupQueries.getString(i))
                    }
                }
                seedData(db)
            }

            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }

        helper.writableDatabase.close()
        helper.close()
    }

    private fun loadSchemaJson(version: Int): JSONObject {
        val resourcePath = "dev.vikingsen.runereader.core.database.RuneReaderDatabase/$version.json"
        val stream = checkNotNull(javaClass.classLoader?.getResourceAsStream(resourcePath)) {
            "Missing exported Room schema file on test classpath: $resourcePath"
        }
        val content = stream.bufferedReader().use { it.readText() }
        return JSONObject(content)
    }
}
