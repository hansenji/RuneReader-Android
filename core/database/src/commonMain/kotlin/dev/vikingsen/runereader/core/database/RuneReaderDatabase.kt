package dev.vikingsen.runereader.core.database

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.immediateTransaction
import androidx.room.migration.Migration
import androidx.room.useWriterConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import dev.vikingsen.runereader.core.database.dao.ChapterDao
import dev.vikingsen.runereader.core.database.dao.DictionaryDao
import dev.vikingsen.runereader.core.database.dao.HomeShelfDao
import dev.vikingsen.runereader.core.database.dao.LibraryDao
import dev.vikingsen.runereader.core.database.dao.LocalComicDao
import dev.vikingsen.runereader.core.database.dao.OfflineCacheDao
import dev.vikingsen.runereader.core.database.dao.ReadingProgressDao
import dev.vikingsen.runereader.core.database.dao.SeriesDao
import dev.vikingsen.runereader.core.database.dao.SeriesReaderOverrideDao
import dev.vikingsen.runereader.core.database.dao.VolumeDao
import dev.vikingsen.runereader.core.database.entity.ChapterDownloadEntity
import dev.vikingsen.runereader.core.database.entity.ChapterEntity
import dev.vikingsen.runereader.core.database.entity.CollectionEntity
import dev.vikingsen.runereader.core.database.entity.CollectionSeriesEntity
import dev.vikingsen.runereader.core.database.entity.HomeShelfSeriesEntity
import dev.vikingsen.runereader.core.database.entity.InstalledDictionaryEntity
import dev.vikingsen.runereader.core.database.entity.LibraryEntity
import dev.vikingsen.runereader.core.database.entity.LocalComicEntity
import dev.vikingsen.runereader.core.database.entity.OfflineChapterArchiveEntity
import dev.vikingsen.runereader.core.database.entity.OfflinePageCacheEntity
import dev.vikingsen.runereader.core.database.entity.ReadingListEntity
import dev.vikingsen.runereader.core.database.entity.ReadingListItemEntity
import dev.vikingsen.runereader.core.database.entity.ReadingProgressEntity
import dev.vikingsen.runereader.core.database.entity.SeriesEntity
import dev.vikingsen.runereader.core.database.entity.SeriesReaderOverrideEntity
import dev.vikingsen.runereader.core.database.entity.VolumeEntity

@Database(
    entities = [
        LibraryEntity::class,
        SeriesEntity::class,
        VolumeEntity::class,
        ChapterEntity::class,
        ReadingProgressEntity::class,
        OfflinePageCacheEntity::class,
        OfflineChapterArchiveEntity::class,
        ChapterDownloadEntity::class,
        LocalComicEntity::class,
        SeriesReaderOverrideEntity::class,
        HomeShelfSeriesEntity::class,
        CollectionEntity::class,
        ReadingListEntity::class,
        CollectionSeriesEntity::class,
        ReadingListItemEntity::class,
        InstalledDictionaryEntity::class,
    ],
    version = 8,
    exportSchema = true,
)
@ConstructedBy(RuneReaderDatabaseConstructor::class)
abstract class RuneReaderDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao
    abstract fun seriesDao(): SeriesDao
    abstract fun volumeDao(): VolumeDao
    abstract fun chapterDao(): ChapterDao
    abstract fun readingProgressDao(): ReadingProgressDao
    abstract fun offlineCacheDao(): OfflineCacheDao
    abstract fun localComicDao(): LocalComicDao
    abstract fun seriesReaderOverrideDao(): SeriesReaderOverrideDao
    abstract fun homeShelfDao(): HomeShelfDao
    abstract fun dictionaryDao(): DictionaryDao

    suspend fun clearServerData(serverId: String) {
        useWriterConnection { transactor ->
            transactor.immediateTransaction {
                readingProgressDao().deleteByServerId(serverId)
                seriesReaderOverrideDao().deleteByServerId(serverId)
                offlineCacheDao().deleteChapterDownloadsByServerId(serverId)
                offlineCacheDao().deleteChapterArchivesByServerId(serverId)
                offlineCacheDao().deletePagesByServerId(serverId)
                homeShelfDao().deleteShelvesByServerId(serverId)
                homeShelfDao().deleteCollectionSeriesByServerId(serverId)
                homeShelfDao().deleteReadingListItemsByServerId(serverId)
                homeShelfDao().deleteCollectionsByServerId(serverId)
                homeShelfDao().deleteReadingListsByServerId(serverId)
                chapterDao().deleteByServerId(serverId)
                volumeDao().deleteByServerId(serverId)
                seriesDao().deleteByServerId(serverId)
                libraryDao().deleteByServerId(serverId)
            }
        }
    }

    suspend fun clearKavitaUserData() {
        useWriterConnection { transactor ->
            transactor.immediateTransaction {
                readingProgressDao().deleteAllKavitaProgress()
                seriesReaderOverrideDao().deleteAllKavitaOverrides()
                offlineCacheDao().deleteAllChapterDownloads()
                offlineCacheDao().deleteAllChapterArchives()
                offlineCacheDao().deleteAllPages()
                homeShelfDao().deleteAllShelves()
                homeShelfDao().deleteAllCollectionSeries()
                homeShelfDao().deleteAllReadingListItems()
                homeShelfDao().deleteAllCollections()
                homeShelfDao().deleteAllReadingLists()
                chapterDao().deleteAll()
                volumeDao().deleteAll()
                seriesDao().deleteAll()
                libraryDao().deleteAll()
            }
        }
    }

    companion object {
        const val DATABASE_NAME = "runereader_db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `offline_chapter_archive` (
                        `chapterId` INTEGER NOT NULL,
                        `seriesId` INTEGER NOT NULL,
                        `volumeId` INTEGER NOT NULL,
                        `filePath` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `pageCount` INTEGER NOT NULL,
                        `lastAccessedAtEpochMs` INTEGER NOT NULL,
                        `isPinned` INTEGER NOT NULL,
                        PRIMARY KEY(`chapterId`)
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_offline_chapter_archive_seriesId` " +
                        "ON `offline_chapter_archive` (`seriesId`)",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_offline_chapter_archive_volumeId` " +
                        "ON `offline_chapter_archive` (`volumeId`)",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_offline_chapter_archive_lastAccessedAtEpochMs` " +
                        "ON `offline_chapter_archive` (`lastAccessedAtEpochMs`)",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_offline_chapter_archive_isPinned` " +
                        "ON `offline_chapter_archive` (`isPinned`)",
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `series_reader_override` (
                        `id` TEXT NOT NULL,
                        `seriesId` INTEGER,
                        `localComicId` INTEGER,
                        `readerModeValue` TEXT,
                        `fitModeValue` TEXT,
                        `doublePageModeValue` TEXT,
                        `coverOffsetEnabled` INTEGER,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_series_reader_override_seriesId` " +
                        "ON `series_reader_override` (`seriesId`)",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_series_reader_override_localComicId` " +
                        "ON `series_reader_override` (`localComicId`)",
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `home_shelf_series` (
                        `shelfType` TEXT NOT NULL,
                        `seriesId` INTEGER NOT NULL,
                        `position` INTEGER NOT NULL,
                        PRIMARY KEY(`shelfType`, `seriesId`),
                        FOREIGN KEY(`seriesId`) REFERENCES `series`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_home_shelf_series_seriesId` " +
                        "ON `home_shelf_series` (`seriesId`)",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_home_shelf_series_shelfType_position` " +
                        "ON `home_shelf_series` (`shelfType`, `position`)",
                )
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `collections` (
                        `id` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `summary` TEXT,
                        `seriesCount` INTEGER NOT NULL,
                        `promoted` INTEGER NOT NULL,
                        `sortIndex` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reading_lists` (
                        `id` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `summary` TEXT,
                        `itemCount` INTEGER NOT NULL,
                        `promoted` INTEGER NOT NULL,
                        `sortIndex` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `collection_series` (
                        `collectionId` INTEGER NOT NULL,
                        `seriesId` INTEGER NOT NULL,
                        `position` INTEGER NOT NULL,
                        PRIMARY KEY(`collectionId`, `seriesId`),
                        FOREIGN KEY(`seriesId`) REFERENCES `series`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_collection_series_seriesId` " +
                        "ON `collection_series` (`seriesId`)",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_collection_series_collectionId_position` " +
                        "ON `collection_series` (`collectionId`, `position`)",
                )
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reading_list_items` (
                        `id` INTEGER NOT NULL,
                        `readingListId` INTEGER NOT NULL,
                        `seriesId` INTEGER NOT NULL,
                        `seriesName` TEXT NOT NULL,
                        `volumeId` INTEGER NOT NULL,
                        `volumeNumber` TEXT,
                        `chapterId` INTEGER NOT NULL,
                        `chapterNumber` TEXT,
                        `title` TEXT,
                        `sortOrder` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_reading_list_items_readingListId_sortOrder` " +
                        "ON `reading_list_items` (`readingListId`, `sortOrder`)",
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(connection: SQLiteConnection) {
                // 1. libraries
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `libraries_new` (
                        `serverId` TEXT NOT NULL,
                        `id` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `typeValue` INTEGER NOT NULL,
                        PRIMARY KEY(`serverId`, `id`)
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "INSERT INTO `libraries_new` (`serverId`, `id`, `name`, `typeValue`) " +
                        "SELECT 'default', `id`, `name`, `typeValue` FROM `libraries`",
                )
                connection.execSQL("DROP TABLE `libraries`")
                connection.execSQL("ALTER TABLE `libraries_new` RENAME TO `libraries`")

                // 2. Stage FK-dependent children of `series` before recreating `series`
                connection.execSQL(
                    """
                    CREATE TABLE `volumes_tmp` (
                        `serverId` TEXT NOT NULL,
                        `id` INTEGER NOT NULL,
                        `seriesId` INTEGER NOT NULL,
                        `number` INTEGER NOT NULL,
                        `minNumber` REAL NOT NULL,
                        `maxNumber` REAL NOT NULL,
                        `name` TEXT NOT NULL,
                        `pages` INTEGER NOT NULL,
                        `pagesRead` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "INSERT INTO `volumes_tmp` SELECT 'default', `id`, `seriesId`, `number`, `minNumber`, `maxNumber`, `name`, `pages`, `pagesRead` FROM `volumes`",
                )
                connection.execSQL("DROP TABLE `volumes`")

                connection.execSQL(
                    """
                    CREATE TABLE `home_shelf_series_tmp` (
                        `serverId` TEXT NOT NULL,
                        `shelfType` TEXT NOT NULL,
                        `seriesId` INTEGER NOT NULL,
                        `position` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "INSERT INTO `home_shelf_series_tmp` SELECT 'default', `shelfType`, `seriesId`, `position` FROM `home_shelf_series`",
                )
                connection.execSQL("DROP TABLE `home_shelf_series`")

                connection.execSQL(
                    """
                    CREATE TABLE `collection_series_tmp` (
                        `serverId` TEXT NOT NULL,
                        `collectionId` INTEGER NOT NULL,
                        `seriesId` INTEGER NOT NULL,
                        `position` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "INSERT INTO `collection_series_tmp` SELECT 'default', `collectionId`, `seriesId`, `position` FROM `collection_series`",
                )
                connection.execSQL("DROP TABLE `collection_series`")

                // 3. series
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `series_new` (
                        `serverId` TEXT NOT NULL,
                        `id` INTEGER NOT NULL,
                        `libraryId` INTEGER NOT NULL,
                        `libraryName` TEXT,
                        `name` TEXT NOT NULL,
                        `localizedName` TEXT,
                        `sortName` TEXT,
                        `summary` TEXT,
                        `formatValue` INTEGER NOT NULL,
                        `pages` INTEGER NOT NULL,
                        `pagesRead` INTEGER NOT NULL,
                        `minNumber` REAL NOT NULL,
                        `maxNumber` REAL NOT NULL,
                        `publicationStatus` INTEGER NOT NULL,
                        `genresJson` TEXT NOT NULL,
                        `tagsJson` TEXT NOT NULL,
                        `writersJson` TEXT NOT NULL,
                        `isWantToRead` INTEGER NOT NULL,
                        `lastModifiedEpochMs` INTEGER NOT NULL,
                        `sortIndex` INTEGER NOT NULL,
                        PRIMARY KEY(`serverId`, `id`)
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "INSERT INTO `series_new` (`serverId`, `id`, `libraryId`, `libraryName`, `name`, `localizedName`, `sortName`, `summary`, `formatValue`, `pages`, `pagesRead`, `minNumber`, `maxNumber`, `publicationStatus`, `genresJson`, `tagsJson`, `writersJson`, `isWantToRead`, `lastModifiedEpochMs`, `sortIndex`) " +
                        "SELECT 'default', `id`, `libraryId`, `libraryName`, `name`, `localizedName`, `sortName`, `summary`, `formatValue`, `pages`, `pagesRead`, `minNumber`, `maxNumber`, `publicationStatus`, `genresJson`, `tagsJson`, `writersJson`, `isWantToRead`, `lastModifiedEpochMs`, `sortIndex` FROM `series`",
                )
                connection.execSQL("DROP TABLE `series`")
                connection.execSQL("ALTER TABLE `series_new` RENAME TO `series`")
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_series_serverId_libraryId` ON `series` (`serverId`, `libraryId`)",
                )

                // 4. Recreate FK children of `series`
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `volumes` (
                        `serverId` TEXT NOT NULL,
                        `id` INTEGER NOT NULL,
                        `seriesId` INTEGER NOT NULL,
                        `number` INTEGER NOT NULL,
                        `minNumber` REAL NOT NULL,
                        `maxNumber` REAL NOT NULL,
                        `name` TEXT NOT NULL,
                        `pages` INTEGER NOT NULL,
                        `pagesRead` INTEGER NOT NULL,
                        PRIMARY KEY(`serverId`, `id`),
                        FOREIGN KEY(`serverId`, `seriesId`) REFERENCES `series`(`serverId`, `id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                connection.execSQL("INSERT INTO `volumes` SELECT * FROM `volumes_tmp`")
                connection.execSQL("DROP TABLE `volumes_tmp`")
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_volumes_serverId_seriesId` ON `volumes` (`serverId`, `seriesId`)",
                )

                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `home_shelf_series` (
                        `serverId` TEXT NOT NULL,
                        `shelfType` TEXT NOT NULL,
                        `seriesId` INTEGER NOT NULL,
                        `position` INTEGER NOT NULL,
                        PRIMARY KEY(`serverId`, `shelfType`, `seriesId`),
                        FOREIGN KEY(`serverId`, `seriesId`) REFERENCES `series`(`serverId`, `id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                connection.execSQL("INSERT INTO `home_shelf_series` SELECT * FROM `home_shelf_series_tmp`")
                connection.execSQL("DROP TABLE `home_shelf_series_tmp`")
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_home_shelf_series_serverId_seriesId` ON `home_shelf_series` (`serverId`, `seriesId`)",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_home_shelf_series_serverId_shelfType_position` ON `home_shelf_series` (`serverId`, `shelfType`, `position`)",
                )

                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `collection_series` (
                        `serverId` TEXT NOT NULL,
                        `collectionId` INTEGER NOT NULL,
                        `seriesId` INTEGER NOT NULL,
                        `position` INTEGER NOT NULL,
                        PRIMARY KEY(`serverId`, `collectionId`, `seriesId`),
                        FOREIGN KEY(`serverId`, `seriesId`) REFERENCES `series`(`serverId`, `id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                connection.execSQL("INSERT INTO `collection_series` SELECT * FROM `collection_series_tmp`")
                connection.execSQL("DROP TABLE `collection_series_tmp`")
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_collection_series_serverId_seriesId` ON `collection_series` (`serverId`, `seriesId`)",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_collection_series_serverId_collectionId_position` ON `collection_series` (`serverId`, `collectionId`, `position`)",
                )

                // 5. chapters
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `chapters_new` (
                        `serverId` TEXT NOT NULL,
                        `id` INTEGER NOT NULL,
                        `volumeId` INTEGER NOT NULL,
                        `seriesId` INTEGER NOT NULL,
                        `number` TEXT NOT NULL,
                        `minNumber` REAL NOT NULL,
                        `maxNumber` REAL NOT NULL,
                        `range` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `pages` INTEGER NOT NULL,
                        `pagesRead` INTEGER NOT NULL,
                        `isSpecial` INTEGER NOT NULL,
                        `fileCount` INTEGER NOT NULL,
                        `lastReadingProgressUtcEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`serverId`, `id`)
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "INSERT INTO `chapters_new` (`serverId`, `id`, `volumeId`, `seriesId`, `number`, `minNumber`, `maxNumber`, `range`, `title`, `pages`, `pagesRead`, `isSpecial`, `fileCount`, `lastReadingProgressUtcEpochMs`) " +
                        "SELECT 'default', `id`, `volumeId`, `seriesId`, `number`, `minNumber`, `maxNumber`, `range`, `title`, `pages`, `pagesRead`, `isSpecial`, `fileCount`, `lastReadingProgressUtcEpochMs` FROM `chapters`",
                )
                connection.execSQL("DROP TABLE `chapters`")
                connection.execSQL("ALTER TABLE `chapters_new` RENAME TO `chapters`")
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_chapters_serverId_volumeId` ON `chapters` (`serverId`, `volumeId`)",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_chapters_serverId_seriesId` ON `chapters` (`serverId`, `seriesId`)",
                )

                // 6. collections
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `collections_new` (
                        `serverId` TEXT NOT NULL,
                        `id` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `summary` TEXT,
                        `seriesCount` INTEGER NOT NULL,
                        `promoted` INTEGER NOT NULL,
                        `sortIndex` INTEGER NOT NULL,
                        PRIMARY KEY(`serverId`, `id`)
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "INSERT INTO `collections_new` (`serverId`, `id`, `title`, `summary`, `seriesCount`, `promoted`, `sortIndex`) " +
                        "SELECT 'default', `id`, `title`, `summary`, `seriesCount`, `promoted`, `sortIndex` FROM `collections`",
                )
                connection.execSQL("DROP TABLE `collections`")
                connection.execSQL("ALTER TABLE `collections_new` RENAME TO `collections`")

                // 7. reading_lists
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reading_lists_new` (
                        `serverId` TEXT NOT NULL,
                        `id` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `summary` TEXT,
                        `itemCount` INTEGER NOT NULL,
                        `promoted` INTEGER NOT NULL,
                        `sortIndex` INTEGER NOT NULL,
                        PRIMARY KEY(`serverId`, `id`)
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "INSERT INTO `reading_lists_new` (`serverId`, `id`, `title`, `summary`, `itemCount`, `promoted`, `sortIndex`) " +
                        "SELECT 'default', `id`, `title`, `summary`, `itemCount`, `promoted`, `sortIndex` FROM `reading_lists`",
                )
                connection.execSQL("DROP TABLE `reading_lists`")
                connection.execSQL("ALTER TABLE `reading_lists_new` RENAME TO `reading_lists`")

                // 8. reading_list_items
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reading_list_items_new` (
                        `serverId` TEXT NOT NULL,
                        `id` INTEGER NOT NULL,
                        `readingListId` INTEGER NOT NULL,
                        `seriesId` INTEGER NOT NULL,
                        `seriesName` TEXT NOT NULL,
                        `volumeId` INTEGER NOT NULL,
                        `volumeNumber` TEXT,
                        `chapterId` INTEGER NOT NULL,
                        `chapterNumber` TEXT,
                        `title` TEXT,
                        `sortOrder` INTEGER NOT NULL,
                        PRIMARY KEY(`serverId`, `id`)
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "INSERT INTO `reading_list_items_new` (`serverId`, `id`, `readingListId`, `seriesId`, `seriesName`, `volumeId`, `volumeNumber`, `chapterId`, `chapterNumber`, `title`, `sortOrder`) " +
                        "SELECT 'default', `id`, `readingListId`, `seriesId`, `seriesName`, `volumeId`, `volumeNumber`, `chapterId`, `chapterNumber`, `title`, `sortOrder` FROM `reading_list_items`",
                )
                connection.execSQL("DROP TABLE `reading_list_items`")
                connection.execSQL("ALTER TABLE `reading_list_items_new` RENAME TO `reading_list_items`")
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_reading_list_items_serverId_readingListId_sortOrder` " +
                        "ON `reading_list_items` (`serverId`, `readingListId`, `sortOrder`)",
                )

                // 9. offline_page_cache
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `offline_page_cache_new` (
                        `serverId` TEXT NOT NULL,
                        `chapterId` INTEGER NOT NULL,
                        `pageNumber` INTEGER NOT NULL,
                        `seriesId` INTEGER NOT NULL,
                        `volumeId` INTEGER NOT NULL,
                        `filePath` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `lastAccessedAtEpochMs` INTEGER NOT NULL,
                        `isPinned` INTEGER NOT NULL,
                        PRIMARY KEY(`serverId`, `chapterId`, `pageNumber`)
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "INSERT INTO `offline_page_cache_new` (`serverId`, `chapterId`, `pageNumber`, `seriesId`, `volumeId`, `filePath`, `sizeBytes`, `lastAccessedAtEpochMs`, `isPinned`) " +
                        "SELECT 'default', `chapterId`, `pageNumber`, `seriesId`, `volumeId`, `filePath`, `sizeBytes`, `lastAccessedAtEpochMs`, `isPinned` FROM `offline_page_cache`",
                )
                connection.execSQL("DROP TABLE `offline_page_cache`")
                connection.execSQL("ALTER TABLE `offline_page_cache_new` RENAME TO `offline_page_cache`")
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_offline_page_cache_serverId_seriesId` ON `offline_page_cache` (`serverId`, `seriesId`)",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_offline_page_cache_serverId_volumeId` ON `offline_page_cache` (`serverId`, `volumeId`)",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_offline_page_cache_lastAccessedAtEpochMs` ON `offline_page_cache` (`lastAccessedAtEpochMs`)",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_offline_page_cache_isPinned` ON `offline_page_cache` (`isPinned`)",
                )

                // 10. offline_chapter_archive
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `offline_chapter_archive_new` (
                        `serverId` TEXT NOT NULL,
                        `chapterId` INTEGER NOT NULL,
                        `seriesId` INTEGER NOT NULL,
                        `volumeId` INTEGER NOT NULL,
                        `filePath` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `pageCount` INTEGER NOT NULL,
                        `lastAccessedAtEpochMs` INTEGER NOT NULL,
                        `isPinned` INTEGER NOT NULL,
                        PRIMARY KEY(`serverId`, `chapterId`)
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "INSERT INTO `offline_chapter_archive_new` (`serverId`, `chapterId`, `seriesId`, `volumeId`, `filePath`, `sizeBytes`, `pageCount`, `lastAccessedAtEpochMs`, `isPinned`) " +
                        "SELECT 'default', `chapterId`, `seriesId`, `volumeId`, `filePath`, `sizeBytes`, `pageCount`, `lastAccessedAtEpochMs`, `isPinned` FROM `offline_chapter_archive`",
                )
                connection.execSQL("DROP TABLE `offline_chapter_archive`")
                connection.execSQL("ALTER TABLE `offline_chapter_archive_new` RENAME TO `offline_chapter_archive`")
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_offline_chapter_archive_serverId_seriesId` ON `offline_chapter_archive` (`serverId`, `seriesId`)",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_offline_chapter_archive_serverId_volumeId` ON `offline_chapter_archive` (`serverId`, `volumeId`)",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_offline_chapter_archive_lastAccessedAtEpochMs` ON `offline_chapter_archive` (`lastAccessedAtEpochMs`)",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_offline_chapter_archive_isPinned` ON `offline_chapter_archive` (`isPinned`)",
                )

                // 11. chapter_downloads
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `chapter_downloads_new` (
                        `serverId` TEXT NOT NULL,
                        `chapterId` INTEGER NOT NULL,
                        `seriesId` INTEGER NOT NULL,
                        `volumeId` INTEGER NOT NULL,
                        `seriesName` TEXT NOT NULL,
                        `chapterTitle` TEXT NOT NULL,
                        `statusValue` TEXT NOT NULL,
                        `totalPages` INTEGER NOT NULL,
                        `downloadedPages` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`serverId`, `chapterId`)
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "INSERT INTO `chapter_downloads_new` (`serverId`, `chapterId`, `seriesId`, `volumeId`, `seriesName`, `chapterTitle`, `statusValue`, `totalPages`, `downloadedPages`, `updatedAtEpochMs`) " +
                        "SELECT 'default', `chapterId`, `seriesId`, `volumeId`, `seriesName`, `chapterTitle`, `statusValue`, `totalPages`, `downloadedPages`, `updatedAtEpochMs` FROM `chapter_downloads`",
                )
                connection.execSQL("DROP TABLE `chapter_downloads`")
                connection.execSQL("ALTER TABLE `chapter_downloads_new` RENAME TO `chapter_downloads`")
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_chapter_downloads_serverId_seriesId` ON `chapter_downloads` (`serverId`, `seriesId`)",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_chapter_downloads_serverId_volumeId` ON `chapter_downloads` (`serverId`, `volumeId`)",
                )

                // 12. reading_progress (mixed Kavita + local)
                connection.execSQL("ALTER TABLE `reading_progress` ADD COLUMN `serverId` TEXT")
                connection.execSQL(
                    "UPDATE `reading_progress` SET `serverId` = 'default', `id` = 'kavita_default_' || `chapterId` " +
                        "WHERE `localComicId` IS NULL AND `chapterId` IS NOT NULL",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_reading_progress_serverId_chapterId` ON `reading_progress` (`serverId`, `chapterId`)",
                )

                // 13. series_reader_override (mixed Kavita + local)
                connection.execSQL("ALTER TABLE `series_reader_override` ADD COLUMN `serverId` TEXT")
                connection.execSQL(
                    "UPDATE `series_reader_override` SET `serverId` = 'default', `id` = 'kavita_default_series_' || `seriesId` " +
                        "WHERE `localComicId` IS NULL AND `seriesId` IS NOT NULL",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_series_reader_override_serverId_seriesId` ON `series_reader_override` (`serverId`, `seriesId`)",
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE `local_comics` ADD COLUMN `kosyncHash` TEXT")
                connection.execSQL("ALTER TABLE `local_comics` ADD COLUMN `sourceOpdsCatalogId` TEXT")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `installed_dictionaries` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `languageCode` TEXT NOT NULL,
                        `targetLanguageCode` TEXT NOT NULL,
                        `wordCount` INTEGER NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `isEnabled` INTEGER NOT NULL,
                        `priority` INTEGER NOT NULL,
                        `sourceUrl` TEXT,
                        `directoryPath` TEXT NOT NULL,
                        `installedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_installed_dictionaries_languageCode` " +
                        "ON `installed_dictionaries` (`languageCode`)",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_installed_dictionaries_isEnabled_priority` " +
                        "ON `installed_dictionaries` (`isEnabled`, `priority`)",
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "ALTER TABLE `series_reader_override` ADD COLUMN `guidedViewModeValue` TEXT",
                )
            }
        }
    }
}

@Suppress("KotlinNoActualForExpect", "NO_ACTUAL_FOR_EXPECT")
expect object RuneReaderDatabaseConstructor : RoomDatabaseConstructor<RuneReaderDatabase> {
    override fun initialize(): RuneReaderDatabase
}
