package dev.vikingsen.runereader.data.repository

import okio.Path

data class PersistedLocalComicUri(
    val uri: String,
    val createdPrivateFile: Path?,
)

interface LocalComicUriHandler {
    fun resolveDisplayName(uri: String): String
    fun resolvePersistedUri(
        sourceUri: String,
        isActionView: Boolean,
        localComicsDir: Path,
    ): PersistedLocalComicUri
    fun extractFilePathIfFileUri(uri: String): Path?
    fun computePartialMd5(uri: String): String? = null
    fun copyUriToFile(sourceUri: String, destPath: Path) {
        val path = extractFilePathIfFileUri(sourceUri) ?: okio.Path.Companion.run {
            throw UnsupportedOperationException("copyUriToFile not supported for URI: $sourceUri")
        }
        okio.FileSystem.SYSTEM.copy(path, destPath)
    }
}
