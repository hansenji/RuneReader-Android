package dev.vikingsen.runereader.core.archive

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toOkioPath
import okio.Path.Companion.toPath
import okio.buffer
import okio.openZip
import okio.source
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

class CbzArchiveExtractor(
    private val context: Context,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : ArchivePageExtractor {

    private val uriCopyLocks = ConcurrentHashMap<String, Any>()
    private val zipCacheLock = Any()
    private val zipCache = LinkedHashMap<String, CachedZipFs>(MAX_OPEN_ZIPS, 0.75f, true)

    override fun listPages(uriOrPath: String): Result<List<ArchivePageEntry>> = runCatching {
        val archivePath = resolveArchivePath(uriOrPath)
        val zipFs = openZipFileSystem(archivePath)
        val entries = zipFs.listRecursively(ROOT_PATH)
            .mapNotNull { entryPath ->
                val meta = zipFs.metadataOrNull(entryPath) ?: return@mapNotNull null
                if (!meta.isRegularFile) return@mapNotNull null
                val entryName = entryPath.toString().trimStart('/')
                if (!isSupportedImageName(entryName)) return@mapNotNull null
                entryName to (meta.size ?: 0L).coerceAtLeast(0L)
            }
            .toMutableList()

        if (entries.isEmpty()) {
            throw IllegalStateException("Archive contains no supported image pages: $uriOrPath")
        }
        entries.sortWith(compareBy(NaturalOrderComparator) { it.first })
        entries.mapIndexed { index, (name, size) ->
            ArchivePageEntry(
                index = index,
                entryName = name,
                sizeBytes = size,
            )
        }
    }

    override fun openPageStream(uriOrPath: String, entryName: String): Result<InputStream> = runCatching {
        val archivePath = resolveArchivePath(uriOrPath)
        val zipFs = openZipFileSystem(archivePath)
        val normalized = ("/" + entryName.replace('\\', '/').trimStart('/')).toPath()
        val meta = zipFs.metadataOrNull(normalized)
            ?: throw FileNotFoundException("Archive entry not found: $entryName")
        if (meta.isDirectory) {
            throw IllegalArgumentException("Archive entry is a directory: $entryName")
        }
        zipFs.source(normalized).buffer().inputStream()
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

    private fun resolveArchivePath(uriOrPath: String): Path {
        require(uriOrPath.isNotBlank()) { "Archive URI or path must not be blank" }

        val path = when {
            uriOrPath.startsWith("content://", ignoreCase = true) -> {
                copyContentUriOnce(uriOrPath)
            }
            uriOrPath.startsWith("file:", ignoreCase = true) -> {
                val parsedPath = Uri.parse(uriOrPath).path
                    ?: throw IllegalArgumentException("Invalid file URI: $uriOrPath")
                parsedPath.toPath()
            }
            else -> uriOrPath.toPath()
        }

        val metadata = fileSystem.metadataOrNull(path)
        if (metadata == null || !metadata.isRegularFile) {
            throw FileNotFoundException("Archive file does not exist: $path")
        }
        if ((metadata.size ?: 0L) == 0L) {
            throw IOException("Archive file is empty: $path")
        }
        return path
    }

    private fun copyContentUriOnce(uriString: String): Path {
        val lock = uriCopyLocks.computeIfAbsent(uriString) { Any() }
        synchronized(lock) {
            val cacheDir = context.cacheDir.toOkioPath() / CBZ_CACHE_DIR
            val hash = sha256Hex(uriString)
            val cachedPath = cacheDir / "$hash.cbz"
            val existingMeta = fileSystem.metadataOrNull(cachedPath)
            if (existingMeta != null && existingMeta.isRegularFile && (existingMeta.size ?: 0L) > 0L) {
                return cachedPath
            }
            fileSystem.createDirectories(cacheDir)
            val tempPath = cacheDir / "$hash.cbz.tmp"
            try {
                val uri = Uri.parse(uriString)
                val inputStream = context.contentResolver.openInputStream(uri)
                    ?: throw FileNotFoundException("Unable to open content URI: $uriString")
                inputStream.source().use { src ->
                    fileSystem.sink(tempPath).buffer().use { dst ->
                        dst.writeAll(src)
                    }
                }
                if ((fileSystem.metadataOrNull(tempPath)?.size ?: 0L) == 0L) {
                    throw IOException("Content URI archive is empty: $uriString")
                }
                try {
                    fileSystem.atomicMove(tempPath, cachedPath)
                } catch (_: Throwable) {
                    if (fileSystem.exists(cachedPath)) {
                        fileSystem.delete(cachedPath)
                    }
                    fileSystem.copy(tempPath, cachedPath)
                    fileSystem.delete(tempPath)
                }
                return cachedPath
            } catch (t: Throwable) {
                runCatching { fileSystem.delete(tempPath) }
                throw t
            }
        }
    }

    private fun openZipFileSystem(archivePath: Path): FileSystem {
        val canonical = runCatching { fileSystem.canonicalize(archivePath).toString() }
            .getOrDefault(archivePath.toString())
        val meta = fileSystem.metadata(archivePath)
        val lastModified = meta.lastModifiedAtMillis ?: 0L
        val length = meta.size ?: 0L

        synchronized(zipCacheLock) {
            val existing = zipCache[canonical]
            if (existing != null && existing.lastModified == lastModified && existing.length == length) {
                return existing.zipFs
            }
        }

        val opened = fileSystem.openZip(archivePath)
        synchronized(zipCacheLock) {
            zipCache[canonical] = CachedZipFs(
                lastModified = lastModified,
                length = length,
                zipFs = opened,
            )
            while (zipCache.size > MAX_OPEN_ZIPS) {
                val oldestKey = zipCache.keys.firstOrNull() ?: break
                zipCache.remove(oldestKey)
            }
        }
        return opened
    }

    private class CachedZipFs(
        val lastModified: Long,
        val length: Long,
        val zipFs: FileSystem,
    )

    internal companion object {
        private const val CBZ_CACHE_DIR = "cbz_cache"
        private const val MAX_OPEN_ZIPS = 8
        private val ROOT_PATH = "/".toPath()
        private val SUPPORTED_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "avif", "gif")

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
