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
}
