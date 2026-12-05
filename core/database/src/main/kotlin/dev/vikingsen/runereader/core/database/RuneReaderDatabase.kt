package dev.vikingsen.runereader.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import dev.vikingsen.runereader.core.database.dao.ChapterDao
import dev.vikingsen.runereader.core.database.dao.LibraryDao
import dev.vikingsen.runereader.core.database.dao.LocalComicDao
import dev.vikingsen.runereader.core.database.dao.OfflineCacheDao
import dev.vikingsen.runereader.core.database.dao.ReadingProgressDao
import dev.vikingsen.runereader.core.database.dao.SeriesDao
import dev.vikingsen.runereader.core.database.dao.VolumeDao
import dev.vikingsen.runereader.core.database.entity.ChapterDownloadEntity
import dev.vikingsen.runereader.core.database.entity.ChapterEntity
import dev.vikingsen.runereader.core.database.entity.LibraryEntity
import dev.vikingsen.runereader.core.database.entity.LocalComicEntity
import dev.vikingsen.runereader.core.database.entity.OfflinePageCacheEntity
import dev.vikingsen.runereader.core.database.entity.ReadingProgressEntity
import dev.vikingsen.runereader.core.database.entity.SeriesEntity
import dev.vikingsen.runereader.core.database.entity.VolumeEntity

@Database(
    entities = [
        LibraryEntity::class,
        SeriesEntity::class,
        VolumeEntity::class,
        ChapterEntity::class,
        ReadingProgressEntity::class,
        OfflinePageCacheEntity::class,
        ChapterDownloadEntity::class,
        LocalComicEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class RuneReaderDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao
    abstract fun seriesDao(): SeriesDao
    abstract fun volumeDao(): VolumeDao
    abstract fun chapterDao(): ChapterDao
    abstract fun readingProgressDao(): ReadingProgressDao
    abstract fun offlineCacheDao(): OfflineCacheDao
    abstract fun localComicDao(): LocalComicDao

    suspend fun clearKavitaUserData() {
        withTransaction {
            readingProgressDao().deleteAllKavitaProgress()
            offlineCacheDao().deleteAllChapterDownloads()
            offlineCacheDao().deleteAllPages()
            chapterDao().deleteAll()
            volumeDao().deleteAll()
            seriesDao().deleteAll()
            libraryDao().deleteAll()
        }
    }

    companion object {
        const val DATABASE_NAME = "runereader_db"
    }
}
