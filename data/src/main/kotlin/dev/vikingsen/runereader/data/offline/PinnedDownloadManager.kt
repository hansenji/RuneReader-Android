package dev.vikingsen.runereader.data.offline

import dev.vikingsen.runereader.core.database.dao.ChapterDao
import dev.vikingsen.runereader.core.database.dao.OfflineCacheDao
import dev.vikingsen.runereader.core.database.dao.SeriesDao
import dev.vikingsen.runereader.core.database.entity.ChapterDownloadEntity
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.network.KavitaRemoteDataSource
import dev.vikingsen.runereader.data.mapper.toEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Clock

internal class PinnedDownloadManager(
    private val offlineCacheDao: OfflineCacheDao,
    private val chapterDao: ChapterDao,
    private val seriesDao: SeriesDao,
    private val remoteDataSource: KavitaRemoteDataSource,
    private val storageHelper: OfflineStorageHelper,
    private val archiveDownloader: ChapterArchiveDownloader,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val jobsMutex = Mutex()
    private val activeJobs = mutableMapOf<Int, Job>()

    suspend fun pinChapter(
        chapterId: Int,
        seriesId: Int,
        volumeId: Int,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val currentJob = currentCoroutineContext().job
        val previousJob = jobsMutex.withLock { activeJobs.put(chapterId, currentJob) }
        previousJob?.cancel()

        try {
            val remoteInfo = runCatching {
                remoteDataSource.getChapterInfo(chapterId, includeDimensions = false)
            }.getOrNull()

            val cachedChapter = chapterDao.getById(chapterId)
            val cachedSeries = seriesDao.getById(seriesId)

            val resolvedSeriesId = remoteInfo?.seriesId?.takeIf { it > 0 } ?: seriesId
            val resolvedVolumeId = remoteInfo?.volumeId?.takeIf { it > 0 } ?: volumeId
            val resolvedSeriesName = remoteInfo?.seriesName?.takeIf { it.isNotBlank() }
                ?: cachedSeries?.name
                ?: ""
            val resolvedChapterTitle = remoteInfo?.chapterTitle?.takeIf { it.isNotBlank() }
                ?: cachedChapter?.title?.takeIf { it.isNotBlank() }
                ?: remoteInfo?.fileName
                ?: "Chapter $chapterId"
            val totalPages = remoteInfo?.pages?.takeIf { it > 0 }
                ?: cachedChapter?.pages?.takeIf { it > 0 }
                ?: 0

            require(totalPages > 0) { "Cannot pin chapter $chapterId with 0 pages" }

            var downloadEntity = ChapterDownloadEntity(
                chapterId = chapterId,
                seriesId = resolvedSeriesId,
                volumeId = resolvedVolumeId,
                seriesName = resolvedSeriesName,
                chapterTitle = resolvedChapterTitle,
                statusValue = DownloadStatus.QUEUED.name,
                totalPages = totalPages,
                downloadedPages = 0,
                updatedAtEpochMs = clock(),
            )
            offlineCacheDao.upsertChapterDownload(downloadEntity)

            downloadEntity = downloadEntity.copy(
                statusValue = DownloadStatus.DOWNLOADING.name,
                updatedAtEpochMs = clock(),
            )
            offlineCacheDao.upsertChapterDownload(downloadEntity)

            val archiveOutcome = archiveDownloader.downloadChapterCbz(
                chapterId = chapterId,
                seriesId = resolvedSeriesId,
                volumeId = resolvedVolumeId,
                isPinned = true,
            )

            if (archiveOutcome != ChapterArchiveDownloadOutcome.DOWNLOADED) {
                for (page in 0 until totalPages) {
                    currentCoroutineContext().ensureActive()
                    storageHelper.withPageLock(chapterId, page) {
                        val existing = offlineCacheDao.getPage(chapterId, page)
                        if (existing != null && storageHelper.exists(existing.filePath)) {
                            if (!existing.isPinned) {
                                offlineCacheDao.promotePageToPinned(chapterId, page)
                            }
                        } else {
                            val bytes = remoteDataSource.getReaderImage(chapterId, page)
                            val path = storageHelper.writePageBytes(chapterId, page, bytes)
                            storageHelper.upsertPageRecord(
                                chapterId = chapterId,
                                pageNumber = page,
                                seriesId = resolvedSeriesId,
                                volumeId = resolvedVolumeId,
                                path = path,
                                isPinned = true,
                            )
                        }
                    }
                    downloadEntity = downloadEntity.copy(
                        downloadedPages = page + 1,
                        updatedAtEpochMs = clock(),
                    )
                    offlineCacheDao.upsertChapterDownload(downloadEntity)
                }
            }

            offlineCacheDao.upsertChapterDownload(
                downloadEntity.copy(
                    statusValue = DownloadStatus.DOWNLOADED.name,
                    downloadedPages = totalPages,
                    updatedAtEpochMs = clock(),
                ),
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            withContext(NonCancellable) {
                val current = offlineCacheDao.getChapterDownload(chapterId)
                if (current != null && current.statusValue != DownloadStatus.DOWNLOADED.name) {
                    offlineCacheDao.deleteChapterDownload(chapterId)
                }
            }
            throw e
        } catch (t: Throwable) {
            runCatching {
                val existing = offlineCacheDao.getChapterDownload(chapterId)
                if (existing != null) {
                    offlineCacheDao.upsertChapterDownload(
                        existing.copy(
                            statusValue = DownloadStatus.FAILED.name,
                            updatedAtEpochMs = clock(),
                        ),
                    )
                }
            }
            Result.failure(t)
        } finally {
            withContext(NonCancellable) {
                jobsMutex.withLock {
                    if (activeJobs[chapterId] === currentJob) {
                        activeJobs.remove(chapterId)
                    }
                }
            }
        }
    }

    suspend fun pinVolume(
        volumeId: Int,
        seriesId: Int,
    ): Result<Unit> = runCatching {
        val chapters = resolveChaptersForVolume(volumeId = volumeId, seriesId = seriesId)
        for (chapter in chapters) {
            currentCoroutineContext().ensureActive()
            pinChapter(
                chapterId = chapter.id,
                seriesId = seriesId,
                volumeId = volumeId,
            ).getOrThrow()
        }
    }

    suspend fun pinSeries(seriesId: Int): Result<Unit> = runCatching {
        val chapters = resolveChaptersForSeries(seriesId = seriesId)
        for (chapter in chapters) {
            currentCoroutineContext().ensureActive()
            pinChapter(
                chapterId = chapter.id,
                seriesId = seriesId,
                volumeId = chapter.volumeId,
            ).getOrThrow()
        }
    }

    suspend fun cancelDownload(chapterId: Int) {
        jobsMutex.withLock { activeJobs.remove(chapterId) }?.cancel()
        val current = offlineCacheDao.getChapterDownload(chapterId)
        if (current != null && current.statusValue != DownloadStatus.DOWNLOADED.name) {
            offlineCacheDao.deleteChapterDownload(chapterId)
        }
    }

    suspend fun removeChapterDownload(chapterId: Int) {
        jobsMutex.withLock { activeJobs.remove(chapterId) }?.cancel()
        storageHelper.deleteChapterDirectory(chapterId)
        offlineCacheDao.deleteByChapterId(chapterId)
        offlineCacheDao.deleteChapterArchive(chapterId)
        offlineCacheDao.deleteChapterDownload(chapterId)
    }

    suspend fun removeVolumeDownload(volumeId: Int) {
        val downloads = offlineCacheDao.getDownloadsByVolumeId(volumeId)
        val chapters = chapterDao.getByVolumeId(volumeId)
        val chapterIds = (downloads.map { it.chapterId } + chapters.map { it.id }).distinct()
        for (chapterId in chapterIds) {
            jobsMutex.withLock { activeJobs.remove(chapterId) }?.cancel()
            storageHelper.deleteChapterDirectory(chapterId)
        }
        offlineCacheDao.deleteByVolumeId(volumeId)
        offlineCacheDao.deleteChapterArchivesByVolumeId(volumeId)
        offlineCacheDao.deleteChapterDownloadsByVolumeId(volumeId)
    }

    suspend fun removeSeriesDownload(seriesId: Int) {
        val downloads = offlineCacheDao.getDownloadsBySeriesId(seriesId)
        val chapters = chapterDao.getBySeriesId(seriesId)
        val chapterIds = (downloads.map { it.chapterId } + chapters.map { it.id }).distinct()
        for (chapterId in chapterIds) {
            jobsMutex.withLock { activeJobs.remove(chapterId) }?.cancel()
            storageHelper.deleteChapterDirectory(chapterId)
        }
        offlineCacheDao.deleteBySeriesId(seriesId)
        offlineCacheDao.deleteChapterArchivesBySeriesId(seriesId)
        offlineCacheDao.deleteChapterDownloadsBySeriesId(seriesId)
    }

    private suspend fun resolveChaptersForVolume(volumeId: Int, seriesId: Int) =
        runCatching {
            val volumes = remoteDataSource.getVolumes(seriesId)
            val target = volumes.firstOrNull { it.id == volumeId }
            val chapters = target?.chapters.orEmpty().map { it.toEntity(volumeId, seriesId) }
            if (chapters.isNotEmpty()) {
                chapterDao.upsertAll(chapters)
            }
            chapters
        }.getOrNull()?.takeIf { it.isNotEmpty() }
            ?: chapterDao.getByVolumeId(volumeId)

    private suspend fun resolveChaptersForSeries(seriesId: Int) =
        runCatching {
            val detail = remoteDataSource.getSeriesDetail(seriesId)
            val volumeChapters = detail.volumes.flatMap { vol ->
                vol.chapters.map { it.toEntity(vol.id, seriesId) }
            }
            val looseChapters = detail.chapters.map { it.toEntity(it.volumeId, seriesId) }
            val specials = detail.specials.map { it.toEntity(it.volumeId, seriesId) }
            val storyline = detail.storylineChapters.map { it.toEntity(it.volumeId, seriesId) }
            val all = (volumeChapters + looseChapters + specials + storyline)
                .distinctBy { it.id }
            if (all.isNotEmpty()) {
                chapterDao.upsertAll(all)
            }
            all
        }.getOrNull()?.takeIf { it.isNotEmpty() }
            ?: chapterDao.getBySeriesId(seriesId)
}
