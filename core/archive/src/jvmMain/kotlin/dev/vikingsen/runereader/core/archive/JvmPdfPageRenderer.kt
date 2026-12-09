package dev.vikingsen.runereader.core.archive

import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import okio.Buffer
import okio.FileSystem
import org.apache.pdfbox.Loader
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import javax.imageio.ImageIO
import kotlin.math.max
import kotlin.math.roundToInt

class JvmPdfPageRenderer(
    private val uriResolver: ArchiveUriResolver = JvmArchiveUriResolver(),
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : PdfPageRenderer {

    override fun isPdf(uriOrPath: String): Boolean = runCatching {
        val path = uriResolver.resolveToPath(uriOrPath)
        PdfPageRenderer.hasPdfMagic(path, fileSystem)
    }.getOrDefault(false)

    override fun getPageCount(uriOrPath: String): Result<Int> = runCatching {
        withDocument(uriOrPath) { document ->
            val count = document.numberOfPages
            require(count > 0) { "PDF document contains no pages" }
            count
        }
    }

    override fun getPageDimensions(uriOrPath: String): Result<List<PdfPageSize>> = runCatching {
        withDocument(uriOrPath) { document ->
            val count = document.numberOfPages
            require(count > 0) { "PDF document contains no pages" }
            List(count) { index ->
                val page = document.getPage(index)
                val box = page.cropBox ?: page.mediaBox
                val rotation = ((page.rotation % 360) + 360) % 360
                val rawW = max(1, box.width.roundToInt())
                val rawH = max(1, box.height.roundToInt())
                val (width, height) = if (rotation == 90 || rotation == 270) {
                    rawH to rawW
                } else {
                    rawW to rawH
                }
                PdfPageSize(
                    pageNumber = index,
                    width = width,
                    height = height,
                )
            }
        }
    }

    override fun renderPageToPng(
        uriOrPath: String,
        pageIndex: Int,
        maxDimensionPx: Int,
    ): Result<ByteArray> = runCatching {
        withDocument(uriOrPath) { document ->
            require(pageIndex in 0 until document.numberOfPages) {
                "PDF page index $pageIndex out of bounds (pageCount=${document.numberOfPages})"
            }
            val page = document.getPage(pageIndex)
            val box = page.cropBox ?: page.mediaBox
            val maxPt = max(1f, max(box.width, box.height))
            val scale = (maxDimensionPx.toFloat() / maxPt).coerceIn(0.25f, 4.0f)

            val pdfRenderer = PDFRenderer(document)
            val image = pdfRenderer.renderImage(pageIndex, scale, ImageType.RGB)
            val out = ByteArrayOutputStream()
            check(ImageIO.write(image, "png", out)) {
                "Failed to encode rendered PDF page $pageIndex to PNG"
            }
            out.toByteArray()
        }
    }

    private fun <T> withDocument(
        uriOrPath: String,
        block: (PDDocument) -> T,
    ): T {
        val path = uriResolver.resolveToPath(uriOrPath)
        val file = path.toFile()
        if (!file.exists()) {
            throw FileNotFoundException("PDF file not found: $path")
        }
        val document = try {
            Loader.loadPDF(file)
        } catch (e: InvalidPasswordException) {
            throw PdfPasswordProtectedException(cause = e)
        }
        return document.use(block)
    }
}

internal actual suspend fun renderPdfPageForCoil(
    renderer: PdfPageRenderer,
    uri: String,
    pageIndex: Int,
    maxDimensionPx: Int,
    options: Options,
): FetchResult {
    val pngBytes = renderer.renderPageToPng(uri, pageIndex, maxDimensionPx).getOrThrow()
    return SourceFetchResult(
        source = ImageSource(
            source = Buffer().write(pngBytes),
            fileSystem = FileSystem.SYSTEM,
        ),
        mimeType = "image/png",
        dataSource = DataSource.DISK,
    )
}
