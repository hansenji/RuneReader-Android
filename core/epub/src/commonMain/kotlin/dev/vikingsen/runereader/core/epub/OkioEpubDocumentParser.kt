package dev.vikingsen.runereader.core.epub

import dev.vikingsen.runereader.core.archive.ArchiveUriResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.FileNotFoundException
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.openZip

class OkioEpubDocumentParser(
    private val uriResolver: ArchiveUriResolver,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : EpubDocumentParser {

    private val zipCacheMutex = Mutex()
    private val zipCache = LinkedHashMap<String, CachedZipFs>(MAX_OPEN_ZIPS, 0.75f, true)
    private val bookCache = LinkedHashMap<BookCacheKey, EpubBook>(MAX_CACHED_BOOKS, 0.75f, true)
    private val chapterCache = LinkedHashMap<ChapterCacheKey, EpubChapterContent>(MAX_CACHED_CHAPTERS, 0.75f, true)

    override suspend fun parseBook(uri: String): Result<EpubBook> = withContext(Dispatchers.IO) {
        runCatching {
            val opened = openZipWithKey(uri)
            val cachedBook = zipCacheMutex.withLock { bookCache[opened.bookKey] }
            if (cachedBook != null) {
                return@runCatching if (cachedBook.uri == uri) cachedBook else cachedBook.copy(uri = uri)
            }

            val zipFs = opened.zipFs
            val containerXml = readEntryText(zipFs, CONTAINER_XML_PATH)
            val opfPath = EpubOpfParser.parseContainerXml(containerXml)
            val opfXml = readEntryText(zipFs, opfPath)
            val fallbackTitle = EpubPathUtils.fallbackTitleFromUri(uri)
            val parsedOpf = EpubOpfParser.parseOpf(
                xml = opfXml,
                opfPath = opfPath,
                fallbackTitle = fallbackTitle,
            )

            val rawToc = parseToc(zipFs, parsedOpf)
            val (resolvedToc, updatedSpine) = EpubTocParser.resolveTocAndSpineTitles(
                rawToc = rawToc,
                spine = parsedOpf.spine,
            )

            val book = EpubBook(
                uri = uri,
                metadata = parsedOpf.metadata,
                spine = updatedSpine,
                toc = resolvedToc,
                rootDirectory = parsedOpf.rootDirectory,
            )
            zipCacheMutex.withLock {
                bookCache[opened.bookKey] = book
                while (bookCache.size > MAX_CACHED_BOOKS) {
                    val oldest = bookCache.keys.firstOrNull() ?: break
                    bookCache.remove(oldest)
                }
            }
            book
        }
    }

    override suspend fun loadChapter(
        book: EpubBook,
        spineIndex: Int,
    ): Result<EpubChapterContent> = withContext(Dispatchers.IO) {
        runCatching {
            val spineItem = book.spine.getOrNull(spineIndex)
                ?: throw IndexOutOfBoundsException(
                    "Invalid spineIndex $spineIndex for book with ${book.spine.size} spine items",
                )
            val opened = openZipWithKey(book.uri)
            val chapterKey = ChapterCacheKey(opened.bookKey, spineIndex)
            val cachedChapter = zipCacheMutex.withLock { chapterCache[chapterKey] }
            if (cachedChapter != null) {
                return@runCatching cachedChapter
            }
            val html = readEntryText(opened.zipFs, spineItem.href)
            val parsed = EpubChapterParser.parseChapter(html = html, spineItem = spineItem)
            zipCacheMutex.withLock {
                chapterCache[chapterKey] = parsed
                while (chapterCache.size > MAX_CACHED_CHAPTERS) {
                    val oldest = chapterCache.keys.firstOrNull() ?: break
                    chapterCache.remove(oldest)
                }
            }
            parsed
        }
    }

    override suspend fun extractCoverImage(uri: String): Result<ByteArray?> = withContext(Dispatchers.IO) {
        runCatching {
            val book = parseBook(uri).getOrThrow()
            val zipFs = openZip(uri)

            val coverHref = book.metadata.coverHref
            if (!coverHref.isNullOrBlank()) {
                readEntryBytesOrNull(zipFs, coverHref)?.let { return@runCatching it }
            }

            // Fallback: check first spine item if it contains a cover image
            val firstSpine = book.spine.firstOrNull() ?: return@runCatching null
            val firstHtml = readEntryTextOrNull(zipFs, firstSpine.href) ?: return@runCatching null
            val firstChapter = EpubChapterParser.parseChapter(firstHtml, firstSpine)
            val firstImage = firstChapter.blocks
                .filterIsInstance<EpubBlock.ImageBlock>()
                .firstOrNull()
                ?: return@runCatching null

            readEntryBytesOrNull(zipFs, firstImage.href)
        }
    }

    override suspend fun readResource(
        uri: String,
        resourcePath: String,
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            val zipFs = openZip(uri)
            val (rawPath, _) = EpubPathUtils.splitHrefAndFragment(resourcePath)
            val normalizedDecoded = EpubPathUtils.normalizePath(EpubPathUtils.percentDecode(rawPath))
            readEntryBytesOrNull(zipFs, normalizedDecoded)
                ?: readEntryBytesOrNull(zipFs, EpubPathUtils.normalizePath(rawPath))
                ?: throw FileNotFoundException("EPUB resource not found: $resourcePath")
        }
    }

    private fun parseToc(zipFs: FileSystem, parsedOpf: ParsedOpf): List<EpubTocEntry> {
        val navHref = parsedOpf.navHref
        if (!navHref.isNullOrBlank()) {
            val navHtml = readEntryTextOrNull(zipFs, navHref)
            if (navHtml != null) {
                val navEntries = EpubTocParser.parseNav(navHtml, navHref)
                if (navEntries.isNotEmpty()) return navEntries
            }
        }

        val ncxHref = parsedOpf.ncxHref
        if (!ncxHref.isNullOrBlank()) {
            val ncxXml = readEntryTextOrNull(zipFs, ncxHref)
            if (ncxXml != null) {
                val ncxEntries = EpubTocParser.parseNcx(ncxXml, ncxHref)
                if (ncxEntries.isNotEmpty()) return ncxEntries
            }
        }

        return emptyList()
    }

    private suspend fun openZip(uriOrPath: String): FileSystem =
        openZipWithKey(uriOrPath).zipFs

    private suspend fun openZipWithKey(uriOrPath: String): OpenedZip {
        val archivePath = resolveArchivePath(uriOrPath)
        val canonical = runCatching { fileSystem.canonicalize(archivePath).toString() }
            .getOrDefault(archivePath.toString())
        val meta = fileSystem.metadata(archivePath)
        val lastModified = meta.lastModifiedAtMillis ?: 0L
        val length = meta.size ?: 0L
        val bookKey = BookCacheKey(canonical = canonical, lastModified = lastModified, length = length)

        zipCacheMutex.withLock {
            val existing = zipCache[canonical]
            if (existing != null && existing.lastModified == lastModified && existing.length == length) {
                return OpenedZip(bookKey = bookKey, zipFs = existing.zipFs)
            }
        }

        val opened = fileSystem.openZip(archivePath)
        zipCacheMutex.withLock {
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
        return OpenedZip(bookKey = bookKey, zipFs = opened)
    }

    private fun resolveArchivePath(uriOrPath: String): Path {
        require(uriOrPath.isNotBlank()) { "EPUB URI or path must not be blank" }
        val path = uriResolver.resolveToPath(uriOrPath)
        val metadata = fileSystem.metadataOrNull(path)
        if (metadata == null || !metadata.isRegularFile) {
            throw FileNotFoundException("EPUB file does not exist: $path")
        }
        if ((metadata.size ?: 0L) == 0L) {
            throw IOException("EPUB file is empty: $path")
        }
        return path
    }

    private fun readEntryText(zipFs: FileSystem, entryPath: String): String =
        readEntryBytes(zipFs, entryPath).decodeToString()

    private fun readEntryTextOrNull(zipFs: FileSystem, entryPath: String): String? =
        readEntryBytesOrNull(zipFs, entryPath)?.decodeToString()

    private fun readEntryBytes(zipFs: FileSystem, entryPath: String): ByteArray =
        readEntryBytesOrNull(zipFs, entryPath)
            ?: throw FileNotFoundException("EPUB entry not found: $entryPath")

    private fun readEntryBytesOrNull(zipFs: FileSystem, entryPath: String): ByteArray? {
        val normalized = EpubPathUtils.normalizePath(entryPath)
        if (normalized.isEmpty()) return null
        val path = "/$normalized".toPath()
        val meta = zipFs.metadataOrNull(path)
        if (meta != null && meta.isRegularFile) {
            return zipFs.source(path).buffer().use { it.readByteArray() }
        }
        // Fallback: case-insensitive lookup in case of mismatched casing in OPF/XHTML hrefs
        val match = zipFs.listRecursively(ROOT_PATH).firstOrNull { candidate ->
            val candidateName = candidate.toString().trimStart('/')
            candidateName.equals(normalized, ignoreCase = true) &&
                zipFs.metadataOrNull(candidate)?.isRegularFile == true
        } ?: return null
        return zipFs.source(match).buffer().use { it.readByteArray() }
    }

    private class CachedZipFs(
        val lastModified: Long,
        val length: Long,
        val zipFs: FileSystem,
    )

    private data class BookCacheKey(
        val canonical: String,
        val lastModified: Long,
        val length: Long,
    )

    private data class ChapterCacheKey(
        val bookKey: BookCacheKey,
        val spineIndex: Int,
    )

    private class OpenedZip(
        val bookKey: BookCacheKey,
        val zipFs: FileSystem,
    )

    private companion object {
        private const val MAX_OPEN_ZIPS = 8
        private const val MAX_CACHED_BOOKS = 4
        private const val MAX_CACHED_CHAPTERS = 12
        private const val CONTAINER_XML_PATH = "META-INF/container.xml"
        private val ROOT_PATH = "/".toPath()
    }
}
