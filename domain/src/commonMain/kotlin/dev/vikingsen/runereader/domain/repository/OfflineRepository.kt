package dev.vikingsen.runereader.domain.repository

import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.OfflineStorageStats
import dev.vikingsen.runereader.core.model.PinnedChapterSummary
import dev.vikingsen.runereader.core.model.ReaderChapterInfo
import kotlinx.coroutines.flow.Flow

interface OfflineRepository {
    fun startPrefetch(chapterInfo: ReaderChapterInfo, currentPage: Int)

    suspend fun pinChapter(serverId: String, chapterId: Int, seriesId: Int, volumeId: Int): Result<Unit>

    suspend fun pinVolume(serverId: String, volumeId: Int, seriesId: Int): Result<Unit>

    suspend fun pinSeries(serverId: String, seriesId: Int): Result<Unit>

    suspend fun removeChapterDownload(serverId: String, chapterId: Int)

    suspend fun removeVolumeDownload(serverId: String, volumeId: Int)

    suspend fun removeSeriesDownload(serverId: String, seriesId: Int)

    suspend fun cancelDownload(serverId: String, chapterId: Int)

    suspend fun reschedulePendingDownloads()

    fun observeDownloadStates(serverId: String): Flow<Map<Int, DownloadStatus>>

    fun observePinnedChapters(): Flow<List<PinnedChapterSummary>>

    fun observeStorageStats(): Flow<OfflineStorageStats>

    suspend fun clearUnpinnedPrefetchCache()

    suspend fun evictUnpinnedToLimit()
}
