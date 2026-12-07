package dev.vikingsen.runereader.domain.repository

import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.OfflineStorageStats
import dev.vikingsen.runereader.core.model.PinnedChapterSummary
import dev.vikingsen.runereader.core.model.ReaderChapterInfo
import kotlinx.coroutines.flow.Flow

interface OfflineRepository {
    fun startPrefetch(chapterInfo: ReaderChapterInfo, currentPage: Int)

    suspend fun pinChapter(chapterId: Int, seriesId: Int, volumeId: Int): Result<Unit>

    suspend fun pinVolume(volumeId: Int, seriesId: Int): Result<Unit>

    suspend fun pinSeries(seriesId: Int): Result<Unit>

    suspend fun removeChapterDownload(chapterId: Int)

    suspend fun removeVolumeDownload(volumeId: Int)

    suspend fun removeSeriesDownload(seriesId: Int)

    suspend fun cancelDownload(chapterId: Int)

    suspend fun reschedulePendingDownloads()

    fun observeDownloadStates(): Flow<Map<Int, DownloadStatus>>

    fun observePinnedChapters(): Flow<List<PinnedChapterSummary>>

    fun observeStorageStats(): Flow<OfflineStorageStats>

    suspend fun clearUnpinnedPrefetchCache()

    suspend fun evictUnpinnedToLimit()
}
