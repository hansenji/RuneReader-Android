package dev.vikingsen.runereader.core.archive

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import dev.vikingsen.runereader.core.model.PageSource
import kotlinx.coroutines.test.runTest
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.encryption.AccessPermission
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.Color
import java.io.File
import javax.imageio.ImageIO

class JvmPdfPageRendererTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val renderer = JvmPdfPageRenderer()

    private fun createSamplePdf(name: String = "sample.pdf"): File {
        val file = tempFolder.newFile(name)
        PDDocument().use { doc ->
            // Page 0: portrait 200x300
            val p0 = PDPage(PDRectangle(200f, 300f))
            doc.addPage(p0)
            PDPageContentStream(doc, p0).use { cs ->
                cs.setNonStrokingColor(Color.RED)
                cs.addRect(10f, 10f, 50f, 50f)
                cs.fill()
            }

            // Page 1: landscape/wide 400x200
            val p1 = PDPage(PDRectangle(400f, 200f))
            doc.addPage(p1)

            // Page 2: portrait 200x300 rotated 90 degrees -> effective 300x200
            val p2 = PDPage(PDRectangle(200f, 300f)).apply { rotation = 90 }
            doc.addPage(p2)

            doc.save(file)
        }
        return file
    }

    private fun createEncryptedPdf(name: String = "encrypted.pdf"): File {
        val file = tempFolder.newFile(name)
        PDDocument().use { doc ->
            doc.addPage(PDPage(PDRectangle.A4))
            val policy = StandardProtectionPolicy("ownerpass", "userpass", AccessPermission())
            doc.protect(policy)
            doc.save(file)
        }
        return file
    }

    @Test
    fun `isPdf detects valid PDF magic header and rejects non-PDF files`() {
        val pdf = createSamplePdf()
        val notPdf = tempFolder.newFile("not.cbz").apply { writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04)) }
        val missing = File(tempFolder.root, "missing.pdf")

        assertTrue(renderer.isPdf(pdf.absolutePath))
        assertTrue(renderer.isPdf(pdf.toURI().toString()))
        assertFalse(renderer.isPdf(notPdf.absolutePath))
        assertFalse(renderer.isPdf(missing.absolutePath))
    }

    @Test
    fun `getPageCount and getPageDimensions return accurate sizes including rotation`() {
        val pdf = createSamplePdf()

        assertEquals(3, renderer.getPageCount(pdf.absolutePath).getOrThrow())
        val dims = renderer.getPageDimensions(pdf.absolutePath).getOrThrow()
        assertEquals(3, dims.size)

        assertEquals(PdfPageSize(0, 200, 300), dims[0])
        assertEquals(PdfPageSize(1, 400, 200), dims[1])
        assertEquals(PdfPageSize(2, 300, 200), dims[2])
    }

    @Test
    fun `renderPageToPng produces valid decodable PNG scaled to maxDimensionPx`() {
        val pdf = createSamplePdf()
        val pngBytes = renderer.renderPageToPng(
            uriOrPath = pdf.absolutePath,
            pageIndex = 0,
            maxDimensionPx = 600,
        ).getOrThrow()

        // PNG magic bytes: 89 50 4E 47
        assertTrue(pngBytes.size > 100)
        assertEquals(0x89.toByte(), pngBytes[0])
        assertEquals(0x50.toByte(), pngBytes[1])
        assertEquals(0x4E.toByte(), pngBytes[2])
        assertEquals(0x47.toByte(), pngBytes[3])

        val decoded = ImageIO.read(pngBytes.inputStream())
        assertEquals(400, decoded.width)
        assertEquals(600, decoded.height)
    }

    @Test
    fun `out of bounds page index fails`() {
        val pdf = createSamplePdf()
        assertTrue(renderer.renderPageToPng(pdf.absolutePath, -1).isFailure)
        assertTrue(renderer.renderPageToPng(pdf.absolutePath, 3).isFailure)
    }

    @Test
    fun `corrupt PDF fails cleanly`() {
        val corrupt = tempFolder.newFile("corrupt.pdf").apply {
            writeText("%PDF-1.7\nnot valid pdf content")
        }
        assertTrue(renderer.getPageCount(corrupt.absolutePath).isFailure)
        assertTrue(renderer.renderPageToPng(corrupt.absolutePath, 0).isFailure)
    }

    @Test
    fun `password-protected PDF throws PdfPasswordProtectedException`() {
        val encrypted = createEncryptedPdf()
        val result = renderer.getPageCount(encrypted.absolutePath)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is PdfPasswordProtectedException)
    }

    @Test
    fun `PdfPageKeyer and PdfPageFetcherFactory fetch rendered PNG`() = runTest {
        val pdf = createSamplePdf()
        val pageSource = PageSource.PdfPage(
            pageNumber = 0,
            documentId = 42L,
            uri = pdf.toURI().toString(),
        )
        val options = Options(PlatformContext.INSTANCE)
        val key = PdfPageKeyer().key(pageSource, options)
        assertEquals("pdf:${pageSource.uri}#0", key)

        val factory = PdfPageFetcherFactory(renderer)
        val fetcher = factory.create(pageSource, options, ImageLoader(PlatformContext.INSTANCE))
        val fetchResult = fetcher.fetch() as SourceFetchResult
        assertEquals("image/png", fetchResult.mimeType)
        val bytes = fetchResult.source.source().readByteArray()
        assertTrue(bytes.size > 100)
    }
}
