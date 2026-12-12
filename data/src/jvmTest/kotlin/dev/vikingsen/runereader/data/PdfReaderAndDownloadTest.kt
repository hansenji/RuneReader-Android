package dev.vikingsen.runereader.data

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import dev.vikingsen.runereader.core.archive.ArchivePageEntry
import dev.vikingsen.runereader.core.archive.ArchivePageExtractor
import dev.vikingsen.runereader.core.archive.PdfPageRenderer
import dev.vikingsen.runereader.core.archive.PdfPageSize
import dev.vikingsen.runereader.core.archive.coreArchiveModule
import dev.vikingsen.runereader.core.database.RuneReaderDatabase
import dev.vikingsen.runereader.core.database.di.coreDatabaseModule
import dev.vikingsen.runereader.core.database.entity.OfflineChapterArchiveEntity
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.PageSource
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.network.di.coreNetworkModule
import dev.vikingsen.runereader.core.preferences.DataStorePreferencesManager
import dev.vikingsen.runereader.core.preferences.JvmTinkTokenStorage
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.core.preferences.TokenStorage
import dev.vikingsen.runereader.core.preferences.di.corePreferencesModule
import dev.vikingsen.runereader.data.di.dataModule
import dev.vikingsen.runereader.data.offline.AppStorageProvider
import dev.vikingsen.runereader.data.offline.JvmAppStorageProvider
import dev.vikingsen.runereader.domain.di.domainModule
import dev.vikingsen.runereader.domain.repository.LocalComicRepository
import dev.vikingsen.runereader.domain.repository.ReaderRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import okio.BufferedSource
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import okio.Path.Companion.toPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.koin.core.Koin
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import java.io.File
import java.net.URI

class PdfReaderAndDownloadTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var koin: Koin
    private lateinit var db: RuneReaderDatabase

    private val fakePdfBytes = "%PDF-1.7\n%fake\n".encodeToByteArray()
    private val fakePngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3)

    private val fakePdfRenderer = object : PdfPageRenderer {
        private fun toFile(uriOrPath: String): File = if (uriOrPath.startsWith("file:", ignoreCase = true)) {
            File(URI(uriOrPath))
        } else {
            File(uriOrPath)
        }

        override fun isPdf(uriOrPath: String): Boolean {
            val file = toFile(uriOrPath)
            if (!file.exists()) return false
            return PdfPageRenderer.isPdfHeader(file.readBytes())
        }

        override fun getPageCount(uriOrPath: String): Result<Int> =
            if (isPdf(uriOrPath)) Result.success(3) else Result.failure(IllegalArgumentException("Not a PDF"))

        override fun getPageDimensions(uriOrPath: String): Result<List<PdfPageSize>> =
            if (isPdf(uriOrPath)) {
                Result.success(
                    listOf(
                        PdfPageSize(0, 600, 900),
                        PdfPageSize(1, 1200, 900), // wide spread
                        PdfPageSize(2, 600, 900),
                    ),
                )
            } else {
                Result.failure(IllegalArgumentException("Not a PDF"))
            }

        override fun renderPageToPng(
            uriOrPath: String,
            pageIndex: Int,
            maxDimensionPx: Int,
        ): Result<ByteArray> =
            if (isPdf(uriOrPath) && pageIndex in 0..2) {
                Result.success(fakePngBytes)
            } else {
                Result.failure(IndexOutOfBoundsException("Bad page $pageIndex"))
            }
    }

    private val failingArchiveExtractor = object : ArchivePageExtractor {
        override fun listPages(uriOrPath: String): Result<List<ArchivePageEntry>> =
            Result.failure(UnsupportedOperationException("CBZ extractor should not be called for PDFs"))

        override fun openPageSource(uriOrPath: String, entryName: String): Result<BufferedSource> =
            Result.failure(UnsupportedOperationException("CBZ extractor should not be called for PDFs"))

        override fun decodePageBounds(uriOrPath: String, entryName: String): Result<Pair<Int, Int>> =
            Result.failure(UnsupportedOperationException("CBZ extractor should not be called for PDFs"))
    }

    @Before
    fun setUp() {
        val tempRoot = tempFolder.newFolder("pdf-test")
        db = Room.inMemoryDatabaseBuilder<RuneReaderDatabase>()
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
        val testOverrides = module {
            single<AppStorageProvider> {
                JvmAppStorageProvider(
                    dataRoot = tempRoot.resolve("data"),
                    cacheRoot = tempRoot.resolve("cache"),
                )
            }
            single<PreferencesManager> {
                DataStorePreferencesManager(
                    producePath = {
                        tempRoot.resolve("prefs").toOkioPath() / DataStorePreferencesManager.PREFS_FILE_NAME
                    },
                )
            }
            single<TokenStorage> {
                JvmTinkTokenStorage(configDir = tempRoot.resolve("prefs").toOkioPath())
            }
            single<RuneReaderDatabase> { db }
            single<ArchivePageExtractor> { failingArchiveExtractor }
            single<PdfPageRenderer> { fakePdfRenderer }
        }
        koin = startKoin {
            allowOverride(true)
            modules(
                corePreferencesModule,
                coreNetworkModule,
                coreDatabaseModule,
                coreArchiveModule,
                domainModule,
                dataModule,
                testOverrides,
            )
        }.koin
    }

    @After
    fun tearDown() {
        stopKoin()
        db.close()
    }

    @Test
    fun `local PDF import generates cover thumbnail and ReaderRepository opens as PdfPage`() = runTest {
        val pdfFile = tempFolder.newFile("Volume 1.pdf").apply { writeBytes(fakePdfBytes) }

        val localRepo: LocalComicRepository = koin.get()
        val readerRepo: ReaderRepository = koin.get()

        val imported = localRepo.importFromUri(pdfFile.toURI().toString()).getOrThrow()
        assertEquals("Volume 1", imported.title)
        assertEquals(3, imported.pageCount)
        assertNotNull(imported.coverCachePath)
        assertTrue(imported.coverCachePath!!.endsWith(".png"))
        assertTrue(FileSystem.SYSTEM.exists(imported.coverCachePath!!.toPath()))

        val chapterInfo = readerRepo.loadLocalComic(imported.id).getOrThrow()
        assertEquals(ContentFormat.PDF, chapterInfo.format)
        assertEquals(3, chapterInfo.pageCount)
        assertEquals(ReaderMode.LTR, chapterInfo.detectedReaderMode)
        assertEquals(3, chapterInfo.pageDimensions.size)
        assertFalse(chapterInfo.pageDimensions[0].isWide)
        assertTrue(chapterInfo.pageDimensions[1].isWide)

        val page1 = readerRepo.resolvePage(chapterInfo, 1) as PageSource.PdfPage
        assertEquals(1, page1.pageNumber)
        assertEquals(imported.id, page1.documentId)
        assertEquals(imported.uri, page1.uri)
    }

    @Test
    fun `offline cached Kavita PDF chapter loads with ContentFormat PDF and resolves PdfPage`() = runTest {
        val cachedPdf = tempFolder.newFile("chapter.pdf").apply { writeBytes(fakePdfBytes) }
        db.offlineCacheDao().upsertChapterArchive(
            OfflineChapterArchiveEntity(
                chapterId = 777,
                seriesId = 12,
                volumeId = 34,
                filePath = cachedPdf.absolutePath,
                sizeBytes = fakePdfBytes.size.toLong(),
                pageCount = 3,
                lastAccessedAtEpochMs = 5_000L,
                isPinned = true,
            ),
        )

        val readerRepo: ReaderRepository = koin.get()
        val chapterInfo = readerRepo.loadKavitaChapter(
            serverId = "default",
            chapterId = 777,
            seriesId = 12,
            volumeId = 34,
            libraryId = 1,
        ).getOrThrow()

        assertEquals(ContentFormat.PDF, chapterInfo.format)
        assertEquals(3, chapterInfo.pageCount)
        assertEquals(3, chapterInfo.pageDimensions.size)
        assertTrue(chapterInfo.pageDimensions[1].isWide)

        val page0 = readerRepo.resolvePage(chapterInfo, 0) as PageSource.PdfPage
        assertEquals(0, page0.pageNumber)
        assertTrue(page0.documentId < 0L)
        assertEquals(cachedPdf.absolutePath, page0.uri)
    }
}
