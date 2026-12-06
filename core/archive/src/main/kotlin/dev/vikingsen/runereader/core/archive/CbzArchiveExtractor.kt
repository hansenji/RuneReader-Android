package dev.vikingsen.runereader.core.archive

import android.content.Context
import android.net.Uri
import okio.BufferedSource
import okio.ByteString.Companion.encodeUtf8
import okio.FileNotFoundException
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toOkioPath
import okio.Path.Companion.toPath
import okio.buffer
import okio.openZip
import okio.source

class CbzArchiveExtractor(
    private val context: Context,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
    private val imageBoundsDecoder: ImageBoundsDecoder = AndroidImageBoundsDecoder(),
) : ArchivePageExtractor {

    private val uriCopyLocks = mutableMapOf<String, Any>()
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

    override fun openPageSource(uriOrPath: String, entryName: String): Result<BufferedSource> = runCatching {
        val archivePath = resolveArchivePath(uriOrPath)
        val zipFs = openZipFileSystem(archivePath)
        val normalized = ("/" + entryName.replace('\\', '/').trimStart('/')).toPath()
        val meta = zipFs.metadataOrNull(normalized)
            ?: throw FileNotFoundException("Archive entry not found: $entryName")
        if (meta.isDirectory) {
            throw IllegalArgumentException("Archive entry is a directory: $entryName")
        }
        zipFs.source(normalized).buffer()
    }

    override fun decodePageBounds(uriOrPath: String, entryName: String): Result<Pair<Int, Int>> = runCatching {
        openPageSource(uriOrPath, entryName).getOrThrow().use { source ->
            imageBoundsDecoder.decodeBounds(source)
                ?: throw IllegalArgumentException("Unable to decode image bounds for entry: $entryName")
        }
    }

    override fun readComicInfo(uriOrPath: String): Result<ComicInfoMetadata?> = runCatching {
        val archivePath = resolveArchivePath(uriOrPath)
        val zipFs = openZipFileSystem(archivePath)
        val comicInfoPath = zipFs.listRecursively(ROOT_PATH)
            .filter { entryPath ->
                val meta = zipFs.metadataOrNull(entryPath) ?: return@filter false
                if (!meta.isRegularFile) return@filter false
                val entryName = entryPath.toString().trimStart('/')
                isComicInfoName(entryName)
            }
            .minByOrNull { it.segments.size }
            ?: return@runCatching null

        val meta = zipFs.metadataOrNull(comicInfoPath)
        val size = meta?.size ?: 0L
        if (size <= 0L || size > MAX_COMIC_INFO_BYTES) return@runCatching null

        val xml = zipFs.source(comicInfoPath).buffer().use { it.readUtf8() }
        ComicInfoParser.parse(xml)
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
        val lock = synchronized(uriCopyLocks) { uriCopyLocks.getOrPut(uriString) { Any() } }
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
        private const val MAX_COMIC_INFO_BYTES = 256 * 1024L
        private const val COMIC_INFO_FILE_NAME = "ComicInfo.xml"
        private val ROOT_PATH = "/".toPath()
        private val SUPPORTED_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "avif", "gif")

        internal fun isComicInfoName(entryName: String): Boolean {
            if (entryName.isBlank() || entryName.endsWith("/") || entryName.endsWith("\\")) {
                return false
            }
            val segments = entryName.split('/', '\\').filter { it.isNotEmpty() }
            if (segments.isEmpty()) return false
            if (segments.any { it.equals("__MACOSX", ignoreCase = true) }) return false

            val fileName = segments.last()
            if (fileName.startsWith("._")) return false
            return fileName.equals(COMIC_INFO_FILE_NAME, ignoreCase = true)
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

        private fun sha256Hex(input: String): String =
            input.encodeUtf8().sha256().hex()
    }
}
