package dev.vikingsen.runereader.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import dev.vikingsen.runereader.core.archive.ArchivePageExtractor
import dev.vikingsen.runereader.core.database.dao.LocalComicDao
import dev.vikingsen.runereader.core.database.dao.ReadingProgressDao
import dev.vikingsen.runereader.core.database.entity.LocalComicEntity
import dev.vikingsen.runereader.core.model.LocalComic
import dev.vikingsen.runereader.data.mapper.toDomain
import dev.vikingsen.runereader.domain.repository.LocalComicRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

class LocalComicRepositoryImpl(
    private val context: Context,
    private val localComicDao: LocalComicDao,
    private val readingProgressDao: ReadingProgressDao,
    private val archiveExtractor: ArchivePageExtractor,
    private val clock: () -> Long = System::currentTimeMillis,
) : LocalComicRepository {

    private val localComicsDir: File
        get() = File(context.filesDir, "local_comics")

    private val localCoversDir: File
        get() = File(context.filesDir, "local_covers")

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
        var createdCoverFile: File? = null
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
        createdPrivateFile: File?,
        createdCoverFile: File?,
    ) {
        createdPrivateFile?.let { file ->
            runCatching { file.delete() }
        }
        createdCoverFile?.let { file ->
            runCatching { file.delete() }
        }
    }

    override suspend fun deleteLocalComic(id: Long) {
        withContext(Dispatchers.IO) {
            val existing = localComicDao.getById(id)
            if (existing != null) {
                existing.coverCachePath?.let { path ->
                    runCatching { File(path).delete() }
                }
                val parsed = runCatching { Uri.parse(existing.uri) }.getOrNull()
                if (parsed?.scheme.equals("file", ignoreCase = true)) {
                    val path = parsed?.path
                    if (path != null) {
                        val file = File(path)
                        val privateDirPath = localComicsDir.canonicalPath
                        val fileCanonical = runCatching { file.canonicalPath }.getOrNull()
                        if (fileCanonical != null && fileCanonical.startsWith(privateDirPath)) {
                            runCatching { file.delete() }
                        }
                    }
                }
            }
            readingProgressDao.deleteByLocalComicId(id)
            localComicDao.deleteById(id)
        }
    }

    private data class PersistedUriResult(
        val uri: String,
        val createdPrivateFile: File?,
    )

    private data class CoverImageResult(
        val path: String,
        val createdFile: File?,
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
            val sourcePath = parsedUri.path ?: sourceUriString
            val sourceFile = File(sourcePath)
            if (!sourceFile.exists() || !sourceFile.isFile) {
                throw FileNotFoundException("Local comic file not found: $sourcePath")
            }
            val privateDirCanonical = localComicsDir.canonicalPath
            if (sourceFile.canonicalPath.startsWith(privateDirCanonical)) {
                return PersistedUriResult(
                    uri = Uri.fromFile(sourceFile).toString(),
                    createdPrivateFile = null,
                )
            }
            return copyFileToPrivateStorage(sourceFile)
        }

        return copyToPrivateStorage(sourceUriString, parsedUri)
    }

    private fun copyToPrivateStorage(
        sourceUriString: String,
        parsedUri: Uri,
    ): PersistedUriResult {
        if (!localComicsDir.exists() && !localComicsDir.mkdirs() && !localComicsDir.isDirectory) {
            throw IOException("Failed to create local comics directory")
        }
        val fileName = "${sha256Hex(sourceUriString).take(24)}_${UUID.randomUUID().toString().take(8)}.cbz"
        val destFile = File(localComicsDir, fileName)
        val inputStream = context.contentResolver.openInputStream(parsedUri)
            ?: throw FileNotFoundException("Unable to open stream for URI: $sourceUriString")
        try {
            inputStream.use { src ->
                destFile.outputStream().use { dst ->
                    src.copyTo(dst)
                }
            }
            if (destFile.length() == 0L) {
                destFile.delete()
                throw IOException("Imported archive is empty: $sourceUriString")
            }
        } catch (t: Throwable) {
            runCatching { destFile.delete() }
            throw t
        }
        return PersistedUriResult(
            uri = Uri.fromFile(destFile).toString(),
            createdPrivateFile = destFile,
        )
    }

    private fun copyFileToPrivateStorage(sourceFile: File): PersistedUriResult {
        if (!localComicsDir.exists() && !localComicsDir.mkdirs() && !localComicsDir.isDirectory) {
            throw IOException("Failed to create local comics directory")
        }
        val hash = sha256Hex(sourceFile.canonicalPath)
        val destFile = File(localComicsDir, "$hash.cbz")
        val existedBefore = destFile.exists()
        try {
            sourceFile.inputStream().use { src ->
                destFile.outputStream().use { dst ->
                    src.copyTo(dst)
                }
            }
        } catch (t: Throwable) {
            if (!existedBefore) {
                runCatching { destFile.delete() }
            }
            throw t
        }
        return PersistedUriResult(
            uri = Uri.fromFile(destFile).toString(),
            createdPrivateFile = if (existedBefore) null else destFile,
        )
    }

    private fun extractCoverImage(
        persistedUri: String,
        firstEntryName: String,
    ): CoverImageResult? = runCatching {
        if (!localCoversDir.exists() && !localCoversDir.mkdirs() && !localCoversDir.isDirectory) {
            return null
        }
        val ext = firstEntryName.substringAfterLast('.', "img").lowercase()
        val coverFile = File(localCoversDir, "${sha256Hex(persistedUri)}.$ext")
        val existedBefore = coverFile.exists()
        try {
            archiveExtractor.openPageStream(persistedUri, firstEntryName).getOrThrow().use { src ->
                coverFile.outputStream().use { dst ->
                    src.copyTo(dst)
                }
            }
        } catch (t: Throwable) {
            if (!existedBefore) {
                runCatching { coverFile.delete() }
            }
            throw t
        }
        CoverImageResult(
            path = coverFile.absolutePath,
            createdFile = if (existedBefore) null else coverFile,
        )
    }.getOrNull()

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

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
