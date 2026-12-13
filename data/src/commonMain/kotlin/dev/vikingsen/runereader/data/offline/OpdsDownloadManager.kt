package dev.vikingsen.runereader.data.offline

import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.OpdsAcquisition
import dev.vikingsen.runereader.core.model.OpdsEntry
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.domain.repository.OpdsRepository
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.encodeUtf8

internal data class OpdsDownloadTask(
    val id: String,
    val catalogId: String,
    val entry: OpdsEntry,
    val acquisition: OpdsAcquisition,
    val status: DownloadStatus,
    val progressFraction: Float? = null,
    val localComicId: Long? = null,
    val errorMessage: String? = null,
    val updatedAtEpochMs: Long = 0L,
) {
    val format: ContentFormat?
        get() = acquisition.format
}

/**
 * Manages background OPDS book downloads and integrates with [PinnedDownloadScheduler] /
 * [PinnedDownloadManager] so OPDS acquisitions run through the same foreground-service &
 * Wi-Fi-constraint pipeline as Kavita pinned chapters on Android, and run asynchronously
 * on an application-scoped coroutine scope on Desktop/JVM.
 */
internal class OpdsDownloadManager(
    private val opdsRepository: OpdsRepository,
    private val preferencesManager: PreferencesManager? = null,
    private val downloadScheduler: PinnedDownloadScheduler = NoOpPinnedDownloadScheduler,
    private val executeInlineWhenNoScheduler: Boolean = downloadScheduler === NoOpPinnedDownloadScheduler,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val backgroundScope = CoroutineScope(SupervisorJob() + dispatcher)
    private val queueMutex = Mutex()
    private val jobsMutex = Mutex()
    private val activeJobs = mutableMapOf<String, Job>()
    private val userCancelledTasks = mutableSetOf<String>()
    private var localDrainJob: Job? = null

    private val _downloads = MutableStateFlow<List<OpdsDownloadTask>>(emptyList())
    val downloads: StateFlow<List<OpdsDownloadTask>> = _downloads.asStateFlow()

    suspend fun enqueue(
        catalogId: String,
        entry: OpdsEntry,
        acquisition: OpdsAcquisition,
    ): Result<String> {
        if (!acquisition.isSupported) {
            return Result.failure(IllegalArgumentException("Unsupported format: ${acquisition.formatLabel}"))
        }
        val taskId = taskIdFor(catalogId, acquisition.href)
        val existing = _downloads.value.firstOrNull { it.id == taskId }
        if (existing != null && (existing.status == DownloadStatus.QUEUED || existing.status == DownloadStatus.DOWNLOADING)) {
            return Result.success(taskId)
        }

        val queuedTask = OpdsDownloadTask(
            id = taskId,
            catalogId = catalogId,
            entry = entry,
            acquisition = acquisition,
            status = DownloadStatus.QUEUED,
            progressFraction = null,
            localComicId = null,
            errorMessage = null,
            updatedAtEpochMs = clock(),
        )
        upsertTask(queuedTask)

        if (executeInlineWhenNoScheduler) {
            launchLocalDrain()
        } else {
            val wifiOnly = preferencesManager?.getPreferences()?.downloadsWifiOnly ?: false
            downloadScheduler.scheduleDownloads(wifiOnly = wifiOnly)
        }

        return Result.success(taskId)
    }

    fun hasPendingDownloads(): Boolean = _downloads.value.any {
        it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING
    }

    suspend fun processPendingDownloads(
        onProgressUpdate: suspend (DownloadNotificationState) -> Unit = {},
    ): DownloadQueueOutcome = withContext(dispatcher) {
        queueMutex.withLock {
            val initialPending = _downloads.value.filter {
                it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING
            }
            if (initialPending.isEmpty()) {
                return@withLock DownloadQueueOutcome.COMPLETED
            }

            var completedInBatch = 0
            val seenIds = initialPending.map { it.id }.toMutableSet()

            while (true) {
                currentCoroutineContext().ensureActive()
                val pending = _downloads.value.filter {
                    it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING
                }
                if (pending.isEmpty()) {
                    return@withLock DownloadQueueOutcome.COMPLETED
                }
                pending.forEach { seenIds.add(it.id) }
                val totalTasks = maxOf(seenIds.size, completedInBatch + pending.size)
                val next = pending.first()

                val catalogName = preferencesManager?.getOpdsCatalog(next.catalogId)?.name ?: "OPDS"
                upsertTask(
                    next.copy(
                        status = DownloadStatus.DOWNLOADING,
                        progressFraction = null,
                        updatedAtEpochMs = clock(),
                    ),
                )
                onProgressUpdate(
                    DownloadNotificationState(
                        seriesName = catalogName,
                        chapterTitle = next.entry.title,
                        completedChapters = completedInBatch,
                        totalChapters = totalTasks,
                        chapterProgressPercent = -1,
                    ),
                )

                try {
                    val result = coroutineScope {
                        val deferred = async {
                            opdsRepository.downloadAndImport(
                                catalogId = next.catalogId,
                                entry = next.entry,
                                acquisition = next.acquisition,
                                onProgress = { fraction ->
                                    updateTaskProgress(next.id, fraction)
                                },
                            )
                        }
                        jobsMutex.withLock { activeJobs[next.id] = deferred }
                        try {
                            deferred.await()
                        } finally {
                            jobsMutex.withLock { activeJobs.remove(next.id) }
                        }
                    }

                    result.fold(
                        onSuccess = { comic ->
                            upsertTask(
                                next.copy(
                                    status = DownloadStatus.DOWNLOADED,
                                    progressFraction = 1f,
                                    localComicId = comic.id,
                                    errorMessage = null,
                                    updatedAtEpochMs = clock(),
                                ),
                            )
                            completedInBatch++
                            onProgressUpdate(
                                DownloadNotificationState(
                                    seriesName = catalogName,
                                    chapterTitle = next.entry.title,
                                    completedChapters = completedInBatch,
                                    totalChapters = totalTasks,
                                    chapterProgressPercent = 100,
                                ),
                            )
                        },
                        onFailure = { error ->
                            upsertTask(
                                next.copy(
                                    status = DownloadStatus.FAILED,
                                    errorMessage = error.message ?: "Download failed",
                                    updatedAtEpochMs = clock(),
                                ),
                            )
                            completedInBatch++
                        },
                    )
                } catch (e: CancellationException) {
                    val wasUserCancelled = jobsMutex.withLock { userCancelledTasks.remove(next.id) }
                    if (wasUserCancelled) {
                        removeTask(next.id)
                    } else if (!currentCoroutineContext().isActive) {
                        // Worker cancelled by OS/WorkManager: keep queued so it resumes later
                        upsertTask(
                            next.copy(
                                status = DownloadStatus.QUEUED,
                                updatedAtEpochMs = clock(),
                            ),
                        )
                        throw e
                    }
                }
            }
            @Suppress("UNREACHABLE_CODE")
            DownloadQueueOutcome.COMPLETED
        }
    }

    suspend fun cancel(taskId: String) {
        val jobToCancel = jobsMutex.withLock {
            userCancelledTasks.add(taskId)
            activeJobs.remove(taskId)
        }
        removeTask(taskId)
        jobToCancel?.cancel()
    }

    suspend fun cancelAllPending() {
        val pendingIds = _downloads.value
            .filter { it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING }
            .map { it.id }
        val jobsToCancel = jobsMutex.withLock {
            pendingIds.forEach { userCancelledTasks.add(it) }
            activeJobs.keys.forEach { userCancelledTasks.add(it) }
            val jobs = activeJobs.values.toList()
            activeJobs.clear()
            jobs
        }
        _downloads.update { list -> list.filterNot { it.id in pendingIds } }
        jobsToCancel.forEach { it.cancel() }
    }

    suspend fun dismiss(taskId: String) {
        val current = _downloads.value.firstOrNull { it.id == taskId } ?: return
        if (current.status == DownloadStatus.QUEUED || current.status == DownloadStatus.DOWNLOADING) {
            cancel(taskId)
        } else {
            removeTask(taskId)
        }
    }

    private fun launchLocalDrain() {
        if (localDrainJob?.isActive == true) return
        localDrainJob = backgroundScope.launch {
            processPendingDownloads()
        }
    }

    private fun upsertTask(task: OpdsDownloadTask) {
        _downloads.update { current ->
            val filtered = current.filterNot { it.id == task.id }
            (listOf(task) + filtered).sortedByDescending { it.updatedAtEpochMs }
        }
    }

    private fun updateTaskProgress(taskId: String, fraction: Float?) {
        val clamped = fraction?.coerceIn(0f, 1f)
        _downloads.update { current ->
            current.map { task ->
                if (task.id == taskId && task.status == DownloadStatus.DOWNLOADING) {
                    task.copy(progressFraction = clamped)
                } else {
                    task
                }
            }
        }
    }

    private fun removeTask(taskId: String) {
        _downloads.update { current -> current.filterNot { it.id == taskId } }
    }

    companion object {
        fun taskIdFor(catalogId: String, acquisitionHref: String): String {
            val hash = "$catalogId|$acquisitionHref".encodeUtf8().sha256().hex().take(16)
            return "opds:$catalogId:$hash"
        }

        internal fun progressPercent(fraction: Float?): Int =
            fraction?.let { (it * 100f).roundToInt().coerceIn(0, 100) } ?: -1
    }
}
