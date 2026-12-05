package dev.vikingsen.runereader.data.offline

import android.content.Context
import dev.vikingsen.runereader.core.database.dao.OfflineCacheDao
import dev.vikingsen.runereader.core.database.entity.OfflinePageCacheEntity
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

internal class OfflineStorageHelper(
    private val context: Context,
    private val offlineCacheDao: OfflineCacheDao,
    private val preferencesManager: PreferencesManager,
    private val clock: () -> Long = System::currentTimeMillis,
    private val minFreeDiskSpaceBytes: Long = DEFAULT_MIN_FREE_DISK_SPACE_BYTES,
    private val usableSpaceProvider: () -> Long = {
        val root = File(context.filesDir, "offline_pages")
        (if (root.exists()) root else context.filesDir).usableSpace
    },
) {
    private val pageLocks = ConcurrentHashMap<String, Mutex>()
    private val evictionMutex = Mutex()

    val offlineRootDir: File
        get() = File(context.filesDir, "offline_pages")

    fun chapterDir(chapterId: Int): File = File(offlineRootDir, chapterId.toString())

    fun pageFile(chapterId: Int, pageNumber: Int): File = File(chapterDir(chapterId), pageNumber.toString())

    suspend fun <T> withPageLock(chapterId: Int, pageNumber: Int, block: suspend () -> T): T {
        val mutex = pageLocks.computeIfAbsent("${chapterId}_$pageNumber") { Mutex() }
        return mutex.withLock { block() }
    }

    fun hasSufficientFreeSpace(incomingBytes: Long = 0L): Boolean {
        val usable = usableSpaceProvider()
        return usable - incomingBytes >= minFreeDiskSpaceBytes
    }

    fun writePageBytes(chapterId: Int, pageNumber: Int, bytes: ByteArray): File {
        val dir = chapterDir(chapterId)
        if (!dir.exists() && !dir.mkdirs() && !dir.isDirectory) {
            throw IOException("Failed to create offline chapter directory: ${dir.path}")
        }
        val target = pageFile(chapterId, pageNumber)
        val tmp = File(dir, "$pageNumber.tmp")
        try {
            tmp.writeBytes(bytes)
        } catch (t: Throwable) {
            runCatching { tmp.delete() }
            throw t
        }
        if (target.exists() && !target.delete()) {
            tmp.delete()
            throw IOException("Failed to replace offline page file: ${target.path}")
        }
        if (!tmp.renameTo(target)) {
            try {
                tmp.copyTo(target, overwrite = true)
            } catch (t: Throwable) {
                runCatching { target.delete() }
                throw t
            } finally {
                runCatching { tmp.delete() }
            }
        }
        return target
    }

    suspend fun upsertPageRecord(
        chapterId: Int,
        pageNumber: Int,
        seriesId: Int,
        volumeId: Int,
        file: File,
        isPinned: Boolean,
    ) {
        offlineCacheDao.upsertPage(
            OfflinePageCacheEntity(
                chapterId = chapterId,
                pageNumber = pageNumber,
                seriesId = seriesId,
                volumeId = volumeId,
                filePath = file.absolutePath,
                sizeBytes = file.length(),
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
                            runCatching { File(fresh.filePath).delete() }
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
                        runCatching { File(fresh.filePath).delete() }
                        offlineCacheDao.deletePage(fresh.chapterId, fresh.pageNumber)
                    }
                }
            }
            cleanEmptyChapterDirs()
        }
    }

    fun deleteChapterDirectory(chapterId: Int) {
        runCatching { chapterDir(chapterId).deleteRecursively() }
    }

    private fun cleanEmptyChapterDirs() {
        val root = offlineRootDir
        if (!root.exists()) return
        root.listFiles()?.forEach { dir ->
            if (dir.isDirectory && (dir.listFiles()?.isEmpty() == true)) {
                runCatching { dir.delete() }
            }
        }
    }

    companion object {
        const val DEFAULT_MIN_FREE_DISK_SPACE_BYTES: Long = 64L * 1024L * 1024L
    }
}
