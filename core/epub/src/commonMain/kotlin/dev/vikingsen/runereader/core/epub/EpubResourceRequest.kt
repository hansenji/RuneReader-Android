package dev.vikingsen.runereader.core.epub

data class EpubResourceRequest(
    val documentId: Long,
    val epubUri: String,
    val resourcePath: String,
)
