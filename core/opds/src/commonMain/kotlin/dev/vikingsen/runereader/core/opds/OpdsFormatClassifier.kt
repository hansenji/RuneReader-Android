package dev.vikingsen.runereader.core.opds

import dev.vikingsen.runereader.core.model.ContentFormat

object OpdsFormatClassifier {

    data class ClassifiedFormat(
        val format: ContentFormat?,
        val label: String,
        val fileExtension: String,
    )

    fun classify(mimeType: String?, href: String): ClassifiedFormat {
        val cleanMime = mimeType?.substringBefore(';')?.trim()?.lowercase()
        val pathLower = href.substringBefore('#').substringBefore('?').lowercase()

        return when {
            cleanMime == "application/epub+zip" || pathLower.endsWith(".epub") ->
                ClassifiedFormat(ContentFormat.EPUB, "EPUB", "epub")

            cleanMime == "application/pdf" || pathLower.endsWith(".pdf") ->
                ClassifiedFormat(ContentFormat.PDF, "PDF", "pdf")

            cleanMime == "application/vnd.comicbook+zip" ||
                cleanMime == "application/x-cbz" ||
                cleanMime == "application/cbz" ||
                pathLower.endsWith(".cbz") ->
                ClassifiedFormat(ContentFormat.ARCHIVE, "CBZ", "cbz")

            cleanMime == "application/zip" && (pathLower.endsWith(".zip") || pathLower.contains("cbz")) ->
                ClassifiedFormat(ContentFormat.ARCHIVE, "CBZ", "cbz")

            cleanMime == "application/vnd.comicbook-rar" ||
                cleanMime == "application/x-cbr" ||
                pathLower.endsWith(".cbr") ->
                ClassifiedFormat(null, "CBR", "cbr")

            cleanMime == "application/x-mobipocket-ebook" || pathLower.endsWith(".mobi") ->
                ClassifiedFormat(null, "MOBI", "mobi")

            cleanMime == "application/vnd.amazon.ebook" || pathLower.endsWith(".azw3") || pathLower.endsWith(".azw") ->
                ClassifiedFormat(null, "AZW3", "azw3")

            cleanMime == "application/fb2+xml" || pathLower.endsWith(".fb2") ->
                ClassifiedFormat(null, "FB2", "fb2")

            else -> {
                val ext = pathLower.substringAfterLast('/', "").substringAfterLast('.', "")
                    .takeIf { it.length in 2..5 && it.all(Char::isLetterOrDigit) }
                ClassifiedFormat(
                    format = null,
                    label = ext?.uppercase() ?: "FILE",
                    fileExtension = ext ?: "bin",
                )
            }
        }
    }
}
