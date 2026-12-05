package dev.vikingsen.runereader.core.archive

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.FileNotFoundException
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

class CbzArchiveExtractor(
    private val context: Context,
) : ArchivePageExtractor {

    private val uriCopyLocks = ConcurrentHashMap<String, Any>()
    private val zipOpenLocks = ConcurrentHashMap<String, Any>()
    private val zipCacheLock = Any()
    private val zipCache = LinkedHashMap<String, ZipHandle>(MAX_OPEN_ZIPS, 0.75f, true)

    override fun listPages(uriOrPath: String): Result<List<ArchivePageEntry>> = runCatching {
        val file = resolveArchiveFile(uriOrPath)
        val handle = acquireZipHandle(file)
        try {
            val entries = synchronized(handle.zipFile) {
                val collected = mutableListOf<ZipEntry>()
                val enumEntries = handle.zipFile.entries()
                while (enumEntries.hasMoreElements()) {
                    val entry = enumEntries.nextElement()
                    if (isSupportedImageEntry(entry)) {
                        collected.add(entry)
                    }
                }
                collected
            }
            if (entries.isEmpty()) {
                throw IllegalStateException("Archive contains no supported image pages: $uriOrPath")
            }
            entries.sortWith(compareBy(NaturalOrderComparator) { it.name })
            entries.mapIndexed { index, entry ->
                ArchivePageEntry(
                    index = index,
                    entryName = entry.name,
                    sizeBytes = entry.size.coerceAtLeast(0L),
                )
            }
        } finally {
            releaseZipHandle(handle)
        }
    }

    override fun openPageStream(uriOrPath: String, entryName: String): Result<InputStream> = runCatching {
        val file = resolveArchiveFile(uriOrPath)
        val handle = acquireZipHandle(file)
        var handoffToStream = false
        try {
            val rawStream = synchronized(handle.zipFile) {
                val entry = handle.zipFile.getEntry(entryName)
                    ?: throw FileNotFoundException("Archive entry not found: $entryName")
                if (entry.isDirectory) {
                    throw IllegalArgumentException("Archive entry is a directory: $entryName")
                }
                handle.zipFile.getInputStream(entry)
                    ?: throw IOException("Unable to open stream for archive entry: $entryName")
            }
            val managed = ManagedZipInputStream(rawStream, handle)
            handoffToStream = true
            managed
        } finally {
            if (!handoffToStream) {
                releaseZipHandle(handle)
            }
        }
    }

    override fun decodePageBounds(uriOrPath: String, entryName: String): Result<Pair<Int, Int>> = runCatching {
        openPageStream(uriOrPath, entryName).getOrThrow().use { stream ->
            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeStream(stream, null, options)
            if (options.outWidth <= 0 || options.outHeight <= 0) {
                throw IllegalArgumentException("Unable to decode image bounds for entry: $entryName")
            }
            options.outWidth to options.outHeight
        }
    }

    private fun resolveArchiveFile(uriOrPath: String): File {
        require(uriOrPath.isNotBlank()) { "Archive URI or path must not be blank" }

        val file = when {
            uriOrPath.startsWith("content://", ignoreCase = true) -> {
                copyContentUriOnce(uriOrPath)
            }
            uriOrPath.startsWith("file:", ignoreCase = true) -> {
                val parsedPath = Uri.parse(uriOrPath).path
                    ?: throw IllegalArgumentException("Invalid file URI: $uriOrPath")
                File(parsedPath)
            }
            else -> File(uriOrPath)
        }

        if (!file.exists() || !file.isFile) {
            throw FileNotFoundException("Archive file does not exist: ${file.path}")
        }
        if (file.length() == 0L) {
            throw IOException("Archive file is empty: ${file.path}")
        }
        return file
    }

    private fun copyContentUriOnce(uriString: String): File {
        val lock = uriCopyLocks.computeIfAbsent(uriString) { Any() }
        synchronized(lock) {
            val cacheDir = File(context.cacheDir, CBZ_CACHE_DIR)
            val hash = sha256Hex(uriString)
            val cachedFile = File(cacheDir, "$hash.cbz")
            if (cachedFile.exists() && cachedFile.isFile && cachedFile.length() > 0L) {
                return cachedFile
            }
            if (!cacheDir.exists() && !cacheDir.mkdirs() && !cacheDir.isDirectory) {
                throw IOException("Unable to create CBZ cache directory: ${cacheDir.path}")
            }
            val tempFile = File(cacheDir, "$hash.cbz.tmp")
            try {
                val uri = Uri.parse(uriString)
                val inputStream = context.contentResolver.openInputStream(uri)
                    ?: throw FileNotFoundException("Unable to open content URI: $uriString")
                inputStream.use { src ->
                    tempFile.outputStream().use { dst ->
                        src.copyTo(dst)
                    }
                }
                if (tempFile.length() == 0L) {
                    throw IOException("Content URI archive is empty: $uriString")
                }
                if (cachedFile.exists() && !cachedFile.delete()) {
                    throw IOException("Unable to replace existing cached CBZ: ${cachedFile.path}")
                }
                if (!tempFile.renameTo(cachedFile)) {
                    tempFile.copyTo(cachedFile, overwrite = true)
                    tempFile.delete()
                }
                return cachedFile
            } catch (t: Throwable) {
                tempFile.delete()
                throw t
            }
        }
    }

    private fun acquireZipHandle(file: File): ZipHandle {
        val canonicalPath = file.canonicalPath
        val lastModified = file.lastModified()
        val length = file.length()
        val openLock = zipOpenLocks.computeIfAbsent(canonicalPath) { Any() }

        synchronized(openLock) {
            var toCloseOnEvict: List<ZipHandle> = emptyList()
            synchronized(zipCacheLock) {
                val existing = zipCache[canonicalPath]
                if (existing != null) {
                    if (existing.lastModified == lastModified && existing.length == length) {
                        existing.activeStreams++
                        return existing
                    } else {
                        zipCache.remove(canonicalPath)
                        existing.retired = true
                        if (existing.activeStreams == 0) {
                            toCloseOnEvict = listOf(existing)
                        }
                    }
                }
            }
            toCloseOnEvict.forEach { closeQuietly(it.zipFile) }

            val zipFile = ZipFile(file)
            val newHandle = ZipHandle(
                canonicalPath = canonicalPath,
                lastModified = lastModified,
                length = length,
                zipFile = zipFile,
                activeStreams = 1,
            )
            var evictedToClose = mutableListOf<ZipHandle>()
            synchronized(zipCacheLock) {
                zipCache[canonicalPath] = newHandle
                if (zipCache.size > MAX_OPEN_ZIPS) {
                    val iterator = zipCache.entries.iterator()
                    while (zipCache.size > MAX_OPEN_ZIPS && iterator.hasNext()) {
                        val candidate = iterator.next().value
                        if (candidate !== newHandle) {
                            iterator.remove()
                            candidate.retired = true
                            if (candidate.activeStreams == 0) {
                                evictedToClose.add(candidate)
                            }
                        }
                    }
                }
            }
            evictedToClose.forEach { closeQuietly(it.zipFile) }
            return newHandle
        }
    }

    private fun releaseZipHandle(handle: ZipHandle) {
        val shouldClose: Boolean
        synchronized(zipCacheLock) {
            handle.activeStreams = (handle.activeStreams - 1).coerceAtLeast(0)
            shouldClose = handle.retired && handle.activeStreams == 0
        }
        if (shouldClose) {
            closeQuietly(handle.zipFile)
        }
    }

    private fun closeQuietly(zipFile: ZipFile) {
        try {
            zipFile.close()
        } catch (_: IOException) {
        }
    }

    private inner class ManagedZipInputStream(
        delegate: InputStream,
        private val handle: ZipHandle,
    ) : FilterInputStream(delegate) {
        private val closed = AtomicBoolean(false)

        override fun close() {
            if (closed.compareAndSet(false, true)) {
                try {
                    super.close()
                } finally {
                    releaseZipHandle(handle)
                }
            }
        }
    }

    private class ZipHandle(
        val canonicalPath: String,
        val lastModified: Long,
        val length: Long,
        val zipFile: ZipFile,
        var activeStreams: Int = 0,
        var retired: Boolean = false,
    )

    internal companion object {
        private const val CBZ_CACHE_DIR = "cbz_cache"
        private const val MAX_OPEN_ZIPS = 8
        private val SUPPORTED_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "avif", "gif")

        internal fun isSupportedImageEntry(entry: ZipEntry): Boolean {
            if (entry.isDirectory) return false
            return isSupportedImageName(entry.name)
        }

        internal fun isSupportedImageName(entryName: String): Boolean {
            if (entryName.isBlank() || entryName.endsWith("/") || entryName.endsWith("\\")) {
                return false
            }
            val segments = entryName.split('/', '\\').filter { it.isNotEmpty() }
            if (segments.isEmpty()) return false
            if (segments.any { it.equals("__MACOSX", ignoreCase = true) }) return false

            val fileName = segments.last()
            if (fileName.startsWith("._")) return false

            val dotIndex = fileName.lastIndexOf('.')
            if (dotIndex < 0 || dotIndex == fileName.length - 1) return false

            val ext = fileName.substring(dotIndex + 1).lowercase()
            return ext in SUPPORTED_EXTENSIONS
        }

        private fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return buildString(digest.size * 2) {
                for (byte in digest) {
                    val v = byte.toInt() and 0xFF
                    append(HEX_CHARS[v ushr 4])
                    append(HEX_CHARS[v and 0x0F])
                }
            }
        }

        private val HEX_CHARS = charArrayOf(
            '0', '1', '2', '3', '4', '5', '6', '7',
            '8', '9', 'a', 'b', 'c', 'd', 'e', 'f',
        )
    }
}
