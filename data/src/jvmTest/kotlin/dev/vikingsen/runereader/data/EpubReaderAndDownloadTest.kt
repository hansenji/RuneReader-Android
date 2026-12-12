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
import dev.vikingsen.runereader.core.database.entity.ReadingProgressEntity
import dev.vikingsen.runereader.core.epub.EpubBook
import dev.vikingsen.runereader.core.epub.EpubChapterContent
import dev.vikingsen.runereader.core.epub.EpubDocumentParser
import dev.vikingsen.runereader.core.epub.EpubMetadata
import dev.vikingsen.runereader.core.epub.EpubSpineItem
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.model.ReadingProgress
import dev.vikingsen.runereader.core.network.AuthEventBus
import dev.vikingsen.runereader.core.network.HttpClientFactory
import dev.vikingsen.runereader.core.network.KavitaRemoteDataSource
import dev.vikingsen.runereader.core.network.createKavitaJson
import dev.vikingsen.runereader.core.network.di.coreNetworkModule
import dev.vikingsen.runereader.core.network.dto.ProgressDto
import dev.vikingsen.runereader.core.preferences.DataStorePreferencesManager
import dev.vikingsen.runereader.core.preferences.JvmTinkTokenStorage
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.core.preferences.SecureTokens
import dev.vikingsen.runereader.core.preferences.TokenStorage
import dev.vikingsen.runereader.core.preferences.di.corePreferencesModule
import dev.vikingsen.runereader.data.di.dataModule
import dev.vikingsen.runereader.data.offline.AppStorageProvider
import dev.vikingsen.runereader.data.offline.ChapterArchiveDownloader
import dev.vikingsen.runereader.data.offline.EpubDownloadForbiddenException
import dev.vikingsen.runereader.data.offline.JvmAppStorageProvider
import dev.vikingsen.runereader.data.offline.OfflineStorageHelper
import dev.vikingsen.runereader.data.offline.PinnedDownloadManager
import dev.vikingsen.runereader.data.sync.ProgressSyncEngine
import dev.vikingsen.runereader.domain.di.domainModule
import dev.vikingsen.runereader.domain.repository.LocalComicRepository
import dev.vikingsen.runereader.domain.repository.ReaderRepository
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import okio.BufferedSource
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import okio.Path.Companion.toPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

class EpubReaderAndDownloadTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var koin: Koin
    private lateinit var db: RuneReaderDatabase
    private lateinit var prefs: PreferencesManager
    private lateinit var tokenStorage: TokenStorage

    private val json = createKavitaJson()
    private val fakeEpubZipBytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x00, 0x00)
    private val fakeCoverJpgBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3)

    private var downloadStatusCode: HttpStatusCode = HttpStatusCode.OK
    private var downloadResponseBytes: ByteArray = fakeEpubZipBytes
    private var readerImageCalls = 0
    private val capturedProgressDtos = mutableListOf<ProgressDto>()

    private val fakeEpubParser = object : EpubDocumentParser {
        private fun toFile(uri: String): File = if (uri.startsWith("file:", ignoreCase = true)) {
            File(URI(uri))
        } else {
            File(uri)
        }

        override suspend fun parseBook(uri: String): Result<EpubBook> {
            val file = toFile(uri)
            if (!file.exists()) return Result.failure(IllegalArgumentException("Missing EPUB: $uri"))
            val bytes = file.readBytes()
            if (bytes.size < 2 || bytes[0] != 0x50.toByte() || bytes[1] != 0x4B.toByte()) {
                return Result.failure(IllegalArgumentException("Not a ZIP/EPUB"))
            }
            return Result.success(
                EpubBook(
                    uri = uri,
                    metadata = EpubMetadata(
                        title = "Dune",
                        authors = listOf("Frank Herbert"),
                        coverHref = "OEBPS/images/cover.jpg",
                    ),
                    spine = listOf(
                        EpubSpineItem(index = 0, id = "c1", href = "ch1.xhtml", title = "Chapter 1"),
                        EpubSpineItem(index = 1, id = "c2", href = "ch2.xhtml", title = "Chapter 2"),
                        EpubSpineItem(index = 2, id = "c3", href = "ch3.xhtml", title = "Chapter 3"),
                        EpubSpineItem(index = 3, id = "c4", href = "ch4.xhtml", title = "Chapter 4"),
                    ),
                    toc = emptyList(),
                    rootDirectory = "OEBPS",
                ),
            )
        }

        override suspend fun loadChapter(book: EpubBook, spineIndex: Int): Result<EpubChapterContent> =
            Result.success(EpubChapterContent(spineIndex = spineIndex, href = "ch$spineIndex.xhtml", title = null, blocks = emptyList()))

        override suspend fun extractCoverImage(uri: String): Result<ByteArray?> =
            Result.success(fakeCoverJpgBytes)

        override suspend fun readResource(uri: String, resourcePath: String): Result<ByteArray> =
            Result.success(fakeCoverJpgBytes)
    }

    private val failingArchiveExtractor = object : ArchivePageExtractor {
        override fun listPages(uriOrPath: String): Result<List<ArchivePageEntry>> =
            Result.failure(UnsupportedOperationException("CBZ extractor should not be called for EPUBs"))

        override fun openPageSource(uriOrPath: String, entryName: String): Result<BufferedSource> =
            Result.failure(UnsupportedOperationException("CBZ extractor should not be called for EPUBs"))

        override fun decodePageBounds(uriOrPath: String, entryName: String): Result<Pair<Int, Int>> =
            Result.failure(UnsupportedOperationException("CBZ extractor should not be called for EPUBs"))
    }

    private val nonPdfRenderer = object : PdfPageRenderer {
        override fun isPdf(uriOrPath: String): Boolean = false
        override fun getPageCount(uriOrPath: String): Result<Int> = Result.failure(IllegalArgumentException("Not PDF"))
        override fun getPageDimensions(uriOrPath: String): Result<List<PdfPageSize>> = Result.failure(IllegalArgumentException("Not PDF"))
        override fun renderPageToPng(uriOrPath: String, pageIndex: Int, maxDimensionPx: Int): Result<ByteArray> =
            Result.failure(IllegalArgumentException("Not PDF"))
    }

    private fun buildMockRemoteDataSource(): KavitaRemoteDataSource {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            when {
                path.endsWith("/api/Reader/chapter-info") -> {
                    respond(
                        content = """
                            {
                              "chapterNumber": "1",
                              "volumeNumber": "1",
                              "volumeId": 34,
                              "seriesName": "Dune",
                              "seriesFormat": 3,
                              "seriesId": 12,
                              "libraryId": 1,
                              "libraryType": 2,
                              "chapterTitle": "Dune",
                              "pages": 1,
                              "fileName": "dune.epub"
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                path.endsWith("/api/Reader/get-progress") -> {
                    respond(
                        content = """{"chapterId":501,"pageNum":0,"volumeId":34,"seriesId":12,"libraryId":1}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                path.endsWith("/api/Reader/progress") -> {
                    val bodyText = (request.body as? TextContent)?.text.orEmpty()
                    if (bodyText.isNotBlank()) {
                        capturedProgressDtos += json.decodeFromString<ProgressDto>(bodyText)
                    }
                    respond(
                        content = "true",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                path.endsWith("/api/Reader/next-chapter") || path.endsWith("/api/Reader/prev-chapter") -> {
                    respond(
                        content = "-1",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                path.endsWith("/api/ReadingProfile/get-profile") -> {
                    respond(
                        content = "",
                        status = HttpStatusCode.NotFound,
                    )
                }
                path.endsWith("/api/Download/chapter") -> {
                    if (downloadStatusCode == HttpStatusCode.OK) {
                        respond(
                            content = downloadResponseBytes,
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/epub+zip"),
                        )
                    } else {
                        respond(
                            content = "Forbidden",
                            status = downloadStatusCode,
                        )
                    }
                }
                path.endsWith("/api/Reader/image") -> {
                    readerImageCalls++
                    respond(content = byteArrayOf(1, 2, 3), status = HttpStatusCode.OK)
                }
                else -> {
                    respond(content = "Not found: $path", status = HttpStatusCode.NotFound)
                }
            }
        }
        val httpClient = HttpClientFactory(
            json = json,
            tokenStorage = tokenStorage,
            preferencesManager = prefs,
            authEventBus = AuthEventBus(),
            nowEpochSeconds = { 1_500L },
        ).create(engine = engine)
        return KavitaRemoteDataSource(
            httpClient = httpClient,
            json = json,
            preferencesManager = prefs,
            tokenStorage = tokenStorage,
        )
    }

    private fun fakeJwtToken(): String {
        val header = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"alg":"HS256","typ":"JWT"}""".encodeToByteArray())
        val payload = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"iat":1000,"exp":10000}""".encodeToByteArray())
        return "$header.$payload.sig"
    }

    @Before
    fun setUp() = runTest {
        downloadStatusCode = HttpStatusCode.OK
        downloadResponseBytes = fakeEpubZipBytes
        readerImageCalls = 0
        capturedProgressDtos.clear()

        val tempRoot = tempFolder.newFolder("epub-test")
        db = Room.inMemoryDatabaseBuilder<RuneReaderDatabase>()
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
        prefs = DataStorePreferencesManager(
            producePath = {
                tempRoot.resolve("prefs").toOkioPath() / DataStorePreferencesManager.PREFS_FILE_NAME
            },
        )
        prefs.updatePreferences {
            it.copy(
                serverProfiles = listOf(
                    dev.vikingsen.runereader.core.model.ServerProfile(
                        id = "default",
                        name = "Test Kavita",
                        serverUrl = "https://kavita.example.com",
                        username = "reader",
                    ),
                ),
                activeServerId = "default",
                isLocalOnlyMode = false,
            )
        }
        tokenStorage = JvmTinkTokenStorage(configDir = tempRoot.resolve("prefs").toOkioPath())
        tokenStorage.saveTokens(
            serverId = "default",
            tokens = SecureTokens(
                accessToken = fakeJwtToken(),
                refreshToken = "fake-refresh",
                apiKey = "fake-api-key",
            ),
        )

        val remoteDataSource = buildMockRemoteDataSource()

        val testOverrides = module {
            single<AppStorageProvider> {
                JvmAppStorageProvider(
                    dataRoot = tempRoot.resolve("data"),
                    cacheRoot = tempRoot.resolve("cache"),
                )
            }
            single<PreferencesManager> { prefs }
            single<TokenStorage> { tokenStorage }
            single<RuneReaderDatabase> { db }
            single<KavitaRemoteDataSource> { remoteDataSource }
            single<ArchivePageExtractor> { failingArchiveExtractor }
            single<PdfPageRenderer> { nonPdfRenderer }
            single<EpubDocumentParser> { fakeEpubParser }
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
    fun `Kavita EPUB chapter downloads caches locally and returns spine count and localUri`() = runTest {
        val readerRepo: ReaderRepository = koin.get()

        val chapterInfo = readerRepo.loadKavitaChapter(
            serverId = "default",
            chapterId = 501,
            seriesId = 12,
            volumeId = 34,
            libraryId = 1,
        ).getOrThrow()

        assertEquals(ContentFormat.EPUB, chapterInfo.format)
        assertEquals(4, chapterInfo.pageCount)
        assertNotNull(chapterInfo.localUri)
        assertTrue(chapterInfo.localUri!!.endsWith(".epub"))
        assertTrue(FileSystem.SYSTEM.exists(chapterInfo.localUri!!.toPath()))

        val cachedArchive = db.offlineCacheDao().getChapterArchive("default", 501)
        assertNotNull(cachedArchive)
        assertEquals(4, cachedArchive!!.pageCount)
        assertEquals(chapterInfo.localUri, cachedArchive.filePath)
    }

    @Test
    fun `Kavita EPUB HTTP 403 surfaces EpubDownloadForbiddenException with actionable message`() = runTest {
        downloadStatusCode = HttpStatusCode.Forbidden
        val readerRepo: ReaderRepository = koin.get()

        val result = readerRepo.loadKavitaChapter(
            serverId = "default",
            chapterId = 502,
            seriesId = 12,
            volumeId = 34,
            libraryId = 1,
        )

        assertTrue(result.isFailure)
        val error = result.exceptionOrNull()
        assertTrue("Expected EpubDownloadForbiddenException, got $error", error is EpubDownloadForbiddenException)
        assertEquals(
            "Download permission is required on your Kavita server to read EPUB books.",
            error?.message,
        )
    }

    @Test
    fun `PinnedDownloadManager pins EPUB chapter without falling back to reader image API`() = runTest {
        val storageProvider: AppStorageProvider = koin.get()
        val remoteDataSource: KavitaRemoteDataSource = koin.get()
        val storageHelper = OfflineStorageHelper(
            storageProvider = storageProvider,
            offlineCacheDao = db.offlineCacheDao(),
            preferencesManager = prefs,
        )
        val downloader = ChapterArchiveDownloader(
            offlineCacheDao = db.offlineCacheDao(),
            remoteDataSource = remoteDataSource,
            archiveExtractor = failingArchiveExtractor,
            storageHelper = storageHelper,
            pdfPageRenderer = nonPdfRenderer,
            epubParser = fakeEpubParser,
        )
        val pinnedManager = PinnedDownloadManager(
            offlineCacheDao = db.offlineCacheDao(),
            chapterDao = db.chapterDao(),
            seriesDao = db.seriesDao(),
            remoteDataSource = remoteDataSource,
            storageHelper = storageHelper,
            archiveDownloader = downloader,
            preferencesManager = prefs,
        )

        val pinResult = pinnedManager.pinChapter(serverId = "default", chapterId = 503, seriesId = 12, volumeId = 34)
        assertTrue(pinResult.isSuccess)
        assertEquals(0, readerImageCalls)

        val downloadEntity = db.offlineCacheDao().getChapterDownload("default", 503)
        assertNotNull(downloadEntity)
        assertEquals(DownloadStatus.DOWNLOADED.name, downloadEntity!!.statusValue)
        assertEquals(4, downloadEntity.totalPages)
        assertEquals(4, downloadEntity.downloadedPages)

        val archiveEntity = db.offlineCacheDao().getChapterArchive("default", 503)
        assertNotNull(archiveEntity)
        assertTrue(archiveEntity!!.isPinned)
        assertTrue(archiveEntity.filePath.endsWith(".epub"))
        assertTrue(FileSystem.SYSTEM.exists(archiveEntity.filePath.toPath()))
    }

    @Test
    fun `local EPUB import extracts metadata cover and ReaderRepository loads as EPUB`() = runTest {
        val epubFile = tempFolder.newFile("dune-book.epub").apply { writeBytes(fakeEpubZipBytes) }

        val localRepo: LocalComicRepository = koin.get()
        val readerRepo: ReaderRepository = koin.get()

        val imported = localRepo.importFromUri(epubFile.toURI().toString()).getOrThrow()
        assertEquals("Dune", imported.title)
        assertEquals(4, imported.pageCount)
        assertTrue(imported.uri.endsWith(".epub"))
        assertNotNull(imported.coverCachePath)
        assertTrue(imported.coverCachePath!!.endsWith(".jpg"))
        assertTrue(FileSystem.SYSTEM.exists(imported.coverCachePath!!.toPath()))

        val chapterInfo = readerRepo.loadLocalComic(imported.id).getOrThrow()
        assertEquals(ContentFormat.EPUB, chapterInfo.format)
        assertEquals(4, chapterInfo.pageCount)
        assertEquals(imported.uri, chapterInfo.localUri)
        assertEquals(ReaderMode.LTR, chapterInfo.detectedReaderMode)
    }

    @Test
    fun `ProgressSyncEngine sanitizes EPUB locators for Kavita bookScrollId while preserving full locator in Room`() = runTest {
        assertEquals(
            """id("p5")""",
            ProgressSyncEngine.sanitizeBookScrollIdForKavita("""epub:v1:2:5:0|id("p5")"""),
        )
        assertNull(ProgressSyncEngine.sanitizeBookScrollIdForKavita("epub:v1:2:5:0|"))
        assertNull(ProgressSyncEngine.sanitizeBookScrollIdForKavita("epub:v1:2:5:0"))
        assertEquals(
            "//body/p[3]",
            ProgressSyncEngine.sanitizeBookScrollIdForKavita("//body/p[3]"),
        )

        val readerRepo: ReaderRepository = koin.get()

        // 1. Combined locator: Room keeps full string, Kavita receives only suffix after '|'
        readerRepo.saveProgress(
            progress = ReadingProgress(
                id = ReadingProgressEntity.kavitaKey("default", 601),
                serverId = "default",
                chapterId = 601,
                seriesId = 12,
                volumeId = 34,
                libraryId = 1,
                pageNum = 1,
                totalPages = 4,
                locator = """epub:v1:1:4:0|id("para-4")""",
                updatedAtEpochMs = 1_000L,
            ),
            immediate = true,
        )
        val storedCombined = db.readingProgressDao().getById(ReadingProgressEntity.kavitaKey("default", 601))
        assertEquals("""epub:v1:1:4:0|id("para-4")""", storedCombined?.locator)
        assertEquals("""id("para-4")""", capturedProgressDtos.last().bookScrollId)

        // 2. Local-only EPUB locator (no '|'): Room keeps full string, Kavita receives null
        readerRepo.saveProgress(
            progress = ReadingProgress(
                id = ReadingProgressEntity.kavitaKey("default", 602),
                serverId = "default",
                chapterId = 602,
                seriesId = 12,
                volumeId = 34,
                libraryId = 1,
                pageNum = 2,
                totalPages = 4,
                locator = "epub:v1:2:7:12",
                updatedAtEpochMs = 2_000L,
            ),
            immediate = true,
        )
        val storedLocalOnly = db.readingProgressDao().getById(ReadingProgressEntity.kavitaKey("default", 602))
        assertEquals("epub:v1:2:7:12", storedLocalOnly?.locator)
        assertNull(capturedProgressDtos.last().bookScrollId)
    }
}
