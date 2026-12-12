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

    @Query("SELECT * FROM offline_page_cache WHERE serverId = :serverId AND chapterId = :chapterId AND pageNumber = :pageNumber LIMIT 1")
    suspend fun getPage(serverId: String, chapterId: Int, pageNumber: Int): OfflinePageCacheEntity?

    @Query("SELECT * FROM offline_page_cache WHERE serverId = :serverId AND chapterId = :chapterId ORDER BY pageNumber ASC")
    suspend fun getPagesForChapter(serverId: String, chapterId: Int): List<OfflinePageCacheEntity>

    @Query("SELECT * FROM offline_page_cache WHERE serverId = :serverId AND chapterId = :chapterId ORDER BY pageNumber ASC")
    fun observePagesForChapter(serverId: String, chapterId: Int): Flow<List<OfflinePageCacheEntity>>

    @Query(
        "UPDATE offline_page_cache SET lastAccessedAtEpochMs = :accessedAtEpochMs " +
            "WHERE serverId = :serverId AND chapterId = :chapterId AND pageNumber = :pageNumber",
    )
    suspend fun touchPage(serverId: String, chapterId: Int, pageNumber: Int, accessedAtEpochMs: Long)

    @Query("UPDATE offline_page_cache SET isPinned = 1 WHERE serverId = :serverId AND chapterId = :chapterId")
    suspend fun promoteChapterToPinned(serverId: String, chapterId: Int)

    @Query("UPDATE offline_page_cache SET isPinned = 1 WHERE serverId = :serverId AND chapterId = :chapterId AND pageNumber = :pageNumber")
    suspend fun promotePageToPinned(serverId: String, chapterId: Int, pageNumber: Int)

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
            "COALESCE((SELECT SUM(sizeBytes) FROM offline_page_cache WHERE serverId = :serverId AND chapterId = :chapterId AND isPinned = 1), 0) + " +
            "COALESCE((SELECT SUM(sizeBytes) FROM offline_chapter_archive WHERE serverId = :serverId AND chapterId = :chapterId AND isPinned = 1), 0)" +
            ")",
    )
    suspend fun sumPinnedBytesForChapter(serverId: String, chapterId: Int): Long

    @Query(
        "SELECT COUNT(*) FROM (" +
            "SELECT serverId, chapterId FROM offline_page_cache WHERE isPinned = 1 " +
            "UNION " +
            "SELECT serverId, chapterId FROM offline_chapter_archive WHERE isPinned = 1" +
            ")",
    )
    fun observePinnedChapterCount(): Flow<Int>

    @Query(
        "SELECT * FROM offline_page_cache WHERE isPinned = 0 " +
            "ORDER BY lastAccessedAtEpochMs ASC, serverId ASC, chapterId ASC, pageNumber ASC LIMIT :limit",
    )
    suspend fun getOldestUnpinnedPages(limit: Int): List<OfflinePageCacheEntity>

    @Query("SELECT * FROM offline_page_cache WHERE isPinned = 0")
    suspend fun getAllUnpinnedPages(): List<OfflinePageCacheEntity>

    @Query("DELETE FROM offline_page_cache WHERE serverId = :serverId AND chapterId = :chapterId AND pageNumber = :pageNumber")
    suspend fun deletePage(serverId: String, chapterId: Int, pageNumber: Int)

    @Query("DELETE FROM offline_page_cache WHERE isPinned = 0")
    suspend fun deleteUnpinned()

    @Query("DELETE FROM offline_page_cache WHERE serverId = :serverId AND chapterId = :chapterId")
    suspend fun deleteByChapterId(serverId: String, chapterId: Int)

    @Query("DELETE FROM offline_page_cache WHERE serverId = :serverId AND volumeId = :volumeId")
    suspend fun deleteByVolumeId(serverId: String, volumeId: Int)

    @Query("DELETE FROM offline_page_cache WHERE serverId = :serverId AND seriesId = :seriesId")
    suspend fun deleteBySeriesId(serverId: String, seriesId: Int)

    @Query("DELETE FROM offline_page_cache WHERE serverId = :serverId")
    suspend fun deletePagesByServerId(serverId: String)

    @Query("DELETE FROM offline_page_cache")
    suspend fun deleteAllPages()

    @Upsert
    suspend fun upsertChapterArchive(archive: OfflineChapterArchiveEntity)

    @Query("SELECT * FROM offline_chapter_archive WHERE serverId = :serverId AND chapterId = :chapterId LIMIT 1")
    suspend fun getChapterArchive(serverId: String, chapterId: Int): OfflineChapterArchiveEntity?

    @Query(
        "UPDATE offline_chapter_archive SET lastAccessedAtEpochMs = :accessedAtEpochMs " +
            "WHERE serverId = :serverId AND chapterId = :chapterId",
    )
    suspend fun touchChapterArchive(serverId: String, chapterId: Int, accessedAtEpochMs: Long)

    @Query("UPDATE offline_chapter_archive SET isPinned = 1 WHERE serverId = :serverId AND chapterId = :chapterId")
    suspend fun promoteChapterArchiveToPinned(serverId: String, chapterId: Int)

    @Query(
        "SELECT * FROM offline_chapter_archive WHERE isPinned = 0 " +
            "ORDER BY lastAccessedAtEpochMs ASC, serverId ASC, chapterId ASC LIMIT :limit",
    )
    suspend fun getOldestUnpinnedArchives(limit: Int): List<OfflineChapterArchiveEntity>

    @Query("SELECT * FROM offline_chapter_archive WHERE isPinned = 0")
    suspend fun getAllUnpinnedArchives(): List<OfflineChapterArchiveEntity>

    @Query("DELETE FROM offline_chapter_archive WHERE serverId = :serverId AND chapterId = :chapterId")
    suspend fun deleteChapterArchive(serverId: String, chapterId: Int)

    @Query("DELETE FROM offline_chapter_archive WHERE serverId = :serverId AND volumeId = :volumeId")
    suspend fun deleteChapterArchivesByVolumeId(serverId: String, volumeId: Int)

    @Query("DELETE FROM offline_chapter_archive WHERE serverId = :serverId AND seriesId = :seriesId")
    suspend fun deleteChapterArchivesBySeriesId(serverId: String, seriesId: Int)

    @Query("DELETE FROM offline_chapter_archive WHERE serverId = :serverId")
    suspend fun deleteChapterArchivesByServerId(serverId: String)

    @Query("DELETE FROM offline_chapter_archive")
    suspend fun deleteAllChapterArchives()

    @Upsert
    suspend fun upsertChapterDownload(download: ChapterDownloadEntity)

    @Query("SELECT * FROM chapter_downloads WHERE serverId = :serverId AND chapterId = :chapterId")
    suspend fun getChapterDownload(serverId: String, chapterId: Int): ChapterDownloadEntity?

    @Query("SELECT * FROM chapter_downloads ORDER BY updatedAtEpochMs DESC")
    fun observeAllChapterDownloads(): Flow<List<ChapterDownloadEntity>>

    @Query("SELECT * FROM chapter_downloads WHERE serverId = :serverId ORDER BY updatedAtEpochMs DESC")
    fun observeChapterDownloadsByServerId(serverId: String): Flow<List<ChapterDownloadEntity>>

    @Query(
        "SELECT * FROM chapter_downloads WHERE statusValue IN ('DOWNLOADING', 'QUEUED') " +
            "ORDER BY updatedAtEpochMs ASC, serverId ASC, chapterId ASC",
    )
    suspend fun getPendingChapterDownloads(): List<ChapterDownloadEntity>

    @Query("SELECT * FROM chapter_downloads WHERE serverId = :serverId AND seriesId = :seriesId")
    fun observeDownloadsBySeriesId(serverId: String, seriesId: Int): Flow<List<ChapterDownloadEntity>>

    @Query("SELECT * FROM chapter_downloads WHERE serverId = :serverId AND volumeId = :volumeId")
    suspend fun getDownloadsByVolumeId(serverId: String, volumeId: Int): List<ChapterDownloadEntity>

    @Query("SELECT * FROM chapter_downloads WHERE serverId = :serverId AND seriesId = :seriesId")
    suspend fun getDownloadsBySeriesId(serverId: String, seriesId: Int): List<ChapterDownloadEntity>

    @Query("DELETE FROM chapter_downloads WHERE serverId = :serverId AND chapterId = :chapterId")
    suspend fun deleteChapterDownload(serverId: String, chapterId: Int)

    @Query("DELETE FROM chapter_downloads WHERE serverId = :serverId AND statusValue IN ('DOWNLOADING', 'QUEUED')")
    suspend fun deletePendingChapterDownloadsByServerId(serverId: String)

    @Query("DELETE FROM chapter_downloads WHERE statusValue IN ('DOWNLOADING', 'QUEUED')")
    suspend fun deletePendingChapterDownloads()

    @Query("DELETE FROM chapter_downloads WHERE serverId = :serverId AND volumeId = :volumeId")
    suspend fun deleteChapterDownloadsByVolumeId(serverId: String, volumeId: Int)

    @Query("DELETE FROM chapter_downloads WHERE serverId = :serverId AND seriesId = :seriesId")
    suspend fun deleteChapterDownloadsBySeriesId(serverId: String, seriesId: Int)

    @Query("DELETE FROM chapter_downloads WHERE serverId = :serverId")
    suspend fun deleteChapterDownloadsByServerId(serverId: String)

    @Query("DELETE FROM chapter_downloads")
    suspend fun deleteAllChapterDownloads()
}
