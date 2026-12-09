package dev.vikingsen.runereader.core.archive

import okio.FileSystem
import okio.Path
import okio.buffer

data class PdfPageSize(
    val pageNumber: Int,
    val width: Int,
    val height: Int,
)

class PdfPasswordProtectedException(
    message: String = "Password-protected PDFs are not supported",
    cause: Throwable? = null,
) : Exception(message, cause)

interface PdfPageRenderer {
    fun isPdf(uriOrPath: String): Boolean
    fun getPageCount(uriOrPath: String): Result<Int>
    fun getPageDimensions(uriOrPath: String): Result<List<PdfPageSize>>
    fun renderPageToPng(
        uriOrPath: String,
        pageIndex: Int,
        maxDimensionPx: Int = DEFAULT_RENDER_MAX_DIMENSION_PX,
    ): Result<ByteArray>

    companion object {
        const val DEFAULT_RENDER_MAX_DIMENSION_PX = 2400
        const val COVER_THUMBNAIL_MAX_DIMENSION_PX = 600

        private val PDF_MAGIC = byteArrayOf(
            0x25, // '%'
            0x50, // 'P'
            0x44, // 'D'
            0x46, // 'F'
            0x2D, // '-'
        )

        fun isPdfHeader(bytes: ByteArray, length: Int = bytes.size): Boolean {
            if (length < PDF_MAGIC.size) return false
            for (i in PDF_MAGIC.indices) {
                if (bytes[i] != PDF_MAGIC[i]) return false
            }
            return true
        }

        fun hasPdfMagic(
            path: Path,
            fileSystem: FileSystem = FileSystem.SYSTEM,
        ): Boolean = runCatching {
            if (!fileSystem.exists(path)) return false
            val header = ByteArray(PDF_MAGIC.size)
            val read = fileSystem.source(path).buffer().use { source ->
                var offset = 0
                while (offset < header.size) {
                    val n = source.read(header, offset, header.size - offset)
                    if (n < 0) break
                    offset += n
                }
                offset
            }
            isPdfHeader(header, read)
        }.getOrDefault(false)
    }
}
