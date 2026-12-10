package dev.vikingsen.runereader.data.sync

import dev.vikingsen.runereader.core.database.dao.ChapterDao
import dev.vikingsen.runereader.core.database.dao.ReadingProgressDao
import dev.vikingsen.runereader.core.database.entity.ReadingProgressEntity
import dev.vikingsen.runereader.core.model.ReadingProgress
import dev.vikingsen.runereader.core.network.KavitaRemoteDataSource
import dev.vikingsen.runereader.core.network.UnauthenticatedException
import dev.vikingsen.runereader.core.network.dto.ProgressDto
import dev.vikingsen.runereader.data.mapper.parseKavitaIsoEpochMs
import dev.vikingsen.runereader.data.mapper.toEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock

class ProgressSyncEngine(
    private val readingProgressDao: ReadingProgressDao,
    private val chapterDao: ChapterDao,
    private val remoteDataSource: KavitaRemoteDataSource,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val localDebounceMs: Long = 300L,
    private val remoteDebounceMs: Long = 1000L,
    private val syncScheduler: ProgressSyncScheduler = NoOpProgressSyncScheduler,
) {
    private val jobsMutex = Mutex()
    private val localJobs = mutableMapOf<String, Job>()
    private val remoteJobs = mutableMapOf<String, Job>()
    private val flushMutex = Mutex()

    suspend fun saveProgress(
        progress: ReadingProgress,
        immediate: Boolean = false,
    ) {
        val now = progress.updatedAtEpochMs.takeIf { it > 0L } ?: clock()
        val isCompleted = progress.isCompleted ||
            (progress.totalPages > 0 && progress.pageNum >= progress.totalPages - 1)

        if (progress.localComicId != null && progress.chapterId == null) {
            val key = ReadingProgressEntity.localKey(progress.localComicId!!)
            val entity = progress.copy(
                id = key,
                isCompleted = isCompleted,
            ).toEntity(isDirtyOverride = false, updatedAtOverride = now)

            jobsMutex.withLock { localJobs.remove(key) }?.cancel()
            if (immediate || isCompleted || localDebounceMs <= 0L) {
                readingProgressDao.upsert(entity)
            } else {
                val job = scope.launch {
                    delay(localDebounceMs)
                    readingProgressDao.upsert(entity)
                }
                jobsMutex.withLock { localJobs[key] = job }
            }
            return
        }

        val chapterId = progress.chapterId ?: return
        val key = ReadingProgressEntity.kavitaKey(chapterId)
        val entity = progress.copy(
            id = key,
            isCompleted = isCompleted,
        ).toEntity(isDirtyOverride = true, updatedAtOverride = now)

        jobsMutex.withLock {
            localJobs.remove(key)?.cancel()
            remoteJobs.remove(key)?.cancel()
        }

        if (immediate || isCompleted) {
            persistLocalKavitaProgress(entity)
            syncSingleToRemote(entity)
        } else {
            if (localDebounceMs <= 0L) {
                persistLocalKavitaProgress(entity)
            } else {
                val job = scope.launch {
                    delay(localDebounceMs)
                    persistLocalKavitaProgress(entity)
                }
                jobsMutex.withLock { localJobs[key] = job }
            }

            if (remoteDebounceMs <= 0L) {
                syncSingleToRemote(entity)
            } else {
                val job = scope.launch {
                    delay(remoteDebounceMs)
                    syncSingleToRemote(entity)
                }
                jobsMutex.withLock { remoteJobs[key] = job }
            }
        }
    }

    suspend fun flushDirtyProgress(): Result<Int> = flushMutex.withLock {
        val dirtyList = readingProgressDao.getDirtyProgress()
        var flushed = 0
        for (row in dirtyList) {
            val chapterId = row.chapterId ?: continue
            try {
                remoteDataSource.saveProgress(row.toProgressDto(chapterId))
                val current = readingProgressDao.getById(row.id)
                if (current != null && current.updatedAtEpochMs == row.updatedAtEpochMs) {
                    readingProgressDao.markClean(row.id)
                }
                flushed++
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                return@withLock Result.failure(t)
            }
        }
        Result.success(flushed)
    }

    suspend fun resolveProgressOnChapterOpen(
        chapterId: Int,
        seriesId: Int,
        volumeId: Int,
        libraryId: Int,
        totalPages: Int,
    ) {
        val local = readingProgressDao.getByChapterId(chapterId)
        if (local != null && local.isDirty) {
            val flushResult = flushDirtyProgress()
            val refreshedLocal = readingProgressDao.getByChapterId(chapterId) ?: local
            val server = runCatching { remoteDataSource.getProgress(chapterId) }.getOrNull()
            if (flushResult.isSuccess && !refreshedLocal.isDirty) {
                if (server != null) {
                    val serverModifiedMs = parseKavitaIsoEpochMs(server.lastModifiedUtc)
                    if (serverModifiedMs > refreshedLocal.updatedAtEpochMs) {
                        upsertServerProgress(
                            server = server,
                            chapterId = chapterId,
                            seriesId = seriesId,
                            volumeId = volumeId,
                            libraryId = libraryId,
                            totalPages = totalPages,
                            serverModifiedMs = serverModifiedMs,
                        )
                    }
                }
            } else if (server != null) {
                val serverModifiedMs = parseKavitaIsoEpochMs(server.lastModifiedUtc)
                if (serverModifiedMs > local.updatedAtEpochMs) {
                    upsertServerProgress(
                        server = server,
                        chapterId = chapterId,
                        seriesId = seriesId,
                        volumeId = volumeId,
                        libraryId = libraryId,
                        totalPages = totalPages,
                        serverModifiedMs = serverModifiedMs,
                    )
                }
            }
            return
        }

        val server = runCatching { remoteDataSource.getProgress(chapterId) }.getOrNull() ?: return
        val serverModifiedMs = parseKavitaIsoEpochMs(server.lastModifiedUtc)
        upsertServerProgress(
            server = server,
            chapterId = chapterId,
            seriesId = seriesId,
            volumeId = volumeId,
            libraryId = libraryId,
            totalPages = totalPages,
            serverModifiedMs = serverModifiedMs,
        )
    }

    private suspend fun upsertServerProgress(
        server: ProgressDto,
        chapterId: Int,
        seriesId: Int,
        volumeId: Int,
        libraryId: Int,
        totalPages: Int,
        serverModifiedMs: Long,
    ) {
        val pageNum = server.pageNum.coerceAtLeast(0)
        val completed = totalPages > 0 && pageNum >= totalPages - 1
        readingProgressDao.upsert(
            ReadingProgressEntity(
                id = ReadingProgressEntity.kavitaKey(chapterId),
                chapterId = chapterId,
                seriesId = server.seriesId.takeIf { it > 0 } ?: seriesId,
                volumeId = server.volumeId.takeIf { it > 0 } ?: volumeId,
                libraryId = server.libraryId.takeIf { it > 0 } ?: libraryId,
                pageNum = pageNum,
                totalPages = totalPages,
                locator = server.bookScrollId,
                updatedAtEpochMs = serverModifiedMs.takeIf { it > 0L } ?: clock(),
                isDirty = false,
                isCompleted = completed,
            ),
        )
    }

    private suspend fun persistLocalKavitaProgress(entity: ReadingProgressEntity) {
        readingProgressDao.upsert(entity)
        val chapterId = entity.chapterId ?: return
        chapterDao.updatePagesRead(
            chapterId = chapterId,
            pagesRead = entity.effectiveKavitaPagesRead(),
            updatedAtEpochMs = entity.updatedAtEpochMs,
        )
    }

    private suspend fun syncSingleToRemote(entity: ReadingProgressEntity) {
        val chapterId = entity.chapterId ?: return
        try {
            remoteDataSource.saveProgress(entity.toProgressDto(chapterId))
            val current = readingProgressDao.getById(entity.id)
            if (current != null && current.updatedAtEpochMs == entity.updatedAtEpochMs) {
                readingProgressDao.markClean(entity.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            // Keep isDirty = true in Room and schedule WorkManager retry when network returns
            if (t !is UnauthenticatedException) {
                syncScheduler.scheduleSync()
            }
        }
    }

    private fun ReadingProgressEntity.effectiveKavitaPagesRead(): Int =
        if (isCompleted && totalPages > 0) totalPages else pageNum

    private fun ReadingProgressEntity.toProgressDto(resolvedChapterId: Int): ProgressDto = ProgressDto(
        chapterId = resolvedChapterId,
        pageNum = effectiveKavitaPagesRead(),
        volumeId = volumeId ?: 0,
        seriesId = seriesId ?: 0,
        libraryId = libraryId ?: 0,
        bookScrollId = sanitizeBookScrollIdForKavita(locator),
    )

    companion object {
        private const val LOCAL_EPUB_LOCATOR_PREFIX = "epub:v1:"

        /**
         * Maps our Room `ReadingProgressEntity.locator` to Kavita's `ProgressDto.bookScrollId`.
         *
         * Convention:
         * - Combined EPUB locator `"epub:v1:<spine>:<block>:<char>|<kavitaScrollId>"`:
         *   Room keeps the full string so local resume has exact block/char precision, while Kavita
         *   receives only the `<kavitaScrollId>` suffix after `|` (or `null` if blank).
         * - Local-only EPUB locator `"epub:v1:<spine>:<block>:<char>"` (no `|`):
         *   Never send our proprietary `epub:v1:...` string to Kavita; send `null`.
         * - Any other non-blank locator (e.g., raw Kavita XPath / `id(...)`): send as-is.
         */
        internal fun sanitizeBookScrollIdForKavita(locator: String?): String? {
            if (locator.isNullOrBlank()) return null
            val pipeIndex = locator.indexOf('|')
            if (pipeIndex >= 0) {
                return locator.substring(pipeIndex + 1).trim().takeIf { it.isNotEmpty() }
            }
            if (locator.startsWith(LOCAL_EPUB_LOCATOR_PREFIX)) {
                return null
            }
            return locator.trim().takeIf { it.isNotEmpty() }
        }
    }
}
