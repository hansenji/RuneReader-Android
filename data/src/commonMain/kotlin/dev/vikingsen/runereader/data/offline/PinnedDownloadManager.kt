package dev.vikingsen.runereader.data.offline

import dev.vikingsen.runereader.core.database.dao.ChapterDao
import dev.vikingsen.runereader.core.database.dao.OfflineCacheDao
import dev.vikingsen.runereader.core.database.dao.SeriesDao
import dev.vikingsen.runereader.core.database.entity.ChapterDownloadEntity
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.network.KavitaHttpException
import dev.vikingsen.runereader.core.network.KavitaRemoteDataSource
import dev.vikingsen.runereader.core.network.UnauthenticatedException
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.data.mapper.toEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okio.IOException
import kotlin.math.roundToInt
import kotlin.time.Clock

internal data class DownloadNotificationState(
    val seriesName: String,
    val chapterTitle: String,
    val completedChapters: Int,
    val totalChapters: Int,
    val chapterProgressPercent: Int,
)

internal enum class DownloadQueueOutcome {
    COMPLETED,
    RETRY,
    AUTH_FAILED,
}

internal class PinnedDownloadManager(
    private val offlineCacheDao: OfflineCacheDao,
    private val chapterDao: ChapterDao,
    private val seriesDao: SeriesDao,
    private val remoteDataSource: KavitaRemoteDataSource,
    private val storageHelper: OfflineStorageHelper,
    private val archiveDownloader: ChapterArchiveDownloader,
    private val preferencesManager: PreferencesManager? = null,
    private val downloadScheduler: PinnedDownloadScheduler = NoOpPinnedDownloadScheduler,
    private val executeInlineWhenNoScheduler: Boolean = downloadScheduler === NoOpPinnedDownloadScheduler,
    private val opdsDownloadManager: OpdsDownloadManager? = null,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val initialRetryDelayMs: Long = INITIAL_RETRY_DELAY_MS,
) {
    /** Null on Desktop, where [OpdsDownloadManager] runs its own queue. */
    private val scheduledOpdsDownloads = opdsDownloadManager.takeUnless { executeInlineWhenNoScheduler }
    private val jobsMutex = Mutex()
    private val activeJobs = mutableMapOf<Pair<String, Int>, Job>()
    private val userCancelledChapters = mutableSetOf<Pair<String, Int>>()
    private val queueMutex = Mutex()

    /** Wakes the inline queue runner. Conflated, so triggers that arrive while it is busy collapse into one. */
    private val inlineQueueSignal = Channel<Unit>(Channel.CONFLATED)
    private val inlineQueueAuthFailures = MutableStateFlow(0)

    init {
        if (executeInlineWhenNoScheduler) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { runInlineQueue() }
        }
    }

    suspend fun pinChapter(
        serverId: String,
        chapterId: Int,
        seriesId: Int,
        volumeId: Int,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val queued = enqueueChapter(
                serverId = serverId,
                chapterId = chapterId,
                seriesId = seriesId,
                volumeId = volumeId,
            )
            if (queued) {
                startDownloads(serverId, setOf(chapterId))
                if (executeInlineWhenNoScheduler && offlineCacheDao.getChapterDownload(serverId, chapterId) == null) {
                    throw CancellationException("Download cancelled")
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun pinVolume(
        serverId: String,
        volumeId: Int,
        seriesId: Int,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val chapters = resolveChaptersForVolume(serverId = serverId, volumeId = volumeId, seriesId = seriesId)
            var enqueuedAny = false
            for (chapter in chapters) {
                currentCoroutineContext().ensureActive()
                val queued = enqueueChapter(
                    serverId = serverId,
                    chapterId = chapter.id,
                    seriesId = seriesId,
                    volumeId = volumeId,
                    fallbackTitle = chapter.title,
                    fallbackPages = chapter.pages,
                )
                if (queued) enqueuedAny = true
            }
            if (enqueuedAny) {
                startDownloads(serverId, chapters.mapTo(mutableSetOf()) { it.id })
            }
        }
    }

    suspend fun pinSeries(serverId: String, seriesId: Int): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val chapters = resolveChaptersForSeries(serverId = serverId, seriesId = seriesId)
            var enqueuedAny = false
            for (chapter in chapters) {
                currentCoroutineContext().ensureActive()
                val queued = enqueueChapter(
                    serverId = serverId,
                    chapterId = chapter.id,
                    seriesId = seriesId,
                    volumeId = chapter.volumeId,
                    fallbackTitle = chapter.title,
                    fallbackPages = chapter.pages,
                )
                if (queued) enqueuedAny = true
            }
            if (enqueuedAny) {
                startDownloads(serverId, chapters.mapTo(mutableSetOf()) { it.id })
            }
        }
    }

    suspend fun hasPendingDownloads(): Boolean =
        offlineCacheDao.getPendingChapterDownloads().isNotEmpty() ||
            (opdsDownloadManager?.hasPendingDownloads() == true)

    /**
     * Starts the queue. Without a scheduler (Desktop) this also waits until [chapterIds] have left the queue, so the
     * caller can report a failure. Cancelling that wait does not cancel the downloads.
     */
    private suspend fun startDownloads(serverId: String, chapterIds: Set<Int>) {
        if (!executeInlineWhenNoScheduler) {
            downloadScheduler.scheduleDownloads(wifiOnly = isDownloadsWifiOnly())
            return
        }
        val authFailuresBefore = inlineQueueAuthFailures.value
        inlineQueueSignal.trySend(Unit)
        val (downloads, authFailures) = combine(
            offlineCacheDao.observeChapterDownloadsByServerId(serverId),
            inlineQueueAuthFailures,
        ) { rows, failures ->
            rows.filter { it.chapterId in chapterIds } to failures
        }.first { (rows, failures) ->
            failures != authFailuresBefore || rows.none {
                it.statusValue == DownloadStatus.QUEUED.name || it.statusValue == DownloadStatus.DOWNLOADING.name
            }
        }
        check(authFailures == authFailuresBefore) { "Not signed in" }
        val failed = downloads.filter { it.statusValue == DownloadStatus.FAILED.name }.map { it.chapterId }
        check(failed.isEmpty()) { "Failed to download chapters $failed" }
    }

    /** Desktop stand-in for WorkManager: the only place the queue runs, with the same retry rules as the worker. */
    private suspend fun runInlineQueue() {
        while (true) {
            inlineQueueSignal.receive()
            var retryDelayMs = initialRetryDelayMs
            while (processInlineQueue() == DownloadQueueOutcome.RETRY) {
                val triggered = withTimeoutOrNull(retryDelayMs) { inlineQueueSignal.receive() } != null
                retryDelayMs = if (triggered) {
                    initialRetryDelayMs
                } else {
                    (retryDelayMs * 2).coerceAtMost(MAX_RETRY_DELAY_MS)
                }
            }
        }
    }

    private suspend fun processInlineQueue(): DownloadQueueOutcome {
        val outcome = try {
            processPendingDownloads()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // For example a database error. The runner must survive it, or downloads stop until the next launch.
            DownloadQueueOutcome.RETRY
        }
        if (outcome == DownloadQueueOutcome.AUTH_FAILED) {
            inlineQueueAuthFailures.value++
        }
        return outcome
    }

    suspend fun resumePendingDownloadsIfAny() {
        if (executeInlineWhenNoScheduler) {
            inlineQueueSignal.trySend(Unit)
        } else if (hasPendingDownloads()) {
            downloadScheduler.scheduleDownloads(wifiOnly = isDownloadsWifiOnly())
        }
    }

    suspend fun reschedulePendingDownloads() {
        if (executeInlineWhenNoScheduler) {
            inlineQueueSignal.trySend(Unit)
        } else if (hasPendingDownloads()) {
            downloadScheduler.scheduleDownloads(
                wifiOnly = isDownloadsWifiOnly(),
                replaceExisting = true,
            )
        }
    }

    private suspend fun isDownloadsWifiOnly(): Boolean =
        preferencesManager?.getPreferences()?.downloadsWifiOnly ?: false

    suspend fun processPendingDownloads(
        onProgressUpdate: suspend (DownloadNotificationState) -> Unit = {},
    ): DownloadQueueOutcome = withContext(Dispatchers.IO) {
        queueMutex.withLock {
            val initialPending = offlineCacheDao.getPendingChapterDownloads()
            if (initialPending.isEmpty()) {
                return@withLock scheduledOpdsDownloads?.processPendingDownloads(onProgressUpdate)
                    ?: DownloadQueueOutcome.COMPLETED
            }

            var completedInBatch = 0
            val seenChapterKeys = initialPending.map { it.serverId to it.chapterId }.toMutableSet()

            while (true) {
                currentCoroutineContext().ensureActive()
                val pending = offlineCacheDao.getPendingChapterDownloads()
                if (pending.isEmpty()) {
                    return@withLock scheduledOpdsDownloads?.processPendingDownloads(onProgressUpdate)
                        ?: DownloadQueueOutcome.COMPLETED
                }
                pending.forEach { seenChapterKeys.add(it.serverId to it.chapterId) }
                val totalChapters = maxOf(seenChapterKeys.size, completedInBatch + pending.size)
                val next = pending.first()
                val nextKey = next.serverId to next.chapterId

                val chapterResult = try {
                    coroutineScope {
                        async {
                            executeQueuedChapter(
                                entity = next,
                                completedChapters = completedInBatch,
                                totalChapters = totalChapters,
                                onProgressUpdate = onProgressUpdate,
                            )
                        }.await()
                    }
                } catch (e: CancellationException) {
                    if (!currentCoroutineContext().isActive) {
                        withContext(NonCancellable) {
                            val wasUserCancelled = jobsMutex.withLock {
                                userCancelledChapters.remove(nextKey)
                            }
                            if (!wasUserCancelled) {
                                val latest = offlineCacheDao.getChapterDownload(next.serverId, next.chapterId)
                                if (latest != null && latest.statusValue == DownloadStatus.DOWNLOADING.name) {
                                    offlineCacheDao.upsertChapterDownload(
                                        latest.copy(
                                            statusValue = DownloadStatus.QUEUED.name,
                                            updatedAtEpochMs = clock(),
                                        ),
                                    )
                                }
                            }
                        }
                        throw e
                    }
                    val wasUserCancelled = jobsMutex.withLock { userCancelledChapters.remove(nextKey) }
                    if (wasUserCancelled) {
                        // The remove*Download methods cancel the job before deleting the row, and a late progress
                        // update can restore a deleted row. Either would make this loop download the chapter again.
                        val latest = offlineCacheDao.getChapterDownload(next.serverId, next.chapterId)
                        if (latest != null && latest.statusValue != DownloadStatus.DOWNLOADED.name) {
                            offlineCacheDao.deleteChapterDownload(next.serverId, next.chapterId)
                        }
                    }
                    ChapterOutcome.SKIPPED_CANCELLED
                }

                when (chapterResult) {
                    ChapterOutcome.DOWNLOADED -> {
                        completedInBatch++
                    }
                    ChapterOutcome.SKIPPED_CANCELLED -> Unit
                    ChapterOutcome.PERMANENT_FAILURE -> {
                        completedInBatch++
                    }
                    ChapterOutcome.TRANSIENT_FAILURE -> {
                        return@withLock DownloadQueueOutcome.RETRY
                    }
                    ChapterOutcome.UNAUTHENTICATED -> {
                        return@withLock DownloadQueueOutcome.AUTH_FAILED
                    }
                }
            }
            @Suppress("UNREACHABLE_CODE")
            DownloadQueueOutcome.COMPLETED
        }
    }

    suspend fun cancelDownload(serverId: String, chapterId: Int) {
        val key = serverId to chapterId
        val jobToCancel = jobsMutex.withLock {
            userCancelledChapters.add(key)
            activeJobs.remove(key)
        }
        val current = offlineCacheDao.getChapterDownload(serverId, chapterId)
        if (current != null && current.statusValue != DownloadStatus.DOWNLOADED.name) {
            offlineCacheDao.deleteChapterDownload(serverId, chapterId)
        }
        jobToCancel?.cancel()
        if (offlineCacheDao.getPendingChapterDownloads().isEmpty()) {
            downloadScheduler.cancelDownloads()
        }
    }

    suspend fun cancelPendingDownloadsForServer(serverId: String) {
        val pending = offlineCacheDao.getPendingChapterDownloads().filter { it.serverId == serverId }
        val jobsToCancel = jobsMutex.withLock {
            pending.forEach { userCancelledChapters.add(it.serverId to it.chapterId) }
            val matchingKeys = activeJobs.keys.filter { it.first == serverId }
            matchingKeys.forEach { userCancelledChapters.add(it) }
            matchingKeys.mapNotNull { activeJobs.remove(it) }
        }
        offlineCacheDao.deletePendingChapterDownloadsByServerId(serverId)
        jobsToCancel.forEach { it.cancel() }
        if (offlineCacheDao.getPendingChapterDownloads().isEmpty()) {
            downloadScheduler.cancelDownloads()
        }
    }

    suspend fun cancelAllPendingDownloads() {
        val pending = offlineCacheDao.getPendingChapterDownloads()
        val jobsToCancel = jobsMutex.withLock {
            pending.forEach { userCancelledChapters.add(it.serverId to it.chapterId) }
            activeJobs.keys.forEach { userCancelledChapters.add(it) }
            val jobs = activeJobs.values.toList()
            activeJobs.clear()
            jobs
        }
        offlineCacheDao.deletePendingChapterDownloads()
        jobsToCancel.forEach { it.cancel() }
        opdsDownloadManager?.cancelAllPending()
        downloadScheduler.cancelDownloads()
    }

    suspend fun removeChapterDownload(serverId: String, chapterId: Int) {
        val key = serverId to chapterId
        val jobToCancel = jobsMutex.withLock {
            userCancelledChapters.add(key)
            activeJobs.remove(key)
        }
        jobToCancel?.cancel()
        storageHelper.deleteChapterDirectory(serverId, chapterId)
        offlineCacheDao.deleteByChapterId(serverId, chapterId)
        offlineCacheDao.deleteChapterArchive(serverId, chapterId)
        offlineCacheDao.deleteChapterDownload(serverId, chapterId)
        if (offlineCacheDao.getPendingChapterDownloads().isEmpty()) {
            downloadScheduler.cancelDownloads()
        }
    }

    suspend fun removeVolumeDownload(serverId: String, volumeId: Int) {
        val downloads = offlineCacheDao.getDownloadsByVolumeId(serverId, volumeId)
        val chapters = chapterDao.getByVolumeId(serverId, volumeId)
        val chapterIds = (downloads.map { it.chapterId } + chapters.map { it.id }).distinct()
        for (chapterId in chapterIds) {
            val key = serverId to chapterId
            val jobToCancel = jobsMutex.withLock {
                userCancelledChapters.add(key)
                activeJobs.remove(key)
            }
            jobToCancel?.cancel()
            storageHelper.deleteChapterDirectory(serverId, chapterId)
        }
        offlineCacheDao.deleteByVolumeId(serverId, volumeId)
        offlineCacheDao.deleteChapterArchivesByVolumeId(serverId, volumeId)
        offlineCacheDao.deleteChapterDownloadsByVolumeId(serverId, volumeId)
        if (offlineCacheDao.getPendingChapterDownloads().isEmpty()) {
            downloadScheduler.cancelDownloads()
        }
    }

    suspend fun removeSeriesDownload(serverId: String, seriesId: Int) {
        val downloads = offlineCacheDao.getDownloadsBySeriesId(serverId, seriesId)
        val chapters = chapterDao.getBySeriesId(serverId, seriesId)
        val chapterIds = (downloads.map { it.chapterId } + chapters.map { it.id }).distinct()
        for (chapterId in chapterIds) {
            val key = serverId to chapterId
            val jobToCancel = jobsMutex.withLock {
                userCancelledChapters.add(key)
                activeJobs.remove(key)
            }
            jobToCancel?.cancel()
            storageHelper.deleteChapterDirectory(serverId, chapterId)
        }
        offlineCacheDao.deleteBySeriesId(serverId, seriesId)
        offlineCacheDao.deleteChapterArchivesBySeriesId(serverId, seriesId)
        offlineCacheDao.deleteChapterDownloadsBySeriesId(serverId, seriesId)
        if (offlineCacheDao.getPendingChapterDownloads().isEmpty()) {
            downloadScheduler.cancelDownloads()
        }
    }

    private suspend fun enqueueChapter(
        serverId: String,
        chapterId: Int,
        seriesId: Int,
        volumeId: Int,
        fallbackTitle: String? = null,
        fallbackPages: Int = 0,
    ): Boolean {
        val existingDownload = offlineCacheDao.getChapterDownload(serverId, chapterId)
        if (existingDownload != null &&
            (existingDownload.statusValue == DownloadStatus.DOWNLOADED.name ||
                existingDownload.statusValue == DownloadStatus.DOWNLOADING.name ||
                existingDownload.statusValue == DownloadStatus.QUEUED.name)
        ) {
            return existingDownload.statusValue != DownloadStatus.DOWNLOADED.name
        }

        val cachedChapter = chapterDao.getById(serverId, chapterId)
        val cachedSeries = seriesDao.getById(serverId, seriesId)
        val existingArchive = offlineCacheDao.getChapterArchive(serverId, chapterId)

        val resolvedSeriesName = cachedSeries?.name?.takeIf { it.isNotBlank() } ?: ""
        val resolvedTitle = fallbackTitle?.takeIf { it.isNotBlank() }
            ?: cachedChapter?.title?.takeIf { it.isNotBlank() }
            ?: "Chapter $chapterId"
        val resolvedPages = fallbackPages.takeIf { it > 0 }
            ?: cachedChapter?.pages?.takeIf { it > 0 }
            ?: existingArchive?.pageCount?.takeIf { it > 0 }
            ?: 0

        if (existingArchive != null && storageHelper.exists(existingArchive.filePath)) {
            if (!existingArchive.isPinned) {
                offlineCacheDao.promoteChapterArchiveToPinned(serverId, chapterId)
            }
            val finalPages = resolvedPages.takeIf { it > 0 } ?: existingArchive.pageCount
            offlineCacheDao.upsertChapterDownload(
                ChapterDownloadEntity(
                    serverId = serverId,
                    chapterId = chapterId,
                    seriesId = seriesId,
                    volumeId = volumeId,
                    seriesName = resolvedSeriesName,
                    chapterTitle = resolvedTitle,
                    statusValue = DownloadStatus.DOWNLOADED.name,
                    totalPages = finalPages,
                    downloadedPages = finalPages,
                    updatedAtEpochMs = clock(),
                ),
            )
            return false
        }

        jobsMutex.withLock { userCancelledChapters.remove(serverId to chapterId) }
        offlineCacheDao.upsertChapterDownload(
            ChapterDownloadEntity(
                serverId = serverId,
                chapterId = chapterId,
                seriesId = seriesId,
                volumeId = volumeId,
                seriesName = resolvedSeriesName,
                chapterTitle = resolvedTitle,
                statusValue = DownloadStatus.QUEUED.name,
                totalPages = resolvedPages,
                downloadedPages = 0,
                updatedAtEpochMs = clock(),
            ),
        )
        return true
    }

    private data class ResolvedChapterDownload(
        val entity: ChapterDownloadEntity,
        val format: ContentFormat,
    )

    private suspend fun executeQueuedChapter(
        entity: ChapterDownloadEntity,
        completedChapters: Int,
        totalChapters: Int,
        onProgressUpdate: suspend (DownloadNotificationState) -> Unit,
    ): ChapterOutcome {
        val serverId = entity.serverId
        val chapterId = entity.chapterId
        val key = serverId to chapterId
        val currentJob = currentCoroutineContext().job
        val previousJob = jobsMutex.withLock {
            if (userCancelledChapters.contains(key)) {
                return ChapterOutcome.SKIPPED_CANCELLED
            }
            activeJobs.put(key, currentJob)
        }
        previousJob?.cancel()

        return try {
            val resolved = resolveChapterMetadata(
                serverId = serverId,
                chapterId = chapterId,
                seriesId = entity.seriesId,
                volumeId = entity.volumeId,
                existingEntity = entity,
            )
            downloadSingleChapterBody(
                initialEntity = resolved.entity,
                format = resolved.format,
                completedChapters = completedChapters,
                totalChapters = totalChapters,
                onProgressUpdate = onProgressUpdate,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: UnauthenticatedException) {
            markChapterFailed(serverId, chapterId)
            ChapterOutcome.UNAUTHENTICATED
        } catch (e: IOException) {
            requeueChapter(serverId, chapterId)
            ChapterOutcome.TRANSIENT_FAILURE
        } catch (e: KavitaHttpException) {
            if (e.isTransientDownloadError()) {
                requeueChapter(serverId, chapterId)
                ChapterOutcome.TRANSIENT_FAILURE
            } else {
                markChapterFailed(serverId, chapterId)
                ChapterOutcome.PERMANENT_FAILURE
            }
        } catch (_: Throwable) {
            markChapterFailed(serverId, chapterId)
            ChapterOutcome.PERMANENT_FAILURE
        } finally {
            withContext(NonCancellable) {
                jobsMutex.withLock {
                    if (activeJobs[key] === currentJob) {
                        activeJobs.remove(key)
                    }
                }
            }
        }
    }

    private suspend fun resolveChapterMetadata(
        serverId: String,
        chapterId: Int,
        seriesId: Int,
        volumeId: Int,
        existingEntity: ChapterDownloadEntity?,
    ): ResolvedChapterDownload {
        val remoteInfo = runCatching {
            remoteDataSource.getChapterInfo(serverId, chapterId, includeDimensions = false)
        }.onFailure { error ->
            if (error is CancellationException) throw error
            if (error is UnauthenticatedException) throw error
        }.getOrNull()

        val cachedChapter = chapterDao.getById(serverId, chapterId)
        val cachedSeries = seriesDao.getById(serverId, seriesId)

        val resolvedSeriesId = remoteInfo?.seriesId?.takeIf { it > 0 } ?: seriesId
        val resolvedVolumeId = remoteInfo?.volumeId?.takeIf { it > 0 } ?: volumeId
        val resolvedSeriesName = remoteInfo?.seriesName?.takeIf { it.isNotBlank() }
            ?: cachedSeries?.name?.takeIf { it.isNotBlank() }
            ?: existingEntity?.seriesName.orEmpty()
        val resolvedChapterTitle = remoteInfo?.chapterTitle?.takeIf { it.isNotBlank() }
            ?: cachedChapter?.title?.takeIf { it.isNotBlank() }
            ?: remoteInfo?.fileName?.takeIf { it.isNotBlank() }
            ?: existingEntity?.chapterTitle?.takeIf { it.isNotBlank() }
            ?: "Chapter $chapterId"
        val format = remoteInfo?.seriesFormat?.let { ContentFormat.fromKavitaInt(it) }
            ?: cachedSeries?.formatValue?.let { ContentFormat.fromKavitaInt(it) }
            ?: ContentFormat.ARCHIVE
        val totalPages = remoteInfo?.pages?.takeIf { it > 0 }
            ?: cachedChapter?.pages?.takeIf { it > 0 }
            ?: existingEntity?.totalPages?.takeIf { it > 0 }
            ?: if (format == ContentFormat.EPUB) 1 else 0

        require(totalPages > 0) { "Cannot pin chapter $chapterId with 0 pages" }

        return ResolvedChapterDownload(
            entity = ChapterDownloadEntity(
                serverId = serverId,
                chapterId = chapterId,
                seriesId = resolvedSeriesId,
                volumeId = resolvedVolumeId,
                seriesName = resolvedSeriesName,
                chapterTitle = resolvedChapterTitle,
                statusValue = DownloadStatus.QUEUED.name,
                totalPages = totalPages,
                downloadedPages = 0,
                updatedAtEpochMs = clock(),
            ),
            format = format,
        )
    }

    private suspend fun downloadSingleChapterBody(
        initialEntity: ChapterDownloadEntity,
        format: ContentFormat,
        completedChapters: Int,
        totalChapters: Int,
        onProgressUpdate: suspend (DownloadNotificationState) -> Unit,
    ): ChapterOutcome {
        val serverId = initialEntity.serverId
        val chapterId = initialEntity.chapterId
        val totalPages = initialEntity.totalPages
        var downloadEntity = initialEntity.copy(
            statusValue = DownloadStatus.DOWNLOADING.name,
            updatedAtEpochMs = clock(),
        )
        offlineCacheDao.upsertChapterDownload(downloadEntity)

        onProgressUpdate(
            DownloadNotificationState(
                seriesName = downloadEntity.seriesName,
                chapterTitle = downloadEntity.chapterTitle,
                completedChapters = completedChapters,
                totalChapters = totalChapters,
                chapterProgressPercent = -1,
            ),
        )

        var lastProgressEmitMs = 0L
        var lastReportedPercent = -1

        val onArchiveProgress: suspend (Long, Long?) -> Unit = { downloadedBytes, totalBytes ->
            val now = clock()
            if (totalBytes != null && totalBytes > 0L) {
                val percent = ((downloadedBytes.toDouble() / totalBytes.toDouble()) * 100.0)
                    .roundToInt()
                    .coerceIn(0, 99)
                val shouldEmit = percent != lastReportedPercent &&
                    (percent - lastReportedPercent >= PROGRESS_PERCENT_STEP ||
                        now - lastProgressEmitMs >= PROGRESS_THROTTLE_MS)
                if (shouldEmit) {
                    lastReportedPercent = percent
                    lastProgressEmitMs = now
                    val proportionalPages = ((totalPages * percent) / 100)
                        .coerceIn(0, (totalPages - 1).coerceAtLeast(0))
                    if (proportionalPages != downloadEntity.downloadedPages) {
                        downloadEntity = downloadEntity.copy(
                            downloadedPages = proportionalPages,
                            updatedAtEpochMs = now,
                        )
                        offlineCacheDao.upsertChapterDownload(downloadEntity)
                    }
                    onProgressUpdate(
                        DownloadNotificationState(
                            seriesName = downloadEntity.seriesName,
                            chapterTitle = downloadEntity.chapterTitle,
                            completedChapters = completedChapters,
                            totalChapters = totalChapters,
                            chapterProgressPercent = percent,
                        ),
                    )
                }
            }
        }

        val archiveOutcome = when (format) {
            ContentFormat.PDF -> archiveDownloader.downloadChapterPdf(
                serverId = serverId,
                chapterId = chapterId,
                seriesId = downloadEntity.seriesId,
                volumeId = downloadEntity.volumeId,
                isPinned = true,
                rethrowTransientErrors = executeInlineWhenNoScheduler,
                onProgress = onArchiveProgress,
            )
            ContentFormat.EPUB -> archiveDownloader.downloadChapterEpub(
                serverId = serverId,
                chapterId = chapterId,
                seriesId = downloadEntity.seriesId,
                volumeId = downloadEntity.volumeId,
                isPinned = true,
                rethrowTransientErrors = executeInlineWhenNoScheduler,
                onProgress = onArchiveProgress,
            )
            else -> archiveDownloader.downloadChapterCbz(
                serverId = serverId,
                chapterId = chapterId,
                seriesId = downloadEntity.seriesId,
                volumeId = downloadEntity.volumeId,
                isPinned = true,
                onProgress = onArchiveProgress,
            )
        }

        if ((format == ContentFormat.PDF || format == ContentFormat.EPUB) &&
            archiveOutcome != ChapterArchiveDownloadOutcome.DOWNLOADED
        ) {
            markChapterFailed(serverId, chapterId)
            return ChapterOutcome.PERMANENT_FAILURE
        }

        if (archiveOutcome != ChapterArchiveDownloadOutcome.DOWNLOADED) {
            for (page in 0 until totalPages) {
                currentCoroutineContext().ensureActive()
                storageHelper.withPageLock(serverId, chapterId, page) {
                    val existing = offlineCacheDao.getPage(serverId, chapterId, page)
                    if (existing != null && storageHelper.exists(existing.filePath)) {
                        if (!existing.isPinned) {
                            offlineCacheDao.promotePageToPinned(serverId, chapterId, page)
                        }
                    } else {
                        val bytes = remoteDataSource.getReaderImage(serverId, chapterId, page)
                        val path = storageHelper.writePageBytes(serverId, chapterId, page, bytes)
                        storageHelper.upsertPageRecord(
                            serverId = serverId,
                            chapterId = chapterId,
                            pageNumber = page,
                            seriesId = downloadEntity.seriesId,
                            volumeId = downloadEntity.volumeId,
                            path = path,
                            isPinned = true,
                        )
                    }
                }
                val now = clock()
                downloadEntity = downloadEntity.copy(
                    downloadedPages = page + 1,
                    updatedAtEpochMs = now,
                )
                offlineCacheDao.upsertChapterDownload(downloadEntity)

                val percent = (((page + 1).toDouble() / totalPages.toDouble()) * 100.0)
                    .roundToInt()
                    .coerceIn(0, 100)
                if (now - lastProgressEmitMs >= PROGRESS_THROTTLE_MS || page == totalPages - 1) {
                    lastProgressEmitMs = now
                    onProgressUpdate(
                        DownloadNotificationState(
                            seriesName = downloadEntity.seriesName,
                            chapterTitle = downloadEntity.chapterTitle,
                            completedChapters = completedChapters,
                            totalChapters = totalChapters,
                            chapterProgressPercent = percent,
                        ),
                    )
                }
            }
        }

        val finalTotalPages = if (format == ContentFormat.EPUB) {
            offlineCacheDao.getChapterArchive(serverId, chapterId)?.pageCount?.takeIf { it > 0 } ?: totalPages
        } else {
            totalPages
        }
        offlineCacheDao.upsertChapterDownload(
            downloadEntity.copy(
                statusValue = DownloadStatus.DOWNLOADED.name,
                totalPages = finalTotalPages,
                downloadedPages = finalTotalPages,
                updatedAtEpochMs = clock(),
            ),
        )
        return ChapterOutcome.DOWNLOADED
    }

    private suspend fun markChapterFailed(serverId: String, chapterId: Int) {
        runCatching {
            val existing = offlineCacheDao.getChapterDownload(serverId, chapterId)
            if (existing != null && existing.statusValue != DownloadStatus.DOWNLOADED.name) {
                offlineCacheDao.upsertChapterDownload(
                    existing.copy(
                        statusValue = DownloadStatus.FAILED.name,
                        updatedAtEpochMs = clock(),
                    ),
                )
            }
        }
    }

    private suspend fun requeueChapter(serverId: String, chapterId: Int) {
        runCatching {
            val existing = offlineCacheDao.getChapterDownload(serverId, chapterId)
            if (existing != null && existing.statusValue != DownloadStatus.DOWNLOADED.name) {
                offlineCacheDao.upsertChapterDownload(
                    existing.copy(
                        statusValue = DownloadStatus.QUEUED.name,
                        updatedAtEpochMs = clock(),
                    ),
                )
            }
        }
    }

    private suspend fun resolveChaptersForVolume(serverId: String, volumeId: Int, seriesId: Int) =
        runCatching {
            val volumes = remoteDataSource.getVolumes(serverId, seriesId)
            val target = volumes.firstOrNull { it.id == volumeId }
            val chapters = target?.chapters.orEmpty().map { it.toEntity(serverId, volumeId, seriesId) }
            if (chapters.isNotEmpty()) {
                chapterDao.upsertAll(chapters)
            }
            chapters
        }.getOrNull()?.takeIf { it.isNotEmpty() }
            ?: chapterDao.getByVolumeId(serverId, volumeId)

    private suspend fun resolveChaptersForSeries(serverId: String, seriesId: Int) =
        runCatching {
            val detail = remoteDataSource.getSeriesDetail(serverId, seriesId)
            val volumeChapters = detail.volumes.flatMap { vol ->
                vol.chapters.map { it.toEntity(serverId, vol.id, seriesId) }
            }
            val looseChapters = detail.chapters.map { it.toEntity(serverId, it.volumeId, seriesId) }
            val specials = detail.specials.map { it.toEntity(serverId, it.volumeId, seriesId) }
            val storyline = detail.storylineChapters.map { it.toEntity(serverId, it.volumeId, seriesId) }
            val all = (volumeChapters + looseChapters + specials + storyline)
                .distinctBy { it.id }
            if (all.isNotEmpty()) {
                chapterDao.upsertAll(all)
            }
            all
        }.getOrNull()?.takeIf { it.isNotEmpty() }
            ?: chapterDao.getBySeriesId(serverId, seriesId)

    private enum class ChapterOutcome {
        DOWNLOADED,
        SKIPPED_CANCELLED,
        PERMANENT_FAILURE,
        TRANSIENT_FAILURE,
        UNAUTHENTICATED,
    }

    companion object {
        private const val PROGRESS_THROTTLE_MS = 250L
        private const val PROGRESS_PERCENT_STEP = 5
        private const val INITIAL_RETRY_DELAY_MS = 30_000L
        private const val MAX_RETRY_DELAY_MS = 300_000L
    }
}
