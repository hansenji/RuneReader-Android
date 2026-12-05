package dev.vikingsen.runereader.core.archive

import java.io.InputStream

data class ArchivePageEntry(
    val index: Int,
    val entryName: String,
    val sizeBytes: Long,
)

interface ArchivePageExtractor {
    fun listPages(uriOrPath: String): Result<List<ArchivePageEntry>>
    fun openPageStream(uriOrPath: String, entryName: String): Result<InputStream>
    fun decodePageBounds(uriOrPath: String, entryName: String): Result<Pair<Int, Int>>
}
