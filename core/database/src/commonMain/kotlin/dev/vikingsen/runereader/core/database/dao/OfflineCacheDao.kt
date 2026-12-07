package dev.vikingsen.runereader.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import dev.vikingsen.runereader.core.database.entity.ChapterDownloadEntity
import dev.vikingsen.runereader.core.database.entity.OfflineChapterArchiveEntity
import dev.vikingsen.runereader.core.database.entity.OfflinePageCacheEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface OfflineCacheDao {
    @Upsert
    suspend fun upsertPage(page: OfflinePageCacheEntity)

    @Upsert
    suspend fun upsertPages(pages: List<OfflinePageCacheEntity>)

    @Query("SELECT * FROM offline_page_cache WHERE chapterId = :chapterId AND pageNumber = :pageNumber LIMIT 1")
    suspend fun getPage(chapterId: Int, pageNumber: Int): OfflinePageCacheEntity?

    @Query("SELECT * FROM offline_page_cache WHERE chapterId = :chapterId ORDER BY pageNumber ASC")
    suspend fun getPagesForChapter(chapterId: Int): List<OfflinePageCacheEntity>

    @Query("SELECT * FROM offline_page_cache WHERE chapterId = :chapterId ORDER BY pageNumber ASC")
    fun observePagesForChapter(chapterId: Int): Flow<List<OfflinePageCacheEntity>>

    @Query(
        "UPDATE offline_page_cache SET lastAccessedAtEpochMs = :accessedAtEpochMs " +
            "WHERE chapterId = :chapterId AND pageNumber = :pageNumber",
    )
    suspend fun touchPage(chapterId: Int, pageNumber: Int, accessedAtEpochMs: Long)

    @Query("UPDATE offline_page_cache SET isPinned = 1 WHERE chapterId = :chapterId")
    suspend fun promoteChapterToPinned(chapterId: Int)

    @Query("UPDATE offline_page_cache SET isPinned = 1 WHERE chapterId = :chapterId AND pageNumber = :pageNumber")
    suspend fun promotePageToPinned(chapterId: Int, pageNumber: Int)

    @Query(
        "SELECT (" +
            "COALESCE((SELECT SUM(sizeBytes) FROM offline_page_cache WHERE isPinned = 0), 0) + " +
            "COALESCE((SELECT SUM(sizeBytes) FROM offline_chapter_archive WHERE isPinned = 0), 0)" +
            ")",
    )
    suspend fun sumUnpinnedCacheBytes(): Long

    @Query(
        "SELECT (" +
            "COALESCE((SELECT SUM(sizeBytes) FROM offline_page_cache WHERE isPinned = 0), 0) + " +
            "COALESCE((SELECT SUM(sizeBytes) FROM offline_chapter_archive WHERE isPinned = 0), 0)" +
            ")",
    )
    fun observeUnpinnedCacheBytes(): Flow<Long>

    @Query(
        "SELECT (" +
            "COALESCE((SELECT SUM(sizeBytes) FROM offline_page_cache WHERE isPinned = 1), 0) + " +
            "COALESCE((SELECT SUM(sizeBytes) FROM offline_chapter_archive WHERE isPinned = 1), 0)" +
            ")",
    )
    suspend fun sumPinnedBytes(): Long

    @Query(
        "SELECT (" +
            "COALESCE((SELECT SUM(sizeBytes) FROM offline_page_cache WHERE isPinned = 1), 0) + " +
            "COALESCE((SELECT SUM(sizeBytes) FROM offline_chapter_archive WHERE isPinned = 1), 0)" +
            ")",
    )
    fun observePinnedBytes(): Flow<Long>

    @Query(
        "SELECT (" +
            "COALESCE((SELECT SUM(sizeBytes) FROM offline_page_cache WHERE chapterId = :chapterId AND isPinned = 1), 0) + " +
            "COALESCE((SELECT SUM(sizeBytes) FROM offline_chapter_archive WHERE chapterId = :chapterId AND isPinned = 1), 0)" +
            ")",
    )
    suspend fun sumPinnedBytesForChapter(chapterId: Int): Long

    @Query(
        "SELECT COUNT(DISTINCT chapterId) FROM (" +
            "SELECT chapterId FROM offline_page_cache WHERE isPinned = 1 " +
            "UNION " +
            "SELECT chapterId FROM offline_chapter_archive WHERE isPinned = 1" +
            ")",
    )
    fun observePinnedChapterCount(): Flow<Int>

    @Query(
        "SELECT * FROM offline_page_cache WHERE isPinned = 0 " +
            "ORDER BY lastAccessedAtEpochMs ASC, chapterId ASC, pageNumber ASC LIMIT :limit",
    )
    suspend fun getOldestUnpinnedPages(limit: Int): List<OfflinePageCacheEntity>

    @Query("SELECT * FROM offline_page_cache WHERE isPinned = 0")
    suspend fun getAllUnpinnedPages(): List<OfflinePageCacheEntity>

    @Query("DELETE FROM offline_page_cache WHERE chapterId = :chapterId AND pageNumber = :pageNumber")
    suspend fun deletePage(chapterId: Int, pageNumber: Int)

    @Query("DELETE FROM offline_page_cache WHERE isPinned = 0")
    suspend fun deleteUnpinned()

    @Query("DELETE FROM offline_page_cache WHERE chapterId = :chapterId")
    suspend fun deleteByChapterId(chapterId: Int)

    @Query("DELETE FROM offline_page_cache WHERE volumeId = :volumeId")
    suspend fun deleteByVolumeId(volumeId: Int)

    @Query("DELETE FROM offline_page_cache WHERE seriesId = :seriesId")
    suspend fun deleteBySeriesId(seriesId: Int)

    @Query("DELETE FROM offline_page_cache")
    suspend fun deleteAllPages()

    @Upsert
    suspend fun upsertChapterArchive(archive: OfflineChapterArchiveEntity)

    @Query("SELECT * FROM offline_chapter_archive WHERE chapterId = :chapterId LIMIT 1")
    suspend fun getChapterArchive(chapterId: Int): OfflineChapterArchiveEntity?

    @Query(
        "UPDATE offline_chapter_archive SET lastAccessedAtEpochMs = :accessedAtEpochMs " +
            "WHERE chapterId = :chapterId",
    )
    suspend fun touchChapterArchive(chapterId: Int, accessedAtEpochMs: Long)

    @Query("UPDATE offline_chapter_archive SET isPinned = 1 WHERE chapterId = :chapterId")
    suspend fun promoteChapterArchiveToPinned(chapterId: Int)

    @Query(
        "SELECT * FROM offline_chapter_archive WHERE isPinned = 0 " +
            "ORDER BY lastAccessedAtEpochMs ASC, chapterId ASC LIMIT :limit",
    )
    suspend fun getOldestUnpinnedArchives(limit: Int): List<OfflineChapterArchiveEntity>

    @Query("SELECT * FROM offline_chapter_archive WHERE isPinned = 0")
    suspend fun getAllUnpinnedArchives(): List<OfflineChapterArchiveEntity>

    @Query("DELETE FROM offline_chapter_archive WHERE chapterId = :chapterId")
    suspend fun deleteChapterArchive(chapterId: Int)

    @Query("DELETE FROM offline_chapter_archive WHERE volumeId = :volumeId")
    suspend fun deleteChapterArchivesByVolumeId(volumeId: Int)

    @Query("DELETE FROM offline_chapter_archive WHERE seriesId = :seriesId")
    suspend fun deleteChapterArchivesBySeriesId(seriesId: Int)

    @Query("DELETE FROM offline_chapter_archive")
    suspend fun deleteAllChapterArchives()

    @Upsert
    suspend fun upsertChapterDownload(download: ChapterDownloadEntity)

    @Query("SELECT * FROM chapter_downloads WHERE chapterId = :chapterId")
    suspend fun getChapterDownload(chapterId: Int): ChapterDownloadEntity?

    @Query("SELECT * FROM chapter_downloads ORDER BY updatedAtEpochMs DESC")
    fun observeAllChapterDownloads(): Flow<List<ChapterDownloadEntity>>

    @Query(
        "SELECT * FROM chapter_downloads WHERE statusValue IN ('DOWNLOADING', 'QUEUED') " +
            "ORDER BY updatedAtEpochMs ASC, chapterId ASC",
    )
    suspend fun getPendingChapterDownloads(): List<ChapterDownloadEntity>

    @Query("SELECT * FROM chapter_downloads WHERE seriesId = :seriesId")
    fun observeDownloadsBySeriesId(seriesId: Int): Flow<List<ChapterDownloadEntity>>

    @Query("SELECT * FROM chapter_downloads WHERE volumeId = :volumeId")
    suspend fun getDownloadsByVolumeId(volumeId: Int): List<ChapterDownloadEntity>

    @Query("SELECT * FROM chapter_downloads WHERE seriesId = :seriesId")
    suspend fun getDownloadsBySeriesId(seriesId: Int): List<ChapterDownloadEntity>

    @Query("DELETE FROM chapter_downloads WHERE chapterId = :chapterId")
    suspend fun deleteChapterDownload(chapterId: Int)

    @Query("DELETE FROM chapter_downloads WHERE statusValue IN ('DOWNLOADING', 'QUEUED')")
    suspend fun deletePendingChapterDownloads()

    @Query("DELETE FROM chapter_downloads WHERE volumeId = :volumeId")
    suspend fun deleteChapterDownloadsByVolumeId(volumeId: Int)

    @Query("DELETE FROM chapter_downloads WHERE seriesId = :seriesId")
    suspend fun deleteChapterDownloadsBySeriesId(seriesId: Int)

    @Query("DELETE FROM chapter_downloads")
    suspend fun deleteAllChapterDownloads()
}
