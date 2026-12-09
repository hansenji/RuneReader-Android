package dev.vikingsen.runereader.core.archive

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import coil3.asImage
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.ImageFetchResult
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import okio.Buffer
import okio.FileSystem
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

class AndroidPdfPageRenderer(
    private val uriResolver: ArchiveUriResolver,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : PdfPageRenderer {

    private val renderLock = Any()

    override fun isPdf(uriOrPath: String): Boolean = runCatching {
        val path = uriResolver.resolveToPath(uriOrPath)
        PdfPageRenderer.hasPdfMagic(path, fileSystem)
    }.getOrDefault(false)

    override fun getPageCount(uriOrPath: String): Result<Int> = runCatching {
        withPdfRenderer(uriOrPath) { renderer ->
            val count = renderer.pageCount
            require(count > 0) { "PDF document contains no pages" }
            count
        }
    }

    override fun getPageDimensions(uriOrPath: String): Result<List<PdfPageSize>> = runCatching {
        withPdfRenderer(uriOrPath) { renderer ->
            val count = renderer.pageCount
            require(count > 0) { "PDF document contains no pages" }
            List(count) { index ->
                renderer.openPage(index).use { page ->
                    PdfPageSize(
                        pageNumber = index,
                        width = page.width,
                        height = page.height,
                    )
                }
            }
        }
    }

    fun renderPageToBitmap(
        uriOrPath: String,
        pageIndex: Int,
        maxDimensionPx: Int = PdfPageRenderer.DEFAULT_RENDER_MAX_DIMENSION_PX,
    ): Result<Bitmap> = runCatching {
        withPdfRenderer(uriOrPath) { renderer ->
            require(pageIndex in 0 until renderer.pageCount) {
                "PDF page index $pageIndex out of bounds (pageCount=${renderer.pageCount})"
            }
            renderer.openPage(pageIndex).use { page ->
                val srcW = max(1, page.width)
                val srcH = max(1, page.height)
                val maxSrc = max(srcW, srcH).toFloat()
                val scale = (maxDimensionPx.toFloat() / maxSrc).coerceIn(0.25f, 4.0f)
                val targetW = max(1, (srcW * scale).roundToInt())
                val targetH = max(1, (srcH * scale).roundToInt())

                val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                try {
                    Canvas(bitmap).drawColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                } catch (t: Throwable) {
                    bitmap.recycle()
                    throw t
                }
            }
        }
    }

    override fun renderPageToPng(
        uriOrPath: String,
        pageIndex: Int,
        maxDimensionPx: Int,
    ): Result<ByteArray> = runCatching {
        val bitmap = renderPageToBitmap(uriOrPath, pageIndex, maxDimensionPx).getOrThrow()
        try {
            val out = ByteArrayOutputStream()
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                "Failed to compress rendered PDF page $pageIndex to PNG"
            }
            out.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }

    private fun <T> withPdfRenderer(
        uriOrPath: String,
        block: (PdfRenderer) -> T,
    ): T = synchronized(renderLock) {
        val path = uriResolver.resolveToPath(uriOrPath)
        val file = path.toFile()
        if (!file.exists()) {
            throw java.io.FileNotFoundException("PDF file not found: $path")
        }
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        pfd.use { descriptor ->
            val renderer = try {
                PdfRenderer(descriptor)
            } catch (e: SecurityException) {
                throw PdfPasswordProtectedException(cause = e)
            }
            renderer.use(block)
        }
    }
}

internal actual suspend fun renderPdfPageForCoil(
    renderer: PdfPageRenderer,
    uri: String,
    pageIndex: Int,
    maxDimensionPx: Int,
    options: Options,
): FetchResult {
    if (renderer is AndroidPdfPageRenderer) {
        val bitmap = renderer.renderPageToBitmap(uri, pageIndex, maxDimensionPx).getOrThrow()
        return ImageFetchResult(
            image = bitmap.asImage(),
            isSampled = false,
            dataSource = DataSource.DISK,
        )
    }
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
