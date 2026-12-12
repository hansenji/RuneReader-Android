package dev.vikingsen.runereader.data.repository

import dev.vikingsen.runereader.core.database.dao.OfflineCacheDao
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.OfflineStorageStats
import dev.vikingsen.runereader.core.model.PinnedChapterSummary
import dev.vikingsen.runereader.core.model.ReaderChapterInfo
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.data.mapper.toDownloadStatus
import dev.vikingsen.runereader.data.offline.OfflineStorageHelper
import dev.vikingsen.runereader.data.offline.PinnedDownloadManager
import dev.vikingsen.runereader.data.offline.TwoTierPrefetchEngine
import dev.vikingsen.runereader.domain.repository.OfflineRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

internal class OfflineRepositoryImpl(
    private val offlineCacheDao: OfflineCacheDao,
    private val preferencesManager: PreferencesManager,
    private val storageHelper: OfflineStorageHelper,
    private val prefetchEngine: TwoTierPrefetchEngine,
    private val downloadManager: PinnedDownloadManager,
) : OfflineRepository {

    override fun startPrefetch(chapterInfo: ReaderChapterInfo, currentPage: Int) {
        prefetchEngine.startPrefetch(chapterInfo, currentPage)
    }

    override suspend fun pinChapter(serverId: String, chapterId: Int, seriesId: Int, volumeId: Int): Result<Unit> =
        downloadManager.pinChapter(serverId, chapterId, seriesId, volumeId)

    override suspend fun pinVolume(serverId: String, volumeId: Int, seriesId: Int): Result<Unit> =
        downloadManager.pinVolume(serverId, volumeId, seriesId)

    override suspend fun pinSeries(serverId: String, seriesId: Int): Result<Unit> =
        downloadManager.pinSeries(serverId, seriesId)

    override suspend fun removeChapterDownload(serverId: String, chapterId: Int) {
        downloadManager.removeChapterDownload(serverId, chapterId)
    }

    override suspend fun removeVolumeDownload(serverId: String, volumeId: Int) {
        downloadManager.removeVolumeDownload(serverId, volumeId)
    }

    override suspend fun removeSeriesDownload(serverId: String, seriesId: Int) {
        downloadManager.removeSeriesDownload(serverId, seriesId)
    }

    override suspend fun cancelDownload(serverId: String, chapterId: Int) {
        downloadManager.cancelDownload(serverId, chapterId)
    }

    override suspend fun reschedulePendingDownloads() {
        downloadManager.reschedulePendingDownloads()
    }

    override fun observeDownloadStates(serverId: String): Flow<Map<Int, DownloadStatus>> =
        offlineCacheDao.observeChapterDownloadsByServerId(serverId).map { downloads ->
            downloads.associate { it.chapterId to it.toDownloadStatus() }
        }

    override fun observePinnedChapters(): Flow<List<PinnedChapterSummary>> =
        offlineCacheDao.observeAllChapterDownloads().map { downloads ->
            downloads.map { entity ->
                val bytes = offlineCacheDao.sumPinnedBytesForChapter(entity.serverId, entity.chapterId)
                PinnedChapterSummary(
                    chapterId = entity.chapterId,
                    seriesId = entity.seriesId,
                    volumeId = entity.volumeId,
                    seriesName = entity.seriesName,
                    chapterTitle = entity.chapterTitle,
                    totalPages = entity.totalPages,
                    downloadedPages = entity.downloadedPages,
                    totalBytes = bytes,
                    status = entity.toDownloadStatus(),
                    serverId = entity.serverId,
                )
            }
        }

    override fun observeStorageStats(): Flow<OfflineStorageStats> =
        combine(
            offlineCacheDao.observePinnedBytes(),
            offlineCacheDao.observeUnpinnedCacheBytes(),
            offlineCacheDao.observePinnedChapterCount(),
            preferencesManager.preferencesFlow,
        ) { pinnedBytes, prefetchBytes, pinnedChapterCount, prefs ->
            OfflineStorageStats(
                pinnedBytes = pinnedBytes,
                prefetchBytes = prefetchBytes,
                pinnedChapterCount = pinnedChapterCount,
                prefetchCacheLimitMb = prefs.prefetchCacheLimitMb,
            )
        }

    override suspend fun clearUnpinnedPrefetchCache() {
        storageHelper.clearUnpinnedPrefetchCache()
    }

    override suspend fun evictUnpinnedToLimit() {
        storageHelper.evictUnpinnedToLimit()
    }
}
