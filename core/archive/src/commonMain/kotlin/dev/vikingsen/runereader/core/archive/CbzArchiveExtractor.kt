package dev.vikingsen.runereader.core.archive

import okio.BufferedSource
import okio.FileNotFoundException
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.openZip

class CbzArchiveExtractor(
    private val uriResolver: ArchiveUriResolver,
    private val imageBoundsDecoder: ImageBoundsDecoder,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : ArchivePageExtractor {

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
        val path = uriResolver.resolveToPath(uriOrPath)

        val metadata = fileSystem.metadataOrNull(path)
        if (metadata == null || !metadata.isRegularFile) {
            throw FileNotFoundException("Archive file does not exist: $path")
        }
        if ((metadata.size ?: 0L) == 0L) {
            throw IOException("Archive file is empty: $path")
        }
        return path
    }

    private fun openZipFileSystem(archivePath: Path): FileSystem {
        val canonical = runCatching { fileSystem.canonicalize(archivePath).toString() }
            .getOrDefault(archivePath.toString())
        val meta = fileSystem.metadata(archivePath)
        val lastModified = meta.lastModifiedAtMillis ?: 0L
        val length = meta.size ?: 0L

        platformSynchronized(zipCacheLock) {
            val existing = zipCache[canonical]
            if (existing != null && existing.lastModified == lastModified && existing.length == length) {
                return existing.zipFs
            }
        }

        val opened = fileSystem.openZip(archivePath)
        platformSynchronized(zipCacheLock) {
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
    }
}
