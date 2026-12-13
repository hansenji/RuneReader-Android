package dev.vikingsen.runereader.data.repository

import dev.vikingsen.runereader.core.archive.ArchivePageExtractor
import dev.vikingsen.runereader.core.archive.PdfPageRenderer
import dev.vikingsen.runereader.core.database.dao.LocalComicDao
import dev.vikingsen.runereader.core.database.dao.ReadingProgressDao
import dev.vikingsen.runereader.core.database.dao.SeriesReaderOverrideDao
import dev.vikingsen.runereader.core.database.entity.LocalComicEntity
import dev.vikingsen.runereader.core.epub.EpubDocumentParser
import dev.vikingsen.runereader.core.model.LocalComic
import dev.vikingsen.runereader.data.mapper.toDomain
import dev.vikingsen.runereader.data.offline.AppStorageProvider
import dev.vikingsen.runereader.domain.repository.LocalComicRepository
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer

class LocalComicRepositoryImpl(
    private val localComicDao: LocalComicDao,
    private val readingProgressDao: ReadingProgressDao,
    private val seriesReaderOverrideDao: SeriesReaderOverrideDao,
    private val archiveExtractor: ArchivePageExtractor,
    private val storageProvider: AppStorageProvider,
    private val uriHandler: LocalComicUriHandler,
    private val pdfPageRenderer: PdfPageRenderer? = null,
    private val epubParser: EpubDocumentParser? = null,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : LocalComicRepository {

    private val fileSystem: FileSystem
        get() = storageProvider.fileSystem

    private val localComicsDir: Path
        get() = storageProvider.filesDir / "local_comics"

    private val localCoversDir: Path
        get() = storageProvider.filesDir / "local_covers"

    override fun observeLocalComics(): Flow<List<LocalComic>> =
        localComicDao.observeAll().map { entities ->
            entities.map { entity ->
                val progress = readingProgressDao.getByLocalComicId(entity.id)
                entity.toDomain(currentPage = progress?.pageNum ?: 0)
            }
        }

    override suspend fun importFromUri(
        uri: String,
        isActionView: Boolean,
        titleOverride: String?,
        sourceOpdsCatalogId: String?,
    ): Result<LocalComic> = withContext(Dispatchers.IO) {
        var persistedResult: PersistedLocalComicUri? = null
        var createdCoverFile: Path? = null
        try {
            require(uri.isNotBlank()) { "URI cannot be blank" }
            val displayName = uriHandler.resolveDisplayName(uri)
            val resolved = uriHandler.resolvePersistedUri(
                sourceUri = uri,
                isActionView = isActionView,
                localComicsDir = localComicsDir,
            )
            persistedResult = resolved
            val persistedUri = resolved.uri

            val isPdf = pdfPageRenderer?.isPdf(persistedUri) == true
            val explicitlyEpub = !isPdf && (
                displayName.endsWith(".epub", ignoreCase = true) ||
                    persistedUri.endsWith(".epub", ignoreCase = true)
                )
            val parsedEpub = when {
                isPdf -> null
                explicitlyEpub -> {
                    val parser = epubParser
                        ?: throw UnsupportedOperationException("EPUB parser is not available")
                    parser.parseBook(persistedUri).getOrThrow()
                }
                epubParser != null -> epubParser.parseBook(persistedUri).getOrNull()
                else -> null
            }

            val pageCount: Int
            val coverResult: CoverImageResult?
            val title: String
            if (isPdf) {
                pageCount = pdfPageRenderer.getPageCount(persistedUri).getOrThrow()
                coverResult = extractPdfCoverImage(persistedUri)
                title = titleOverride?.takeIf { it.isNotBlank() } ?: stripArchiveExtension(displayName)
            } else if (parsedEpub != null) {
                require(parsedEpub.spine.isNotEmpty()) { "EPUB contains no readable chapters" }
                pageCount = parsedEpub.spine.size
                coverResult = extractEpubCoverImage(persistedUri, parsedEpub.metadata.coverHref)
                title = parsedEpub.metadata.title.takeIf { it.isNotBlank() }
                    ?: titleOverride?.takeIf { it.isNotBlank() }
                    ?: stripArchiveExtension(displayName)
            } else {
                val pages = archiveExtractor.listPages(persistedUri).getOrThrow()
                pageCount = pages.size
                coverResult = extractCoverImage(
                    persistedUri = persistedUri,
                    firstEntryName = pages.first().entryName,
                )
                title = titleOverride?.takeIf { it.isNotBlank() } ?: stripArchiveExtension(displayName)
            }
            createdCoverFile = coverResult?.createdFile
            val coverPath = coverResult?.path

            val now = clock()
            val kosyncHash = uriHandler.computePartialMd5(persistedUri)
            val entity = LocalComicEntity(
                uri = persistedUri,
                title = title,
                pageCount = pageCount,
                coverCachePath = coverPath,
                lastOpenedAtEpochMs = now,
                createdAtEpochMs = now,
                kosyncHash = kosyncHash,
                sourceOpdsCatalogId = sourceOpdsCatalogId,
            )
            val id = localComicDao.upsertPreservingId(entity)
            val saved = localComicDao.getById(id) ?: entity.copy(id = id)
            val progress = readingProgressDao.getByLocalComicId(id)
            Result.success(saved.toDomain(currentPage = progress?.pageNum ?: 0))
        } catch (e: CancellationException) {
            cleanupFailedImport(persistedResult?.createdPrivateFile, createdCoverFile)
            throw e
        } catch (t: Throwable) {
            cleanupFailedImport(persistedResult?.createdPrivateFile, createdCoverFile)
            Result.failure(t)
        }
    }

    private fun cleanupFailedImport(
        createdPrivateFile: Path?,
        createdCoverFile: Path?,
    ) {
        createdPrivateFile?.let { path ->
            runCatching { fileSystem.delete(path) }
        }
        createdCoverFile?.let { path ->
            runCatching { fileSystem.delete(path) }
        }
    }

    override suspend fun deleteLocalComic(id: Long) {
        withContext(Dispatchers.IO) {
            val existing = localComicDao.getById(id)
            if (existing != null) {
                existing.coverCachePath?.let { path ->
                    runCatching { fileSystem.delete(path.toPath()) }
                }
                val filePath = uriHandler.extractFilePathIfFileUri(existing.uri)
                if (filePath != null) {
                    val privateDirPath = runCatching { fileSystem.canonicalize(localComicsDir).toString() }
                        .getOrDefault(localComicsDir.toString())
                    val fileCanonical = runCatching { fileSystem.canonicalize(filePath).toString() }
                        .getOrNull()
                    if (fileCanonical != null && fileCanonical.startsWith(privateDirPath)) {
                        runCatching { fileSystem.delete(filePath) }
                    }
                }
            }
            readingProgressDao.deleteByLocalComicId(id)
            seriesReaderOverrideDao.deleteByLocalComicId(id)
            localComicDao.deleteById(id)
        }
    }

    private data class CoverImageResult(
        val path: String,
        val createdFile: Path?,
    )

    private fun extractCoverImage(
        persistedUri: String,
        firstEntryName: String,
    ): CoverImageResult? = runCatching {
        fileSystem.createDirectories(localCoversDir)
        val ext = firstEntryName.substringAfterLast('.', "img").lowercase()
        val coverPath = localCoversDir / "${sha256Hex(persistedUri)}.$ext"
        val existedBefore = fileSystem.exists(coverPath)
        try {
            archiveExtractor.openPageSource(persistedUri, firstEntryName).getOrThrow().use { src ->
                fileSystem.sink(coverPath).buffer().use { dst ->
                    dst.writeAll(src)
                }
            }
        } catch (t: Throwable) {
            if (!existedBefore) {
                runCatching { fileSystem.delete(coverPath) }
            }
            throw t
        }
        CoverImageResult(
            path = coverPath.toString(),
            createdFile = if (existedBefore) null else coverPath,
        )
    }.getOrNull()

    private fun extractPdfCoverImage(
        persistedUri: String,
    ): CoverImageResult? = runCatching {
        val renderer = pdfPageRenderer ?: return null
        val pngBytes = renderer.renderPageToPng(
            uriOrPath = persistedUri,
            pageIndex = 0,
            maxDimensionPx = PdfPageRenderer.COVER_THUMBNAIL_MAX_DIMENSION_PX,
        ).getOrThrow()
        fileSystem.createDirectories(localCoversDir)
        val coverPath = localCoversDir / "${sha256Hex(persistedUri)}.png"
        val existedBefore = fileSystem.exists(coverPath)
        try {
            fileSystem.sink(coverPath).buffer().use { dst ->
                dst.write(pngBytes)
            }
        } catch (t: Throwable) {
            if (!existedBefore) {
                runCatching { fileSystem.delete(coverPath) }
            }
            throw t
        }
        CoverImageResult(
            path = coverPath.toString(),
            createdFile = if (existedBefore) null else coverPath,
        )
    }.getOrNull()

    private suspend fun extractEpubCoverImage(
        persistedUri: String,
        coverHref: String?,
    ): CoverImageResult? = runCatching {
        val parser = epubParser ?: return null
        val coverBytes = parser.extractCoverImage(persistedUri).getOrThrow()
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        fileSystem.createDirectories(localCoversDir)
        val ext = inferCoverExtension(coverHref, coverBytes)
        val coverPath = localCoversDir / "${sha256Hex(persistedUri)}.$ext"
        val existedBefore = fileSystem.exists(coverPath)
        try {
            fileSystem.sink(coverPath).buffer().use { dst ->
                dst.write(coverBytes)
            }
        } catch (t: Throwable) {
            if (!existedBefore) {
                runCatching { fileSystem.delete(coverPath) }
            }
            throw t
        }
        CoverImageResult(
            path = coverPath.toString(),
            createdFile = if (existedBefore) null else coverPath,
        )
    }.getOrNull()

    private fun inferCoverExtension(coverHref: String?, bytes: ByteArray): String {
        val fromHref = coverHref
            ?.substringBefore('?')
            ?.substringBefore('#')
            ?.substringAfterLast('.', "")
            ?.lowercase()
            ?.takeIf { it in setOf("jpg", "jpeg", "png", "webp", "gif", "avif") }
        if (fromHref != null) return fromHref
        return when {
            bytes.size >= 4 &&
                bytes[0] == 0x89.toByte() &&
                bytes[1] == 0x50.toByte() &&
                bytes[2] == 0x4E.toByte() &&
                bytes[3] == 0x47.toByte() -> "png"
            bytes.size >= 3 &&
                bytes[0] == 0xFF.toByte() &&
                bytes[1] == 0xD8.toByte() &&
                bytes[2] == 0xFF.toByte() -> "jpg"
            else -> "img"
        }
    }

    private fun stripArchiveExtension(name: String): String =
        name.replace(Regex("\\.(cbz|zip|pdf|epub)$", RegexOption.IGNORE_CASE), "").ifBlank { name }

    private fun sha256Hex(input: String): String =
        input.encodeUtf8().sha256().hex()
}
