package dev.vikingsen.runereader.core.archive

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import dev.vikingsen.runereader.core.model.PageSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.koinApplication
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CbzArchiveExtractorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var extractor: CbzArchiveExtractor

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        extractor = CbzArchiveExtractor(context)
    }

    @Test
    fun `listPages filters metadata and non-images and sorts naturally`() {
        val cbz = tempFolder.newFile("comic.cbz")
        val dummyBytes = byteArrayOf(1, 2, 3, 4)
        createZip(
            cbz,
            listOf(
                "__MACOSX/" to null,
                "__MACOSX/._page1.jpg" to dummyBytes,
                "__MACOSX/page1.jpg" to dummyBytes,
                "nested/__MACOSX/page99.png" to dummyBytes,
                "._hidden.jpg" to dummyBytes,
                "ch1/._001.png" to dummyBytes,
                "ch1/" to null,
                "ComicInfo.xml" to "<ComicInfo/>".toByteArray(),
                "notes.txt" to "readme".toByteArray(),
                "ch2/001.webp" to dummyBytes,
                "ch1/010.JPG" to dummyBytes,
                "ch1/002.png" to dummyBytes,
                "ch1/001.avif" to dummyBytes,
                "000_cover.gif" to dummyBytes,
                "001_intro.jpeg" to dummyBytes,
            ),
        )

        val pages = extractor.listPages(cbz.absolutePath).getOrThrow()
        assertEquals(
            listOf(
                "000_cover.gif",
                "001_intro.jpeg",
                "ch1/001.avif",
                "ch1/002.png",
                "ch1/010.JPG",
                "ch2/001.webp",
            ),
            pages.map { it.entryName },
        )
        assertEquals(listOf(0, 1, 2, 3, 4, 5), pages.map { it.index })
    }

    @Test
    fun `decodePageBounds returns real dimensions for PNG and JPEG`() {
        val pngBytes = createImageBytes(width = 120, height = 80, format = "png")
        val jpgBytes = createImageBytes(width = 240, height = 360, format = "jpg")

        val cbz = tempFolder.newFile("bounds.cbz")
        createZip(
            cbz,
            listOf(
                "01.png" to pngBytes,
                "02.jpg" to jpgBytes,
            ),
        )

        val pngBounds = extractor.decodePageBounds(cbz.toURI().toString(), "01.png").getOrThrow()
        assertEquals(120 to 80, pngBounds)

        val jpgBounds = extractor.decodePageBounds(cbz.toURI().toString(), "02.jpg").getOrThrow()
        assertEquals(240 to 360, jpgBounds)
    }

    @Test
    fun `corrupt and empty archives return Result failure`() {
        val emptyFile = tempFolder.newFile("empty.cbz")
        assertTrue(extractor.listPages(emptyFile.absolutePath).isFailure)

        val corruptFile = tempFolder.newFile("corrupt.cbz")
        corruptFile.writeBytes("not a zip archive at all".toByteArray())
        assertTrue(extractor.listPages(corruptFile.absolutePath).isFailure)

        val noImagesZip = tempFolder.newFile("no_images.cbz")
        createZip(
            noImagesZip,
            listOf(
                "ComicInfo.xml" to "<ComicInfo/>".toByteArray(),
                "__MACOSX/001.jpg" to byteArrayOf(1, 2, 3),
                "._001.jpg" to byteArrayOf(1, 2, 3),
            ),
        )
        assertTrue(extractor.listPages(noImagesZip.absolutePath).isFailure)
        assertTrue(extractor.listPages(File(tempFolder.root, "missing.cbz").absolutePath).isFailure)
    }

    @Test
    fun `concurrent multi-page stream reads return intact bytes`() = runTest {
        val cbz = tempFolder.newFile("concurrent.cbz")
        val entries = (1..20).map { idx ->
            val payload = ByteArray(4096) { b -> ((idx * 31 + b) and 0xFF).toByte() }
            "page_${idx.toString().padStart(2, '0')}.png" to payload
        }
        createZip(cbz, entries)

        val pages = extractor.listPages(cbz.absolutePath).getOrThrow()
        assertEquals(20, pages.size)

        val results = (0 until 40).map { iter ->
            async(Dispatchers.IO) {
                val entryIdx = iter % entries.size
                val (name, expectedBytes) = entries[entryIdx]
                val actualBytes = extractor.openPageSource(cbz.absolutePath, name).getOrThrow().use {
                    it.readByteArray()
                }
                name to actualBytes
            }
        }.awaitAll()

        results.forEachIndexed { iter, (name, actualBytes) ->
            val expectedBytes = entries[iter % entries.size].second
            assertArrayEquals("Mismatch for $name", expectedBytes, actualBytes)
        }
    }

    @Test
    fun `content URI copies once into cbz_cache under concurrent access`() = runTest {
        val cbz = tempFolder.newFile("shared_content.cbz")
        val pngBytes = createImageBytes(width = 64, height = 96, format = "png")
        val expectedPayloads = (1..6).associate { i ->
            "page$i.png" to pngBytes
        }
        createZip(cbz, expectedPayloads.entries.map { it.key to it.value })

        val openCount = AtomicInteger(0)
        TestCbzContentProvider.register(cbz, openCount)
        val contentUri = "content://${TestCbzContentProvider.AUTHORITY}/shared.cbz"

        val reads = (1..12).map { i ->
            async(Dispatchers.IO) {
                val pages = extractor.listPages(contentUri).getOrThrow()
                assertEquals(6, pages.size)
                val targetEntry = "page${((i - 1) % 6) + 1}.png"
                val bytes = extractor.openPageSource(contentUri, targetEntry).getOrThrow().use {
                    it.readByteArray()
                }
                assertArrayEquals(expectedPayloads.getValue(targetEntry), bytes)
                val bounds = extractor.decodePageBounds(contentUri, targetEntry).getOrThrow()
                assertEquals(64 to 96, bounds)
            }
        }
        reads.awaitAll()

        assertEquals(1, openCount.get())
        val cacheDir = File(context.cacheDir, "cbz_cache")
        assertTrue(cacheDir.exists())
        val cachedFiles = cacheDir.listFiles()?.filter { it.name.endsWith(".cbz") }.orEmpty()
        assertEquals(1, cachedFiles.size)
    }

    @Test
    fun `LocalCbzPageFetcher returns SourceFetchResult and closes InputStream`() = runTest {
        val expectedBytes = createImageBytes(width = 100, height = 150, format = "png")
        val streamClosed = AtomicBoolean(false)

        val trackingExtractor = object : ArchivePageExtractor {
            override fun listPages(uriOrPath: String): Result<List<ArchivePageEntry>> =
                Result.success(listOf(ArchivePageEntry(0, "001.png", expectedBytes.size.toLong())))

            override fun openPageSource(uriOrPath: String, entryName: String): Result<BufferedSource> {
                val delegate = Buffer().write(expectedBytes)
                val tracked = object : ForwardingSource(delegate) {
                    override fun close() {
                        streamClosed.set(true)
                        super.close()
                    }
                }
                return Result.success(tracked.buffer())
            }

            override fun decodePageBounds(uriOrPath: String, entryName: String): Result<Pair<Int, Int>> =
                Result.success(100 to 150)
        }

        val factory = LocalCbzPageFetcherFactory(trackingExtractor)
        val source = PageSource.LocalCbzArchive(
            pageNumber = 0,
            localComicId = 42L,
            uri = "/tmp/fake.cbz",
            entryName = "001.png",
        )
        val fetcher = factory.create(
            data = source,
            options = Options(context),
            imageLoader = ImageLoader(context),
        )

        val fetchResult = fetcher.fetch() as SourceFetchResult
        assertTrue(streamClosed.get())
        assertEquals(DataSource.DISK, fetchResult.dataSource)
        assertEquals("image/png", fetchResult.mimeType)
        val fetchedBytes = fetchResult.source.source().use { it.readByteArray() }
        assertArrayEquals(expectedBytes, fetchedBytes)
    }

    @Test
    fun `coreArchiveModule resolves dependencies with Koin`() {
        val koinApp = koinApplication {
            androidContext(context)
            modules(coreArchiveModule)
        }
        try {
            val resolvedExtractor = koinApp.koin.get<ArchivePageExtractor>()
            val resolvedFactory = koinApp.koin.get<LocalCbzPageFetcherFactory>()
            assertTrue(resolvedExtractor is CbzArchiveExtractor)
            assertNotNull(resolvedFactory)
        } finally {
            koinApp.close()
        }
    }

    @Test
    fun `reads real sample CBZ archives if present`() {
        val samplesDir = locateSamplesDir()
        val sampleFiles = samplesDir?.listFiles { file ->
            file.isFile && file.extension.equals("cbz", ignoreCase = true)
        }?.sortedBy { it.name }.orEmpty()

        Assume.assumeTrue("samples/*.cbz not present", sampleFiles.isNotEmpty())

        for (sample in sampleFiles) {
            val pages = extractor.listPages(sample.absolutePath).getOrThrow()
            assertTrue("Expected non-empty pages in ${sample.name}", pages.isNotEmpty())
            assertTrue(pages.none { it.entryName.equals("ComicInfo.xml", ignoreCase = true) })
            assertTrue(pages.none { it.entryName.contains("__MACOSX", ignoreCase = true) })

            val sortedNames = pages.map { it.entryName }.sortedWith(NaturalOrderComparator)
            assertEquals(sortedNames, pages.map { it.entryName })

            val firstBounds = extractor.decodePageBounds(sample.absolutePath, pages.first().entryName).getOrThrow()
            assertTrue("Expected positive width for ${sample.name}", firstBounds.first > 0)
            assertTrue("Expected positive height for ${sample.name}", firstBounds.second > 0)
        }
    }

    @Test
    fun `readComicInfo extracts ComicInfo xml ignoring macOS metadata and preferring root`() {
        val cbz = tempFolder.newFile("manga_with_info.cbz")
        val dummyBytes = byteArrayOf(1, 2, 3, 4)
        createZip(
            cbz,
            listOf(
                "__MACOSX/ComicInfo.xml" to "<ComicInfo><Manga>No</Manga></ComicInfo>".toByteArray(),
                "nested/comicinfo.xml" to "<ComicInfo><Manga>No</Manga></ComicInfo>".toByteArray(),
                "ComicInfo.xml" to "<ComicInfo><Manga>Yes</Manga><Format>Manga</Format></ComicInfo>".toByteArray(),
                "001.jpg" to dummyBytes,
            ),
        )

        val info = extractor.readComicInfo(cbz.absolutePath).getOrThrow()
        assertEquals(ComicInfoMetadata(manga = "Yes", format = "Manga"), info)
    }

    @Test
    fun `readComicInfo returns null when archive has no ComicInfo xml`() {
        val cbz = tempFolder.newFile("no_info.cbz")
        createZip(
            cbz,
            listOf("001.jpg" to byteArrayOf(1, 2, 3, 4)),
        )

        val info = extractor.readComicInfo(cbz.absolutePath).getOrThrow()
        assertEquals(null, info)
    }

    private fun locateSamplesDir(): File? {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        repeat(4) {
            val current = dir ?: return null
            val candidate = File(current, "samples")
            if (candidate.isDirectory) return candidate
            dir = current.parentFile
        }
        return null
    }

    private fun createZip(target: File, entries: List<Pair<String, ByteArray?>>) {
        ZipOutputStream(target.outputStream()).use { zos ->
            for ((name, bytes) in entries) {
                val entry = ZipEntry(name)
                zos.putNextEntry(entry)
                if (bytes != null && !name.endsWith("/")) {
                    zos.write(bytes)
                }
                zos.closeEntry()
            }
        }
    }

    private fun createImageBytes(width: Int, height: Int, format: String): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val out = ByteArrayOutputStream()
        ImageIO.write(image, format, out)
        return out.toByteArray()
    }

    class TestCbzContentProvider : ContentProvider() {
        override fun onCreate(): Boolean = true

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
            openCounter?.incrementAndGet()
            val file = backingFile ?: return null
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor? = null

        override fun getType(uri: Uri): String = "application/vnd.comicbook+zip"

        override fun insert(uri: Uri, values: ContentValues?): Uri? = null

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?,
        ): Int = 0

        companion object {
            const val AUTHORITY = "dev.vikingsen.runereader.core.archive.test.provider"
            private var backingFile: File? = null
            private var openCounter: AtomicInteger? = null

            fun register(file: File, counter: AtomicInteger) {
                backingFile = file
                openCounter = counter
                Robolectric.setupContentProvider(TestCbzContentProvider::class.java, AUTHORITY)
            }
        }
    }
}
