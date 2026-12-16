package dev.vikingsen.runereader.baselineprofile

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Serves lightweight synthetic CBZ and EPUB fixtures over `content://` URIs so
 * [BaselineProfileGenerator] can exercise local import, Home/Library scrolling,
 * and both the Comic and EPUB readers without external network dependencies.
 */
class BaselineProfileSampleProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? {
        val file = resolveOrCreateSampleFile(uri) ?: return null
        val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val cursor = MatrixCursor(columns, 1)
        val row = Array<Any?>(columns.size) { index ->
            when (columns[index]) {
                OpenableColumns.DISPLAY_NAME -> file.name
                OpenableColumns.SIZE -> file.length()
                else -> null
            }
        }
        cursor.addRow(row)
        return cursor
    }

    override fun getType(uri: Uri): String? {
        val name = uri.lastPathSegment ?: return null
        return when {
            name.endsWith(".cbz", ignoreCase = true) -> MIME_CBZ
            name.endsWith(".epub", ignoreCase = true) -> MIME_EPUB
            else -> null
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val file = resolveOrCreateSampleFile(uri) ?: return null
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    private fun resolveOrCreateSampleFile(uri: Uri): File? {
        val name = uri.lastPathSegment?.takeIf { it.isNotBlank() && !it.contains("..") } ?: return null
        val cacheDir = context?.cacheDir ?: return null
        val dir = File(cacheDir, "baseline_profile_samples").apply { mkdirs() }
        val file = File(dir, name)
        if (!file.exists() || file.length() == 0L) {
            when {
                name.endsWith(".cbz", ignoreCase = true) -> writeSampleCbz(file, title = name.removeSuffix(".cbz"))
                name.endsWith(".epub", ignoreCase = true) -> writeSampleEpub(file, title = name.removeSuffix(".epub"))
                else -> return null
            }
        }
        return file
    }

    private fun writeSampleCbz(target: File, title: String) {
        val colors = intArrayOf(
            Color.rgb(30, 41, 59),
            Color.rgb(51, 65, 85),
            Color.rgb(30, 58, 138),
            Color.rgb(67, 56, 202),
            Color.rgb(15, 118, 110),
            Color.rgb(88, 28, 135),
        )
        ZipOutputStream(FileOutputStream(target)).use { zos ->
            colors.forEachIndexed { idx, bgColor ->
                val pngBytes = renderSamplePagePng(
                    title = title,
                    pageNumber = idx + 1,
                    bgColor = bgColor,
                )
                val entry = ZipEntry("page_${(idx + 1).toString().padStart(2, '0')}.png")
                zos.putNextEntry(entry)
                zos.write(pngBytes)
                zos.closeEntry()
            }
        }
    }

    private fun renderSamplePagePng(title: String, pageNumber: Int, bgColor: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(bgColor)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 36f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(title, 200f, 260f, paint)
        canvas.drawText("Page $pageNumber", 200f, 320f, paint)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 85, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    private fun writeSampleEpub(target: File, title: String) {
        val paragraph =
            "Rune Reader renders EPUB chapters with native Jetpack Compose pagination, " +
                "customizable typography, themes, and smooth page navigation across devices. "
        val chapterBody = buildString {
            repeat(18) { index ->
                append("<p>Paragraph ${index + 1}. $paragraph$paragraph</p>\n")
            }
        }

        ZipOutputStream(FileOutputStream(target)).use { zos ->
            // mimetype must be first and stored uncompressed per EPUB spec
            val mimetypeBytes = "application/epub+zip".toByteArray(Charsets.UTF_8)
            val mimetypeEntry = ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mimetypeBytes.size.toLong()
                compressedSize = mimetypeBytes.size.toLong()
                crc = CRC32().apply { update(mimetypeBytes) }.value
            }
            zos.putNextEntry(mimetypeEntry)
            zos.write(mimetypeBytes)
            zos.closeEntry()

            zos.writeTextEntry(
                "META-INF/container.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                  <rootfiles>
                    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                  </rootfiles>
                </container>
                """.trimIndent(),
            )

            zos.writeTextEntry(
                "OEBPS/content.opf",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="bookid">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:identifier id="bookid">urn:uuid:baseline-profile-$title</dc:identifier>
                    <dc:title>$title</dc:title>
                    <dc:language>en</dc:language>
                    <dc:creator>Rune Reader</dc:creator>
                  </metadata>
                  <manifest>
                    <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
                    <item id="ch2" href="ch2.xhtml" media-type="application/xhtml+xml"/>
                    <item id="ch3" href="ch3.xhtml" media-type="application/xhtml+xml"/>
                  </manifest>
                  <spine>
                    <itemref idref="ch1"/>
                    <itemref idref="ch2"/>
                    <itemref idref="ch3"/>
                  </spine>
                </package>
                """.trimIndent(),
            )

            for (ch in 1..3) {
                zos.writeTextEntry(
                    "OEBPS/ch$ch.xhtml",
                    """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <html xmlns="http://www.w3.org/1999/xhtml">
                      <head><title>Chapter $ch</title></head>
                      <body>
                        <h1>Chapter $ch: $title</h1>
                        $chapterBody
                      </body>
                    </html>
                    """.trimIndent(),
                )
            }
        }
    }

    private fun ZipOutputStream.writeTextEntry(path: String, content: String) {
        putNextEntry(ZipEntry(path))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    companion object {
        const val AUTHORITY = "dev.vikingsen.runereader.baselineprofile.samples"
        const val MIME_CBZ = "application/vnd.comicbook+zip"
        const val MIME_EPUB = "application/epub+zip"

        fun sampleUri(fileName: String): Uri =
            Uri.parse("content://$AUTHORITY/$fileName")
    }
}
