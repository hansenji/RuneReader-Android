package dev.vikingsen.runereader.data.offline

import android.content.Context
import dev.vikingsen.runereader.core.database.dao.OfflineCacheDao
import dev.vikingsen.runereader.core.database.entity.OfflinePageCacheEntity
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import java.util.concurrent.ConcurrentHashMap

internal class OfflineStorageHelper(
    private val storageProvider: AppStorageProvider,
    private val offlineCacheDao: OfflineCacheDao,
    private val preferencesManager: PreferencesManager,
    private val clock: () -> Long = System::currentTimeMillis,
    private val minFreeDiskSpaceBytes: Long = DEFAULT_MIN_FREE_DISK_SPACE_BYTES,
    private val usableSpaceProvider: () -> Long = {
        storageProvider.usableSpaceBytes(storageProvider.filesDir / OFFLINE_PAGES_DIR)
    },
) {
    constructor(
        context: Context,
        offlineCacheDao: OfflineCacheDao,
        preferencesManager: PreferencesManager,
        clock: () -> Long = System::currentTimeMillis,
        minFreeDiskSpaceBytes: Long = DEFAULT_MIN_FREE_DISK_SPACE_BYTES,
        usableSpaceProvider: (() -> Long)? = null,
    ) : this(
        storageProvider = AndroidAppStorageProvider(context),
        offlineCacheDao = offlineCacheDao,
        preferencesManager = preferencesManager,
        clock = clock,
        minFreeDiskSpaceBytes = minFreeDiskSpaceBytes,
        usableSpaceProvider = usableSpaceProvider ?: {
            val provider = AndroidAppStorageProvider(context)
            provider.usableSpaceBytes(provider.filesDir / OFFLINE_PAGES_DIR)
        },
    )

    private val fileSystem: FileSystem
        get() = storageProvider.fileSystem

    private val pageLocks = ConcurrentHashMap<String, Mutex>()
    private val evictionMutex = Mutex()

    val offlineRootDir: Path
        get() = storageProvider.filesDir / OFFLINE_PAGES_DIR

    fun chapterDir(chapterId: Int): Path = offlineRootDir / chapterId.toString()

    fun pagePath(chapterId: Int, pageNumber: Int): Path = chapterDir(chapterId) / pageNumber.toString()

    fun exists(filePath: String): Boolean = runCatching {
        fileSystem.exists(filePath.toPath())
    }.getOrDefault(false)

    suspend fun <T> withPageLock(chapterId: Int, pageNumber: Int, block: suspend () -> T): T {
        val mutex = pageLocks.computeIfAbsent("${chapterId}_$pageNumber") { Mutex() }
        return mutex.withLock { block() }
    }

    fun hasSufficientFreeSpace(incomingBytes: Long = 0L): Boolean {
        val usable = usableSpaceProvider()
        return usable - incomingBytes >= minFreeDiskSpaceBytes
    }

    fun writePageBytes(chapterId: Int, pageNumber: Int, bytes: ByteArray): Path {
        val dir = chapterDir(chapterId)
        fileSystem.createDirectories(dir)
        val target = pagePath(chapterId, pageNumber)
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

    suspend fun upsertPageRecord(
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
                val oldest = offlineCacheDao.getOldestUnpinnedPages(limit = 50)
                if (oldest.isEmpty()) break
                var deletedAny = false
                for (entry in oldest) {
                    val evictedBytes = withPageLock(entry.chapterId, entry.pageNumber) {
                        val fresh = offlineCacheDao.getPage(entry.chapterId, entry.pageNumber)
                        if (fresh != null && !fresh.isPinned) {
                            runCatching { fileSystem.delete(fresh.filePath.toPath()) }
                            offlineCacheDao.deletePage(fresh.chapterId, fresh.pageNumber)
                            fresh.sizeBytes
                        } else {
                            null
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
        }
    }

    suspend fun clearUnpinnedPrefetchCache() {
        evictionMutex.withLock {
            val unpinned = offlineCacheDao.getAllUnpinnedPages()
            for (entry in unpinned) {
                withPageLock(entry.chapterId, entry.pageNumber) {
                    val fresh = offlineCacheDao.getPage(entry.chapterId, entry.pageNumber)
                    if (fresh != null && !fresh.isPinned) {
                        runCatching { fileSystem.delete(fresh.filePath.toPath()) }
                        offlineCacheDao.deletePage(fresh.chapterId, fresh.pageNumber)
                    }
                }
            }
            cleanEmptyChapterDirs()
        }
    }

    fun deleteChapterDirectory(chapterId: Int) {
        runCatching { fileSystem.deleteRecursively(chapterDir(chapterId)) }
    }

    fun clearAllOfflinePages() {
        runCatching { fileSystem.deleteRecursively(offlineRootDir) }
    }

    private fun cleanEmptyChapterDirs() {
        val root = offlineRootDir
        if (!fileSystem.exists(root)) return
        runCatching {
            fileSystem.list(root).forEach { dir ->
                val isDir = runCatching { fileSystem.metadata(dir).isDirectory }.getOrDefault(false)
                if (isDir && runCatching { fileSystem.list(dir).isEmpty() }.getOrDefault(false)) {
                    runCatching { fileSystem.delete(dir) }
                }
            }
        }
    }

    companion object {
        const val OFFLINE_PAGES_DIR = "offline_pages"
        const val DEFAULT_MIN_FREE_DISK_SPACE_BYTES: Long = 64L * 1024L * 1024L
    }
}
