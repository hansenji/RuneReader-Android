package dev.vikingsen.runereader.data.offline

import dev.vikingsen.runereader.core.database.dao.OfflineCacheDao
import dev.vikingsen.runereader.core.database.entity.OfflineChapterArchiveEntity
import dev.vikingsen.runereader.core.database.entity.OfflinePageCacheEntity
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.BufferedSink
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import kotlin.time.Clock

internal class OfflineStorageHelper(
    private val storageProvider: AppStorageProvider,
    private val offlineCacheDao: OfflineCacheDao,
    private val preferencesManager: PreferencesManager,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val minFreeDiskSpaceBytes: Long = DEFAULT_MIN_FREE_DISK_SPACE_BYTES,
    private val usableSpaceProvider: () -> Long = {
        storageProvider.usableSpaceBytes(storageProvider.filesDir / OFFLINE_PAGES_DIR)
    },
) {
    private val fileSystem: FileSystem
        get() = storageProvider.fileSystem

    private val locksMutex = Mutex()
    private val pageLocks = mutableMapOf<String, Mutex>()
    private val chapterLocks = mutableMapOf<Pair<String, Int>, Mutex>()
    private val evictionMutex = Mutex()

    val offlineRootDir: Path
        get() = storageProvider.filesDir / OFFLINE_PAGES_DIR

    fun serverDir(serverId: String): Path = offlineRootDir / serverId

    fun chapterDir(serverId: String, chapterId: Int): Path = serverDir(serverId) / chapterId.toString()

    fun pagePath(serverId: String, chapterId: Int, pageNumber: Int): Path = chapterDir(serverId, chapterId) / pageNumber.toString()

    fun chapterArchivePath(serverId: String, chapterId: Int): Path = chapterDir(serverId, chapterId) / CHAPTER_ARCHIVE_FILE_NAME

    fun chapterPdfPath(serverId: String, chapterId: Int): Path = chapterDir(serverId, chapterId) / CHAPTER_PDF_FILE_NAME

    fun chapterEpubPath(serverId: String, chapterId: Int): Path = chapterDir(serverId, chapterId) / CHAPTER_EPUB_FILE_NAME

    fun exists(filePath: String): Boolean = runCatching {
        fileSystem.exists(filePath.toPath())
    }.getOrDefault(false)

    fun deleteFile(path: Path) {
        runCatching { fileSystem.delete(path) }
    }

    suspend fun <T> withPageLock(serverId: String, chapterId: Int, pageNumber: Int, block: suspend () -> T): T {
        val mutex = locksMutex.withLock {
            pageLocks.getOrPut("${serverId}_${chapterId}_$pageNumber") { Mutex() }
        }
        return mutex.withLock { block() }
    }

    suspend fun <T> withChapterLock(serverId: String, chapterId: Int, block: suspend () -> T): T {
        val mutex = locksMutex.withLock {
            chapterLocks.getOrPut(serverId to chapterId) { Mutex() }
        }
        return mutex.withLock { block() }
    }

    fun hasSufficientFreeSpace(incomingBytes: Long = 0L): Boolean {
        val usable = usableSpaceProvider()
        return usable - incomingBytes >= minFreeDiskSpaceBytes
    }

    fun writePageBytes(serverId: String, chapterId: Int, pageNumber: Int, bytes: ByteArray): Path {
        val dir = chapterDir(serverId, chapterId)
        fileSystem.createDirectories(dir)
        val target = pagePath(serverId, chapterId, pageNumber)
        val tmp = dir / "$pageNumber.tmp"
        try {
            fileSystem.write(tmp) {
                write(bytes)
            }
        } catch (t: Throwable) {
            runCatching { fileSystem.delete(tmp) }
            throw t
        }
        try {
            fileSystem.atomicMove(tmp, target)
        } catch (_: Throwable) {
            try {
                if (fileSystem.exists(target)) {
                    fileSystem.delete(target)
                }
                fileSystem.copy(tmp, target)
            } catch (t: Throwable) {
                runCatching { fileSystem.delete(target) }
                throw t
            } finally {
                runCatching { fileSystem.delete(tmp) }
            }
        }
        return target
    }

    suspend fun writeChapterArchive(
        serverId: String,
        chapterId: Int,
        writer: suspend (BufferedSink) -> Unit,
    ): Path = writeChapterFile(serverId, chapterId, CHAPTER_ARCHIVE_FILE_NAME, writer)

    suspend fun writeChapterPdf(
        serverId: String,
        chapterId: Int,
        writer: suspend (BufferedSink) -> Unit,
    ): Path = writeChapterFile(serverId, chapterId, CHAPTER_PDF_FILE_NAME, writer)

    suspend fun writeChapterEpub(
        serverId: String,
        chapterId: Int,
        writer: suspend (BufferedSink) -> Unit,
    ): Path = writeChapterFile(serverId, chapterId, CHAPTER_EPUB_FILE_NAME, writer)

    private suspend fun writeChapterFile(
        serverId: String,
        chapterId: Int,
        fileName: String,
        writer: suspend (BufferedSink) -> Unit,
    ): Path {
        val dir = chapterDir(serverId, chapterId)
        fileSystem.createDirectories(dir)
        val target = dir / fileName
        val tmp = dir / "$fileName.tmp"
        try {
            fileSystem.sink(tmp).buffer().use { sink ->
                writer(sink)
                sink.flush()
            }
        } catch (t: Throwable) {
            runCatching { fileSystem.delete(tmp) }
            throw t
        }
        try {
            fileSystem.atomicMove(tmp, target)
        } catch (_: Throwable) {
            try {
                if (fileSystem.exists(target)) {
                    fileSystem.delete(target)
                }
                fileSystem.copy(tmp, target)
            } catch (t: Throwable) {
                runCatching { fileSystem.delete(target) }
                throw t
            } finally {
                runCatching { fileSystem.delete(tmp) }
            }
        }
        return target
    }

    suspend fun upsertChapterArchiveRecord(
        serverId: String,
        chapterId: Int,
        seriesId: Int,
        volumeId: Int,
        path: Path,
        pageCount: Int,
        isPinned: Boolean,
    ) {
        val sizeBytes = runCatching { fileSystem.metadata(path).size ?: 0L }.getOrDefault(0L)
        offlineCacheDao.upsertChapterArchive(
            OfflineChapterArchiveEntity(
                serverId = serverId,
                chapterId = chapterId,
                seriesId = seriesId,
                volumeId = volumeId,
                filePath = path.toString(),
                sizeBytes = sizeBytes,
                pageCount = pageCount,
                lastAccessedAtEpochMs = clock(),
                isPinned = isPinned,
            ),
        )
    }

    suspend fun upsertPageRecord(
        serverId: String,
        chapterId: Int,
        pageNumber: Int,
        seriesId: Int,
        volumeId: Int,
        path: Path,
        isPinned: Boolean,
    ) {
        val sizeBytes = runCatching { fileSystem.metadata(path).size ?: 0L }.getOrDefault(0L)
        offlineCacheDao.upsertPage(
            OfflinePageCacheEntity(
                serverId = serverId,
                chapterId = chapterId,
                pageNumber = pageNumber,
                seriesId = seriesId,
                volumeId = volumeId,
                filePath = path.toString(),
                sizeBytes = sizeBytes,
                lastAccessedAtEpochMs = clock(),
                isPinned = isPinned,
            ),
        )
    }

    suspend fun evictUnpinnedToLimit() {
        evictionMutex.withLock {
            val limitMb = preferencesManager.getPreferences().prefetchCacheLimitMb.coerceAtLeast(0)
            val limitBytes = limitMb.toLong() * 1024L * 1024L
            var currentBytes = offlineCacheDao.sumUnpinnedCacheBytes()
            while (currentBytes > limitBytes || !hasSufficientFreeSpace()) {
                val oldestPages = offlineCacheDao.getOldestUnpinnedPages(limit = 50)
                val oldestArchives = offlineCacheDao.getOldestUnpinnedArchives(limit = 20)
                if (oldestPages.isEmpty() && oldestArchives.isEmpty()) break

                val candidates = buildList {
                    oldestPages.forEach { add(EvictionCandidate.Page(it)) }
                    oldestArchives.forEach { add(EvictionCandidate.Archive(it)) }
                }.sortedBy { it.lastAccessedAtEpochMs }

                var deletedAny = false
                for (candidate in candidates) {
                    val evictedBytes = when (candidate) {
                        is EvictionCandidate.Page -> {
                            val entry = candidate.entity
                            withPageLock(entry.serverId, entry.chapterId, entry.pageNumber) {
                                val fresh = offlineCacheDao.getPage(entry.serverId, entry.chapterId, entry.pageNumber)
                                if (fresh != null && !fresh.isPinned) {
                                    runCatching { fileSystem.delete(fresh.filePath.toPath()) }
                                    offlineCacheDao.deletePage(fresh.serverId, fresh.chapterId, fresh.pageNumber)
                                    fresh.sizeBytes
                                } else {
                                    null
                                }
                            }
                        }
                        is EvictionCandidate.Archive -> {
                            val entry = candidate.entity
                            withChapterLock(entry.serverId, entry.chapterId) {
                                val fresh = offlineCacheDao.getChapterArchive(entry.serverId, entry.chapterId)
                                if (fresh != null && !fresh.isPinned) {
                                    runCatching { fileSystem.delete(fresh.filePath.toPath()) }
                                    offlineCacheDao.deleteChapterArchive(fresh.serverId, fresh.chapterId)
                                    fresh.sizeBytes
                                } else {
                                    null
                                }
                            }
                        }
                    }
                    if (evictedBytes != null) {
                        deletedAny = true
                        currentBytes -= evictedBytes
                        if (currentBytes <= limitBytes && hasSufficientFreeSpace()) break
                    }
                }
                if (!deletedAny) break
                currentBytes = offlineCacheDao.sumUnpinnedCacheBytes()
            }
            cleanEmptyChapterDirs()
        }
    }

    suspend fun clearUnpinnedPrefetchCache() {
        evictionMutex.withLock {
            val unpinned = offlineCacheDao.getAllUnpinnedPages()
            for (entry in unpinned) {
                withPageLock(entry.serverId, entry.chapterId, entry.pageNumber) {
                    val fresh = offlineCacheDao.getPage(entry.serverId, entry.chapterId, entry.pageNumber)
                    if (fresh != null && !fresh.isPinned) {
                        runCatching { fileSystem.delete(fresh.filePath.toPath()) }
                        offlineCacheDao.deletePage(fresh.serverId, fresh.chapterId, fresh.pageNumber)
                    }
                }
            }
            val unpinnedArchives = offlineCacheDao.getAllUnpinnedArchives()
            for (entry in unpinnedArchives) {
                withChapterLock(entry.serverId, entry.chapterId) {
                    val fresh = offlineCacheDao.getChapterArchive(entry.serverId, entry.chapterId)
                    if (fresh != null && !fresh.isPinned) {
                        runCatching { fileSystem.delete(fresh.filePath.toPath()) }
                        offlineCacheDao.deleteChapterArchive(fresh.serverId, fresh.chapterId)
                    }
                }
            }
            cleanEmptyChapterDirs()
        }
    }

    fun deleteChapterDirectory(serverId: String, chapterId: Int) {
        runCatching { fileSystem.deleteRecursively(chapterDir(serverId, chapterId)) }
    }

    fun deleteServerDirectory(serverId: String) {
        runCatching { fileSystem.deleteRecursively(serverDir(serverId)) }
    }

    fun clearAllOfflinePages() {
        runCatching { fileSystem.deleteRecursively(offlineRootDir) }
    }

    private fun cleanEmptyChapterDirs() {
        val root = offlineRootDir
        if (!fileSystem.exists(root)) return
        runCatching {
            fileSystem.list(root).forEach { serverDir ->
                val isServerDir = runCatching { fileSystem.metadata(serverDir).isDirectory }.getOrDefault(false)
                if (isServerDir) {
                    runCatching {
                        fileSystem.list(serverDir).forEach { chapterDir ->
                            val isChapDir = runCatching { fileSystem.metadata(chapterDir).isDirectory }.getOrDefault(false)
                            if (isChapDir && runCatching { fileSystem.list(chapterDir).isEmpty() }.getOrDefault(false)) {
                                runCatching { fileSystem.delete(chapterDir) }
                            }
                        }
                    }
                    if (runCatching { fileSystem.list(serverDir).isEmpty() }.getOrDefault(false)) {
                        runCatching { fileSystem.delete(serverDir) }
                    }
                }
            }
        }
    }

    private sealed interface EvictionCandidate {
        val lastAccessedAtEpochMs: Long

        data class Page(val entity: OfflinePageCacheEntity) : EvictionCandidate {
            override val lastAccessedAtEpochMs: Long get() = entity.lastAccessedAtEpochMs
        }

        data class Archive(val entity: OfflineChapterArchiveEntity) : EvictionCandidate {
            override val lastAccessedAtEpochMs: Long get() = entity.lastAccessedAtEpochMs
        }
    }

    companion object {
        const val OFFLINE_PAGES_DIR = "offline_pages"
        const val CHAPTER_ARCHIVE_FILE_NAME = "chapter.cbz"
        const val CHAPTER_PDF_FILE_NAME = "chapter.pdf"
        const val CHAPTER_EPUB_FILE_NAME = "chapter.epub"
        const val DEFAULT_MIN_FREE_DISK_SPACE_BYTES: Long = 64L * 1024L * 1024L
    }
}
