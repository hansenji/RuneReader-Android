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
import dev.vikingsen.runereader.core.database.dao.LibraryDao
import dev.vikingsen.runereader.core.database.dao.LocalComicDao
import dev.vikingsen.runereader.core.database.dao.OfflineCacheDao
import dev.vikingsen.runereader.core.database.dao.ReadingProgressDao
import dev.vikingsen.runereader.core.database.dao.SeriesDao
import dev.vikingsen.runereader.core.database.dao.SeriesReaderOverrideDao
import dev.vikingsen.runereader.core.database.dao.VolumeDao
import dev.vikingsen.runereader.core.database.entity.ChapterDownloadEntity
import dev.vikingsen.runereader.core.database.entity.ChapterEntity
import dev.vikingsen.runereader.core.database.entity.LibraryEntity
import dev.vikingsen.runereader.core.database.entity.LocalComicEntity
import dev.vikingsen.runereader.core.database.entity.OfflineChapterArchiveEntity
import dev.vikingsen.runereader.core.database.entity.OfflinePageCacheEntity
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
    ],
    version = 3,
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

    suspend fun clearKavitaUserData() {
        useWriterConnection { transactor ->
            transactor.immediateTransaction {
                readingProgressDao().deleteAllKavitaProgress()
                seriesReaderOverrideDao().deleteAllKavitaOverrides()
                offlineCacheDao().deleteAllChapterDownloads()
                offlineCacheDao().deleteAllChapterArchives()
                offlineCacheDao().deleteAllPages()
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
    }
}

@Suppress("KotlinNoActualForExpect", "NO_ACTUAL_FOR_EXPECT")
expect object RuneReaderDatabaseConstructor : RoomDatabaseConstructor<RuneReaderDatabase> {
    override fun initialize(): RuneReaderDatabase
}
