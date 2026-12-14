package dev.vikingsen.runereader.data.repository

import dev.vikingsen.runereader.core.network.KosyncHasher
import dev.vikingsen.runereader.data.offline.AppStorageProvider
import java.io.File
import java.net.URI
import okio.ByteString.Companion.encodeUtf8
import okio.FileNotFoundException
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

class JvmLocalComicUriHandler(
    private val storageProvider: AppStorageProvider,
) : LocalComicUriHandler {

    private val fileSystem: FileSystem
        get() = storageProvider.fileSystem

    override fun resolveDisplayName(uri: String): String {
        val path = extractFilePathIfFileUri(uri)?.toString() ?: uri
        val fileName = path.substringAfterLast('/').substringAfterLast('\\')
        return fileName.takeIf { it.isNotBlank() } ?: "Local Comic"
    }

    override fun resolvePersistedUri(
        sourceUri: String,
        isActionView: Boolean,
        localComicsDir: Path,
    ): PersistedLocalComicUri {
        val sourcePath = extractFilePathIfFileUri(sourceUri) ?: sourceUri.toPath()
        val metadata = fileSystem.metadataOrNull(sourcePath)
        if (metadata == null || !metadata.isRegularFile) {
            throw FileNotFoundException("Local comic file not found: $sourcePath")
        }
        val privateDirCanonical = runCatching { fileSystem.canonicalize(localComicsDir).toString() }
            .getOrDefault(localComicsDir.toString())
        val sourceCanonical = runCatching { fileSystem.canonicalize(sourcePath).toString() }
            .getOrDefault(sourcePath.toString())
        if (sourceCanonical.startsWith(privateDirCanonical)) {
            return PersistedLocalComicUri(
                uri = File(sourcePath.toString()).toURI().toString(),
                createdPrivateFile = null,
            )
        }
        fileSystem.createDirectories(localComicsDir)
        val hash = sourceCanonical.encodeUtf8().sha256().hex()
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
            uri = File(destPath.toString()).toURI().toString(),
            createdPrivateFile = if (existedBefore) null else destPath,
        )
    }

    override fun extractFilePathIfFileUri(uri: String): Path? {
        if (!uri.startsWith("file:", ignoreCase = true)) return null
        return runCatching { URI(uri).path?.toPath() }.getOrNull()
    }

    override fun copyUriToFile(sourceUri: String, destPath: Path) {
        val sourcePath = extractFilePathIfFileUri(sourceUri) ?: sourceUri.toPath()
        destPath.parent?.let { fileSystem.createDirectories(it) }
        if (fileSystem.exists(destPath)) {
            fileSystem.delete(destPath)
        }
        fileSystem.copy(sourcePath, destPath)
    }

    override fun computePartialMd5(uri: String): String? = runCatching {
        val path = extractFilePathIfFileUri(uri) ?: uri.toPath()
        fileSystem.openReadOnly(path).use { handle ->
            val fileSize = handle.size()
            if (fileSize <= 0L) return null
            KosyncHasher.partialMd5 { offset, buffer ->
                if (offset >= fileSize) return@partialMd5 0
                handle.read(offset, buffer, 0, buffer.size)
            }
        }
    }.getOrNull()
}
