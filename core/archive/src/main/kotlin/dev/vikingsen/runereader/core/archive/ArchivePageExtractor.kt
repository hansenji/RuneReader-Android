package dev.vikingsen.runereader.core.archive

import okio.BufferedSource

data class ArchivePageEntry(
    val index: Int,
    val entryName: String,
    val sizeBytes: Long,
)

interface ArchivePageExtractor {
    fun listPages(uriOrPath: String): Result<List<ArchivePageEntry>>
    fun openPageSource(uriOrPath: String, entryName: String): Result<BufferedSource>
    fun decodePageBounds(uriOrPath: String, entryName: String): Result<Pair<Int, Int>>
    fun readComicInfo(uriOrPath: String): Result<ComicInfoMetadata?> = Result.success(null)
}
