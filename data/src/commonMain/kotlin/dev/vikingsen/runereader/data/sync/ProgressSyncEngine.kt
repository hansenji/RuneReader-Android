package dev.vikingsen.runereader.data.sync

import dev.vikingsen.runereader.core.database.dao.ChapterDao
import dev.vikingsen.runereader.core.database.dao.ReadingProgressDao
import dev.vikingsen.runereader.core.database.entity.ReadingProgressEntity
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID
import dev.vikingsen.runereader.core.model.ReadingProgress
import dev.vikingsen.runereader.core.network.KavitaRemoteDataSource
import dev.vikingsen.runereader.core.network.UnauthenticatedException
import dev.vikingsen.runereader.core.network.dto.ProgressDto
import dev.vikingsen.runereader.data.mapper.parseKavitaIsoEpochMs
import dev.vikingsen.runereader.data.mapper.toEntity
import dev.vikingsen.runereader.domain.repository.KosyncRepository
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
    private val kosyncRepository: KosyncRepository? = null,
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
            val localComicId = progress.localComicId!!
            val key = ReadingProgressEntity.localKey(localComicId)
            val kosyncEnabled = kosyncRepository?.isSyncEnabledForBook(localComicId) == true
            val entity = progress.copy(
                id = key,
                serverId = null,
                isCompleted = isCompleted,
            ).toEntity(isDirtyOverride = kosyncEnabled, updatedAtOverride = now)

            jobsMutex.withLock {
                localJobs.remove(key)?.cancel()
                remoteJobs.remove(key)?.cancel()
            }
            if (immediate || isCompleted) {
                readingProgressDao.upsert(entity)
                if (kosyncEnabled) {
                    syncSingleLocalToKosync(entity)
                }
            } else {
                if (localDebounceMs <= 0L) {
                    readingProgressDao.upsert(entity)
                } else {
                    val job = scope.launch {
                        delay(localDebounceMs)
                        readingProgressDao.upsert(entity)
                    }
                    jobsMutex.withLock { localJobs[key] = job }
                }

                if (kosyncEnabled) {
                    if (remoteDebounceMs <= 0L) {
                        syncSingleLocalToKosync(entity)
                    } else {
                        val job = scope.launch {
                            delay(remoteDebounceMs)
                            syncSingleLocalToKosync(entity)
                        }
                        jobsMutex.withLock { remoteJobs[key] = job }
                    }
                }
            }
            return
        }

        val chapterId = progress.chapterId ?: return
        val serverId = progress.serverId ?: DEFAULT_LEGACY_SERVER_ID
        val key = ReadingProgressEntity.kavitaKey(serverId, chapterId)
        val entity = progress.copy(
            id = key,
            serverId = serverId,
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

    suspend fun flushDirtyProgress(serverId: String? = null): Result<Int> = flushMutex.withLock {
        val dirtyList = if (serverId != null) {
            readingProgressDao.getDirtyProgressForServer(serverId)
        } else {
            readingProgressDao.getDirtyProgress()
        }
        var flushed = 0
        var firstError: Throwable? = null
        val failedServers = mutableSetOf<String>()
        for (row in dirtyList) {
            val chapterId = row.chapterId ?: continue
            val rowServerId = row.serverId ?: DEFAULT_LEGACY_SERVER_ID
            if (rowServerId in failedServers) continue
            try {
                remoteDataSource.saveProgress(rowServerId, row.toProgressDto(chapterId))
                val current = readingProgressDao.getById(row.id)
                if (current != null && current.updatedAtEpochMs == row.updatedAtEpochMs) {
                    readingProgressDao.markClean(row.id)
                }
                flushed++
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                failedServers.add(rowServerId)
                if (firstError == null) firstError = t
            }
        }
        if (serverId == null && kosyncRepository != null) {
            val kosyncResult = kosyncRepository.flushDirtyLocalProgress()
            kosyncResult.fold(
                onSuccess = { count -> flushed += count },
                onFailure = { err -> if (firstError == null) firstError = err },
            )
        }
        if (firstError != null && (serverId != null || flushed == 0)) {
            Result.failure(firstError)
        } else {
            Result.success(flushed)
        }
    }

    suspend fun resolveProgressOnChapterOpen(
        serverId: String,
        chapterId: Int,
        seriesId: Int,
        volumeId: Int,
        libraryId: Int,
        totalPages: Int,
    ) {
        val local = readingProgressDao.getByChapterId(serverId, chapterId)
        if (local != null && local.isDirty) {
            val flushResult = flushDirtyProgress(serverId)
            val refreshedLocal = readingProgressDao.getByChapterId(serverId, chapterId) ?: local
            val server = runCatching { remoteDataSource.getProgress(serverId, chapterId) }.getOrNull()
            if (flushResult.isSuccess && !refreshedLocal.isDirty) {
                if (server != null) {
                    val serverModifiedMs = parseKavitaIsoEpochMs(server.lastModifiedUtc)
                    if (serverModifiedMs > refreshedLocal.updatedAtEpochMs) {
                        upsertServerProgress(
                            serverId = serverId,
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
                        serverId = serverId,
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

        val server = runCatching { remoteDataSource.getProgress(serverId, chapterId) }.getOrNull() ?: return
        val serverModifiedMs = parseKavitaIsoEpochMs(server.lastModifiedUtc)
        upsertServerProgress(
            serverId = serverId,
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
        serverId: String,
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
                id = ReadingProgressEntity.kavitaKey(serverId, chapterId),
                serverId = serverId,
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
        val serverId = entity.serverId ?: DEFAULT_LEGACY_SERVER_ID
        chapterDao.updatePagesRead(
            serverId = serverId,
            chapterId = chapterId,
            pagesRead = entity.effectiveKavitaPagesRead(),
            updatedAtEpochMs = entity.updatedAtEpochMs,
        )
    }

    private suspend fun syncSingleLocalToKosync(entity: ReadingProgressEntity) {
        val localComicId = entity.localComicId ?: return
        val repo = kosyncRepository ?: return
        try {
            repo.pushLocalProgress(
                localComicId = localComicId,
                pageNum = entity.pageNum,
                totalPages = entity.totalPages,
                locator = entity.locator,
            ).getOrThrow()
            val current = readingProgressDao.getById(entity.id)
            if (current != null && current.updatedAtEpochMs == entity.updatedAtEpochMs) {
                readingProgressDao.markClean(entity.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            syncScheduler.scheduleSync()
        }
    }

    private suspend fun syncSingleToRemote(entity: ReadingProgressEntity) {
        val chapterId = entity.chapterId ?: return
        val serverId = entity.serverId ?: DEFAULT_LEGACY_SERVER_ID
        try {
            remoteDataSource.saveProgress(serverId, entity.toProgressDto(chapterId))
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
