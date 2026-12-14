package dev.vikingsen.runereader.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import dev.vikingsen.runereader.core.archive.ArchivePageExtractor
import dev.vikingsen.runereader.core.archive.PdfPageRenderer
import dev.vikingsen.runereader.core.database.dao.LocalComicDao
import dev.vikingsen.runereader.core.database.dao.ReadingProgressDao
import dev.vikingsen.runereader.core.database.dao.SeriesReaderOverrideDao
import dev.vikingsen.runereader.core.epub.EpubDocumentParser
import dev.vikingsen.runereader.core.network.KosyncHasher
import dev.vikingsen.runereader.data.offline.AndroidAppStorageProvider
import dev.vikingsen.runereader.data.offline.AppStorageProvider
import java.io.FileInputStream
import java.nio.ByteBuffer
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import okio.ByteString.Companion.encodeUtf8
import okio.FileNotFoundException
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.source

class AndroidLocalComicUriHandler(
    private val context: Context,
    private val storageProvider: AppStorageProvider,
) : LocalComicUriHandler {

    private val fileSystem: FileSystem
        get() = storageProvider.fileSystem

    override fun resolveDisplayName(uri: String): String {
        val parsedUri = Uri.parse(uri)
        if (parsedUri.scheme.equals("content", ignoreCase = true)) {
            runCatching {
                context.contentResolver.query(
                    parsedUri,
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
        return parsedUri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "Local Comic"
    }

    override fun resolvePersistedUri(
        sourceUri: String,
        isActionView: Boolean,
        localComicsDir: Path,
    ): PersistedLocalComicUri {
        val parsedUri = Uri.parse(sourceUri)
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
                return PersistedLocalComicUri(sourceUri, createdPrivateFile = null)
            }
            return copyToPrivateStorage(sourceUri, parsedUri, localComicsDir)
        }

        if (scheme == "file" || scheme == null) {
            val sourcePathStr = parsedUri.path ?: sourceUri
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
                return PersistedLocalComicUri(
                    uri = pathToFileUri(sourcePath),
                    createdPrivateFile = null,
                )
            }
            return copyFileToPrivateStorage(sourcePath, localComicsDir)
        }

        return copyToPrivateStorage(sourceUri, parsedUri, localComicsDir)
    }

    override fun extractFilePathIfFileUri(uri: String): Path? {
        val parsed = runCatching { Uri.parse(uri) }.getOrNull() ?: return null
        if (!parsed.scheme.equals("file", ignoreCase = true)) return null
        return parsed.path?.toPath()
    }

    override fun computePartialMd5(uri: String): String? = runCatching {
        val parsed = Uri.parse(uri)
        if (parsed.scheme.equals("content", ignoreCase = true)) {
            context.contentResolver.openFileDescriptor(parsed, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).channel.use { channel ->
                    val fileSize = channel.size()
                    if (fileSize <= 0L) return null
                    KosyncHasher.partialMd5 { offset, buffer ->
                        if (offset >= fileSize) return@partialMd5 0
                        channel.position(offset)
                        val byteBuffer = ByteBuffer.wrap(buffer)
                        var totalRead = 0
                        while (byteBuffer.hasRemaining()) {
                            val read = channel.read(byteBuffer)
                            if (read <= 0) break
                            totalRead += read
                        }
                        totalRead
                    }
                }
            }
        } else {
            val filePath = extractFilePathIfFileUri(uri) ?: uri.toPath()
            fileSystem.openReadOnly(filePath).use { handle ->
                val fileSize = handle.size()
                if (fileSize <= 0L) return null
                KosyncHasher.partialMd5 { offset, buffer ->
                    if (offset >= fileSize) return@partialMd5 0
                    handle.read(offset, buffer, 0, buffer.size)
                }
            }
        }
    }.getOrNull()

    override fun copyUriToFile(sourceUri: String, destPath: Path) {
        destPath.parent?.let { fileSystem.createDirectories(it) }
        if (fileSystem.exists(destPath)) {
            fileSystem.delete(destPath)
        }
        val parsed = Uri.parse(sourceUri)
        if (parsed.scheme.equals("content", ignoreCase = true)) {
            val inputStream = context.contentResolver.openInputStream(parsed)
                ?: throw FileNotFoundException("Unable to open stream for URI: $sourceUri")
            inputStream.source().use { src ->
                fileSystem.sink(destPath).buffer().use { dst ->
                    dst.writeAll(src)
                }
            }
        } else {
            val filePath = extractFilePathIfFileUri(sourceUri) ?: sourceUri.toPath()
            fileSystem.copy(filePath, destPath)
        }
    }

    @OptIn(ExperimentalUuidApi::class)
    private fun copyToPrivateStorage(
        sourceUriString: String,
        parsedUri: Uri,
        localComicsDir: Path,
    ): PersistedLocalComicUri {
        fileSystem.createDirectories(localComicsDir)
        val displayName = resolveDisplayName(sourceUriString)
        val mimeType = runCatching { context.contentResolver.getType(parsedUri) }.getOrNull()
        val ext = when {
            displayName.endsWith(".epub", ignoreCase = true) ||
                mimeType.equals("application/epub+zip", ignoreCase = true) -> "epub"
            displayName.endsWith(".pdf", ignoreCase = true) ||
                mimeType.equals("application/pdf", ignoreCase = true) -> "pdf"
            else -> "cbz"
        }
        val fileName = "${sha256Hex(sourceUriString).take(24)}_${Uuid.random().toString().take(8)}.$ext"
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
        return PersistedLocalComicUri(
            uri = pathToFileUri(destPath),
            createdPrivateFile = destPath,
        )
    }

    private fun copyFileToPrivateStorage(
        sourcePath: Path,
        localComicsDir: Path,
    ): PersistedLocalComicUri {
        fileSystem.createDirectories(localComicsDir)
        val canonicalSource = runCatching { fileSystem.canonicalize(sourcePath).toString() }
            .getOrDefault(sourcePath.toString())
        val hash = sha256Hex(canonicalSource)
        val ext = when {
            sourcePath.name.endsWith(".epub", ignoreCase = true) -> "epub"
            sourcePath.name.endsWith(".pdf", ignoreCase = true) -> "pdf"
            else -> "cbz"
        }
        val destPath = localComicsDir / "$hash.$ext"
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
        return PersistedLocalComicUri(
            uri = pathToFileUri(destPath),
            createdPrivateFile = if (existedBefore) null else destPath,
        )
    }

    private fun pathToFileUri(path: Path): String =
        Uri.Builder().scheme("file").authority("").path(path.toString()).build().toString()

    private fun sha256Hex(input: String): String =
        input.encodeUtf8().sha256().hex()
}

fun LocalComicRepositoryImpl(
    context: Context,
    localComicDao: LocalComicDao,
    readingProgressDao: ReadingProgressDao,
    seriesReaderOverrideDao: SeriesReaderOverrideDao,
    archiveExtractor: ArchivePageExtractor,
    pdfPageRenderer: PdfPageRenderer? = null,
    epubParser: EpubDocumentParser? = null,
    clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    storageProvider: AppStorageProvider = AndroidAppStorageProvider(context),
): LocalComicRepositoryImpl = LocalComicRepositoryImpl(
    localComicDao = localComicDao,
    readingProgressDao = readingProgressDao,
    seriesReaderOverrideDao = seriesReaderOverrideDao,
    archiveExtractor = archiveExtractor,
    storageProvider = storageProvider,
    uriHandler = AndroidLocalComicUriHandler(context = context, storageProvider = storageProvider),
    pdfPageRenderer = pdfPageRenderer,
    epubParser = epubParser,
    clock = clock,
)
