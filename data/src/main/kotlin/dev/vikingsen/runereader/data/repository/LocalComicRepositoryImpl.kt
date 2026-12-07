package dev.vikingsen.runereader.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import dev.vikingsen.runereader.core.archive.ArchivePageExtractor
import dev.vikingsen.runereader.core.database.dao.LocalComicDao
import dev.vikingsen.runereader.core.database.dao.ReadingProgressDao
import dev.vikingsen.runereader.core.database.dao.SeriesReaderOverrideDao
import dev.vikingsen.runereader.core.database.entity.LocalComicEntity
import dev.vikingsen.runereader.core.model.LocalComic
import dev.vikingsen.runereader.data.mapper.toDomain
import dev.vikingsen.runereader.data.offline.AndroidAppStorageProvider
import dev.vikingsen.runereader.data.offline.AppStorageProvider
import dev.vikingsen.runereader.domain.repository.LocalComicRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.encodeUtf8
import okio.FileNotFoundException
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.source
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

class LocalComicRepositoryImpl(
    private val context: Context,
    private val localComicDao: LocalComicDao,
    private val readingProgressDao: ReadingProgressDao,
    private val seriesReaderOverrideDao: SeriesReaderOverrideDao,
    private val archiveExtractor: ArchivePageExtractor,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val storageProvider: AppStorageProvider = AndroidAppStorageProvider(context),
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
    ): Result<LocalComic> = withContext(Dispatchers.IO) {
        var persistedResult: PersistedUriResult? = null
        var createdCoverFile: Path? = null
        try {
            require(uri.isNotBlank()) { "URI cannot be blank" }
            val parsedUri = Uri.parse(uri)
            val displayName = resolveDisplayName(parsedUri)
            val resolved = resolvePersistedUri(
                sourceUriString = uri,
                parsedUri = parsedUri,
                isActionView = isActionView,
            )
            persistedResult = resolved
            val persistedUri = resolved.uri

            val pages = archiveExtractor.listPages(persistedUri).getOrThrow()
            val coverResult = extractCoverImage(
                persistedUri = persistedUri,
                firstEntryName = pages.first().entryName,
            )
            createdCoverFile = coverResult?.createdFile
            val coverPath = coverResult?.path

            val now = clock()
            val title = stripArchiveExtension(displayName)
            val entity = LocalComicEntity(
                uri = persistedUri,
                title = title,
                pageCount = pages.size,
                coverCachePath = coverPath,
                lastOpenedAtEpochMs = now,
                createdAtEpochMs = now,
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
                val parsed = runCatching { Uri.parse(existing.uri) }.getOrNull()
                if (parsed?.scheme.equals("file", ignoreCase = true)) {
                    val pathStr = parsed?.path
                    if (pathStr != null) {
                        val filePath = pathStr.toPath()
                        val privateDirPath = runCatching { fileSystem.canonicalize(localComicsDir).toString() }
                            .getOrDefault(localComicsDir.toString())
                        val fileCanonical = runCatching { fileSystem.canonicalize(filePath).toString() }
                            .getOrNull()
                        if (fileCanonical != null && fileCanonical.startsWith(privateDirPath)) {
                            runCatching { fileSystem.delete(filePath) }
                        }
                    }
                }
            }
            readingProgressDao.deleteByLocalComicId(id)
            seriesReaderOverrideDao.deleteByLocalComicId(id)
            localComicDao.deleteById(id)
        }
    }

    private data class PersistedUriResult(
        val uri: String,
        val createdPrivateFile: Path?,
    )

    private data class CoverImageResult(
        val path: String,
        val createdFile: Path?,
    )

    private fun resolvePersistedUri(
        sourceUriString: String,
        parsedUri: Uri,
        isActionView: Boolean,
    ): PersistedUriResult {
        val scheme = parsedUri.scheme?.lowercase()
        if (scheme == "content") {
            val hasPersistablePermission = if (!isActionView) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        parsedUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                    context.contentResolver.persistedUriPermissions.any {
                        it.uri == parsedUri && it.isReadPermission
                    }
                }.getOrDefault(false)
            } else {
                false
            }
            if (hasPersistablePermission) {
                return PersistedUriResult(sourceUriString, createdPrivateFile = null)
            }
            return copyToPrivateStorage(sourceUriString, parsedUri)
        }

        if (scheme == "file" || scheme == null) {
            val sourcePathStr = parsedUri.path ?: sourceUriString
            val sourcePath = sourcePathStr.toPath()
            val metadata = fileSystem.metadataOrNull(sourcePath)
            if (metadata == null || !metadata.isRegularFile) {
                throw FileNotFoundException("Local comic file not found: $sourcePathStr")
            }
            val privateDirCanonical = runCatching { fileSystem.canonicalize(localComicsDir).toString() }
                .getOrDefault(localComicsDir.toString())
            val sourceCanonical = runCatching { fileSystem.canonicalize(sourcePath).toString() }
                .getOrDefault(sourcePath.toString())
            if (sourceCanonical.startsWith(privateDirCanonical)) {
                return PersistedUriResult(
                    uri = pathToFileUri(sourcePath),
                    createdPrivateFile = null,
                )
            }
            return copyFileToPrivateStorage(sourcePath)
        }

        return copyToPrivateStorage(sourceUriString, parsedUri)
    }

    @OptIn(ExperimentalUuidApi::class)
    private fun copyToPrivateStorage(
        sourceUriString: String,
        parsedUri: Uri,
    ): PersistedUriResult {
        fileSystem.createDirectories(localComicsDir)
        val fileName = "${sha256Hex(sourceUriString).take(24)}_${Uuid.random().toString().take(8)}.cbz"
        val destPath = localComicsDir / fileName
        val inputStream = context.contentResolver.openInputStream(parsedUri)
            ?: throw FileNotFoundException("Unable to open stream for URI: $sourceUriString")
        try {
            inputStream.source().use { src ->
                fileSystem.sink(destPath).buffer().use { dst ->
                    dst.writeAll(src)
                }
            }
            if ((fileSystem.metadataOrNull(destPath)?.size ?: 0L) == 0L) {
                fileSystem.delete(destPath)
                throw IOException("Imported archive is empty: $sourceUriString")
            }
        } catch (t: Throwable) {
            runCatching { fileSystem.delete(destPath) }
            throw t
        }
        return PersistedUriResult(
            uri = pathToFileUri(destPath),
            createdPrivateFile = destPath,
        )
    }

    private fun copyFileToPrivateStorage(sourcePath: Path): PersistedUriResult {
        fileSystem.createDirectories(localComicsDir)
        val canonicalSource = runCatching { fileSystem.canonicalize(sourcePath).toString() }
            .getOrDefault(sourcePath.toString())
        val hash = sha256Hex(canonicalSource)
        val destPath = localComicsDir / "$hash.cbz"
        val existedBefore = fileSystem.exists(destPath)
        try {
            if (existedBefore) {
                fileSystem.delete(destPath)
            }
            fileSystem.copy(sourcePath, destPath)
        } catch (t: Throwable) {
            if (!existedBefore) {
                runCatching { fileSystem.delete(destPath) }
            }
            throw t
        }
        return PersistedUriResult(
            uri = pathToFileUri(destPath),
            createdPrivateFile = if (existedBefore) null else destPath,
        )
    }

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

    private fun pathToFileUri(path: Path): String =
        Uri.Builder().scheme("file").authority("").path(path.toString()).build().toString()

    private fun resolveDisplayName(uri: Uri): String {
        if (uri.scheme.equals("content", ignoreCase = true)) {
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            val name = cursor.getString(idx)
                            if (!name.isNullOrBlank()) return name
                        }
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "Local Comic"
    }

    private fun stripArchiveExtension(name: String): String =
        name.replace(Regex("\\.(cbz|zip)$", RegexOption.IGNORE_CASE), "").ifBlank { name }

    private fun sha256Hex(input: String): String =
        input.encodeUtf8().sha256().hex()
}
