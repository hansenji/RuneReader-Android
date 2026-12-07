package dev.vikingsen.runereader.core.archive

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class JvmCbzArchiveExtractorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun listPagesAndDecodeBoundsOnJvm() {
        val cbz = tempFolder.newFile("sample.cbz")
        val pngBytes = ByteArrayOutputStream().use { baos ->
            ImageIO.write(BufferedImage(120, 200, BufferedImage.TYPE_INT_RGB), "png", baos)
            baos.toByteArray()
        }
        ZipOutputStream(cbz.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("page_2.png"))
            zos.write(pngBytes)
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("page_10.png"))
            zos.write(pngBytes)
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("page_1.png"))
            zos.write(pngBytes)
            zos.closeEntry()
        }

        val extractor = CbzArchiveExtractor()
        val pages = extractor.listPages(cbz.absolutePath).getOrThrow()
        assertEquals(listOf("page_1.png", "page_2.png", "page_10.png"), pages.map { it.entryName })

        val bounds = extractor.decodePageBounds(cbz.toURI().toString(), "page_1.png").getOrThrow()
        assertEquals(120 to 200, bounds)
    }
}
