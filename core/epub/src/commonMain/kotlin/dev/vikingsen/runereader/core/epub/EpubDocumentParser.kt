package dev.vikingsen.runereader.core.epub

interface EpubDocumentParser {
    suspend fun parseBook(uri: String): Result<EpubBook>

    suspend fun loadChapter(book: EpubBook, spineIndex: Int): Result<EpubChapterContent>

    suspend fun extractCoverImage(uri: String): Result<ByteArray?>

    suspend fun readResource(uri: String, resourcePath: String): Result<ByteArray>
}
