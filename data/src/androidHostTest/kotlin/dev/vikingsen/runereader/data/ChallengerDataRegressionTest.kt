package dev.vikingsen.runereader.data

import android.content.Context
import android.net.Uri
import androidx.paging.AsyncPagingDataDiffer
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListUpdateCallback
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import dev.vikingsen.runereader.core.archive.CbzArchiveExtractor
import dev.vikingsen.runereader.core.database.RuneReaderDatabase
import dev.vikingsen.runereader.core.database.entity.ChapterDownloadEntity
import dev.vikingsen.runereader.core.database.entity.LibraryEntity
import dev.vikingsen.runereader.core.database.entity.LocalComicEntity
import dev.vikingsen.runereader.core.database.entity.OfflinePageCacheEntity
import dev.vikingsen.runereader.core.database.entity.ReadingProgressEntity
import dev.vikingsen.runereader.core.database.entity.SeriesEntity
import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.ReadStatusFilter
import dev.vikingsen.runereader.core.model.Series
import dev.vikingsen.runereader.core.model.SeriesSortField
import dev.vikingsen.runereader.core.network.AuthEventBus
import dev.vikingsen.runereader.core.network.KavitaRemoteDataSource
import dev.vikingsen.runereader.core.network.createKavitaJson
import dev.vikingsen.runereader.core.network.di.coreNetworkModule
import dev.vikingsen.runereader.core.network.dto.FilterV2Dto
import dev.vikingsen.runereader.core.network.dto.KavitaFilterConstants
import dev.vikingsen.runereader.core.network.dto.UserDto
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.core.preferences.SecureTokens
import dev.vikingsen.runereader.core.preferences.TokenStorage
import dev.vikingsen.runereader.data.offline.OfflineStorageHelper
import dev.vikingsen.runereader.data.repository.AuthRepositoryImpl
import dev.vikingsen.runereader.data.repository.LibraryRepositoryImpl
import dev.vikingsen.runereader.data.repository.LocalComicRepositoryImpl
import dev.vikingsen.runereader.data.sync.ProgressSyncEngine
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.annotation.Config
import okio.FileSystem
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference

@RunWith(OfflineRobolectricRunner::class)
@Config(sdk = [34])
class ChallengerDataRegressionTest {

    @get:Rule
    val testTimeout: Timeout = Timeout.seconds(15)

    private lateinit var context: Context
    private lateinit var db: RuneReaderDatabase
    private lateinit var testScope: CoroutineScope
    private val servers = mutableListOf<HttpServer>()

    @Before
    fun setUp() {
        stopKoin()
        context = ApplicationProvider.getApplicationContext()
        cleanupAppDirs()
        db = Room.inMemoryDatabaseBuilder(context, RuneReaderDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        testScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    @After
    fun tearDown() {
        stopKoin()
        servers.forEach { runCatching { it.stop(0) } }
        servers.clear()
        testScope.cancel()
        db.close()
        cleanupAppDirs()
    }

    // -------------------------------------------------------------------------
    // Live Kavita 0.9.1.4 Compatibility & Redirect Reproducers
    // -------------------------------------------------------------------------

    @Test
    fun `login follows 301 redirect preserving POST method and JSON body`() = runBlocking {
        val targetServer = startServer { exchange ->
            if (exchange.requestURI.path == "/api/Account/login") {
                if (!exchange.requestMethod.equals("POST", ignoreCase = true)) {
                    respond(exchange, 405, """{"title":"Method Not Allowed"}""")
                    return@startServer
                }
                val body = exchange.requestBody.readBytes().decodeToString()
                if (!body.contains("reader_user")) {
                    respond(exchange, 400, """{"title":"Missing login body"}""")
                    return@startServer
                }
                respond(
                    exchange,
                    200,
                    """{"username":"reader_user","email":"u@example.com","token":"jwt.eyJleHAiOjE5MDAwMDAwMDB9.sig","refreshToken":"rt_123","apiKey":"ak_123","kavitaVersion":"0.9.1.4"}""",
                )
            } else {
                respond(exchange, 404, "")
            }
        }
        val targetOrigin = "http://127.0.0.1:${targetServer.address.port}"

        val redirectServer = startServer { exchange ->
            exchange.responseHeaders.add("Location", "$targetOrigin${exchange.requestURI.rawPath}")
            respond(exchange, 301, "")
        }
        val initialOrigin = "http://127.0.0.1:${redirectServer.address.port}"

        val prefs = FakePreferencesManager()
        val tokenStorage = FakeTokenStorage()
        val remote = createRealRemoteDataSource(prefs, tokenStorage)
        val syncEngine = ProgressSyncEngine(db.readingProgressDao(), db.chapterDao(), remote, testScope)
        val authRepo = AuthRepositoryImpl(
            context = context,
            remoteDataSource = remote,
            preferencesManager = prefs,
            tokenStorage = tokenStorage,
            authEventBus = AuthEventBus(),
            database = db,
            progressSyncEngine = syncEngine,
            scope = testScope,
        )

        val loginResult = authRepo.login(initialOrigin, "reader_user", "secret_pw")

        assertTrue(
            "Expected login to survive 301 redirect preserving POST, got: ${loginResult.exceptionOrNull()}",
            loginResult.isSuccess,
        )
    }

    @Test
    fun `getSeriesAllV2 does not send invalid context=0 rejected by Kavita 0_9_1_4`() = runBlocking {
        val capturedQuery = AtomicReference<String?>(null)
        val server = startServer { exchange ->
            val query = exchange.requestURI.rawQuery
            capturedQuery.set(query)
            if (query != null && query.split('&').any { it == "context=0" }) {
                respond(
                    exchange,
                    400,
                    """{"type":"https://tools.ietf.org/html/rfc9110#section-15.5.1","title":"One or more validation errors occurred.","status":400,"errors":{"context":["The value '0' is invalid."]}}""",
                )
                return@startServer
            }
            exchange.responseHeaders.add(
                "Pagination",
                """{"currentPage":1,"itemsPerPage":20,"totalItems":1,"totalPages":1}""",
            )
            respond(
                exchange,
                200,
                """[{"id":16,"name":"Test Series","libraryId":1,"format":1,"pages":100,"pagesRead":0}]""",
            )
        }

        val origin = "http://127.0.0.1:${server.address.port}"
        val prefs = FakePreferencesManager(AppPreferences(serverUrl = origin, username = "u"))
        val tokenStorage = FakeTokenStorage(SecureTokens(accessToken = "header.eyJleHAiOjE5OTk5OTk5OTl9.sig"))
        val remote = createRealRemoteDataSource(prefs, tokenStorage)

        val result = runCatching { remote.getSeriesAllV2("default", pageNumber = 1, pageSize = 20) }

        assertTrue(
            "getSeriesAllV2 failed with query '${capturedQuery.get()}': ${result.exceptionOrNull()}",
            result.isSuccess,
        )
        assertEquals(1, result.getOrThrow().items.size)
    }

    @Test
    fun `LibraryRepositoryImpl search uses Matches(7) and IN_PROGRESS uses LessThan(3) for Kavita 0_9_1_4`() = runBlocking {
        val capturedBodies = CopyOnWriteArrayList<String>()
        val server = startServer { exchange ->
            val body = exchange.requestBody.readBytes().decodeToString()
            capturedBodies.add(body)
            if (body.contains(""""field":1""") && body.contains(""""comparison":5""")) {
                respond(
                    exchange,
                    500,
                    """{"status":500,"message":"Contains is not applicable for Series.Name"}""",
                )
                return@startServer
            }
            exchange.responseHeaders.add(
                "Pagination",
                """{"currentPage":1,"itemsPerPage":20,"totalItems":0,"totalPages":0}""",
            )
            respond(exchange, 200, "[]")
        }

        val origin = "http://127.0.0.1:${server.address.port}"
        val prefs = FakePreferencesManager(AppPreferences(serverUrl = origin, username = "u"))
        val tokenStorage = FakeTokenStorage(SecureTokens(accessToken = "header.eyJleHAiOjE5OTk5OTk5OTl9.sig"))
        val remote = createRealRemoteDataSource(prefs, tokenStorage)
        val json = createKavitaJson()
        val libraryRepo = LibraryRepositoryImpl(
            remoteDataSource = remote,
            libraryDao = db.libraryDao(),
            seriesDao = db.seriesDao(),
            volumeDao = db.volumeDao(),
            chapterDao = db.chapterDao(),
            offlineCacheDao = db.offlineCacheDao(),
            homeShelfDao = db.homeShelfDao(),
            json = json,
        )

        val differ = AsyncPagingDataDiffer(
            diffCallback = object : DiffUtil.ItemCallback<Series>() {
                override fun areItemsTheSame(oldItem: Series, newItem: Series) = oldItem.id == newItem.id
                override fun areContentsTheSame(oldItem: Series, newItem: Series) = oldItem == newItem
            },
            updateCallback = NoopListUpdateCallback,
            mainDispatcher = Dispatchers.IO,
            workerDispatcher = Dispatchers.IO,
        )

        val job = launch(Dispatchers.IO) {
            libraryRepo.observePagedSeries(
                serverId = "default",
                libraryId = 1,
                query = "Labyrinth",
                sortField = SeriesSortField.SORT_NAME,
                ascending = true,
                readFilter = ReadStatusFilter.IN_PROGRESS,
            ).collectLatest { pagingData ->
                differ.submitData(pagingData)
            }
        }

        withTimeout(5_000L) {
            while (capturedBodies.isEmpty()) {
                delay(25L)
            }
        }
        job.cancel()

        val filterDto = json.decodeFromString<FilterV2Dto>(capturedBodies.first())
        val nameStmt = filterDto.statements.firstOrNull { it.field == KavitaFilterConstants.FIELD_SERIES_NAME }
        assertNotNull("Expected SeriesName filter statement", nameStmt)
        assertEquals(
            "Kavita 0.9.1.4 requires Matches(7) instead of Contains(5) for Series.Name search",
            7,
            nameStmt!!.comparison,
        )

        val upperProgressStmt = filterDto.statements.firstOrNull {
            it.field == KavitaFilterConstants.FIELD_READ_PROGRESS && it.value == "100"
        }
        assertNotNull("Expected ReadProgress < 100 statement for IN_PROGRESS", upperProgressStmt)
        assertEquals(
            "Kavita 0.9.1.4 LessThan is 3 (2 is GreaterThanEqual)",
            3,
            upperProgressStmt!!.comparison,
        )
    }

    @Test
    fun `getRecentlyUpdated decodes Kavita RecentlyAddedItemDto payload without crashing`() = runBlocking {
        val server = startServer { exchange ->
            respond(
                exchange,
                200,
                """[{"seriesName":"Sample Manga","localizedSeriesName":"Sample Manga","seriesId":31,"libraryId":1,"libraryType":1,"created":"2026-01-15T12:00:00","chapterId":0,"volumeId":0,"id":0,"format":1,"count":7}]""",
            )
        }

        val origin = "http://127.0.0.1:${server.address.port}"
        val prefs = FakePreferencesManager(AppPreferences(serverUrl = origin, username = "u"))
        val tokenStorage = FakeTokenStorage(SecureTokens(accessToken = "header.eyJleHAiOjE5OTk5OTk5OTl9.sig"))
        val remote = createRealRemoteDataSource(prefs, tokenStorage)
        val libraryRepo = LibraryRepositoryImpl(
            remoteDataSource = remote,
            libraryDao = db.libraryDao(),
            seriesDao = db.seriesDao(),
            volumeDao = db.volumeDao(),
            chapterDao = db.chapterDao(),
            offlineCacheDao = db.offlineCacheDao(),
            homeShelfDao = db.homeShelfDao(),
            json = createKavitaJson(),
        )

        val result = libraryRepo.getRecentlyUpdated("default")

        assertTrue(
            "getRecentlyUpdated failed on Kavita RecentlyAddedItemDto: ${result.exceptionOrNull()}",
            result.isSuccess,
        )
        val series = result.getOrThrow()
        assertEquals(1, series.size)
        assertEquals(31, series.first().id)
        assertEquals("Sample Manga", series.first().name)
    }

    // -------------------------------------------------------------------------
    // CBZ, LocalComic Persistence & Storage Probes
    // -------------------------------------------------------------------------

    @Test
    fun `importFromUri cleans up private copy when CBZ archive is corrupt`() = runBlocking {
        val corruptFile = File(context.cacheDir, "corrupt_import.cbz").apply {
            writeBytes("not a valid zip archive".toByteArray())
        }
        val repo = LocalComicRepositoryImpl(
            context = context,
            localComicDao = db.localComicDao(),
            readingProgressDao = db.readingProgressDao(),
            seriesReaderOverrideDao = db.seriesReaderOverrideDao(),
            archiveExtractor = CbzArchiveExtractor(context),
        )

        val result = repo.importFromUri(Uri.fromFile(corruptFile).toString())
        corruptFile.delete()

        assertTrue("Expected failure on corrupt CBZ", result.isFailure)
        val localComicsDir = File(context.filesDir, "local_comics")
        val orphans = localComicsDir.listFiles()?.toList().orEmpty()
        assertTrue(
            "Expected zero orphaned files in local_comics after failed import, found: $orphans",
            orphans.isEmpty(),
        )
    }

    @Test
    fun `CbzArchiveExtractor handles weird filenames and excludes MACOSX entries`() {
        val cbz = File(context.cacheDir, "weird_names.cbz")
        val png = createPngBytes(32, 48)
        createTestCbz(
            cbz,
            listOf(
                "__MACOSX/._01.jpg" to png,
                "__MACOSX\\._02.jpg" to png,
                "page10.webp" to png,
                "001.jpg" to png,
                "01.jpg" to png,
                "1.jpg" to png,
            ),
        )
        val extractor = CbzArchiveExtractor(context)
        val pages = extractor.listPages(cbz.absolutePath).getOrThrow()
        cbz.delete()

        assertEquals(
            listOf("1.jpg", "01.jpg", "001.jpg", "page10.webp"),
            pages.map { it.entryName },
        )
    }

    @Test
    fun `CbzArchiveExtractor reads both sample CBZ archives read-only`() {
        val samplesDir = listOf(File("samples"), File("../samples"), File("../../samples"))
            .firstOrNull { it.isDirectory }
        val sampleFiles = samplesDir?.listFiles { f ->
            f.isFile && f.extension.equals("cbz", ignoreCase = true)
        }?.sortedBy { it.name }.orEmpty()
        assumeTrue("samples/*.cbz not present", sampleFiles.isNotEmpty())

        val extractor = CbzArchiveExtractor(context)
        for (sample in sampleFiles) {
            val pages = extractor.listPages(sample.absolutePath).getOrThrow()
            assertTrue("Expected pages in ${sample.name}", pages.isNotEmpty())
            val firstBounds = extractor.decodePageBounds(sample.absolutePath, pages.first().entryName).getOrThrow()
            assertTrue(firstBounds.first > 0 && firstBounds.second > 0)
        }
    }

    // -------------------------------------------------------------------------
    // Tight LRU Eviction & User-Switch Wipe Probes
    // -------------------------------------------------------------------------

    @Test
    fun `tight 0MB cache limit evicts all unpinned pages while preserving pinned pages`() = runBlocking {
        val prefs = FakePreferencesManager(AppPreferences(prefetchCacheLimitMb = 0))
        val helper = OfflineStorageHelper(context, db.offlineCacheDao(), prefs, clock = { 1000L })

        val pinned = helper.writePageBytes("default", 10, 0, ByteArray(4096) { 1 })
        db.offlineCacheDao().upsertPage(
            OfflinePageCacheEntity("default", 10, 0, 1, 1, pinned.toString(), FileSystem.SYSTEM.metadata(pinned).size ?: 0L, 1L, isPinned = true),
        )
        val unpinned1 = helper.writePageBytes("default", 11, 0, ByteArray(4096) { 2 })
        db.offlineCacheDao().upsertPage(
            OfflinePageCacheEntity("default", 11, 0, 1, 1, unpinned1.toString(), FileSystem.SYSTEM.metadata(unpinned1).size ?: 0L, 50L, isPinned = false),
        )
        val unpinned2 = helper.writePageBytes("default", 11, 1, ByteArray(4096) { 3 })
        db.offlineCacheDao().upsertPage(
            OfflinePageCacheEntity("default", 11, 1, 1, 1, unpinned2.toString(), FileSystem.SYSTEM.metadata(unpinned2).size ?: 0L, 100L, isPinned = false),
        )

        helper.evictUnpinnedToLimit()

        assertEquals(0L, db.offlineCacheDao().sumUnpinnedCacheBytes())
        assertEquals(4096L, db.offlineCacheDao().sumPinnedBytes())
        assertFalse(FileSystem.SYSTEM.exists(unpinned1))
        assertFalse(FileSystem.SYSTEM.exists(unpinned2))
        assertTrue(FileSystem.SYSTEM.exists(pinned))
    }

    @Test
    fun `same-user login preserves Kavita data while different-user login wipes Kavita data and preserves LocalComicEntity`() = runBlocking {
        val remote = mockk<KavitaRemoteDataSource>(relaxed = true)
        coEvery { remote.login(any(), any(), any()) } answers {
            val user = secondArg<String>()
            UserDto(
                username = user,
                token = "jwt.$user.sig",
                refreshToken = "rt_$user",
                apiKey = "ak_$user",
            )
        }
        val prefs = FakePreferencesManager(AppPreferences(serverUrl = "https://kavita.example.com", username = "alice"))
        val tokenStorage = FakeTokenStorage(SecureTokens("t1", "r1", "k1"))
        val syncEngine = ProgressSyncEngine(db.readingProgressDao(), db.chapterDao(), remote, testScope)
        val authRepo = AuthRepositoryImpl(
            context = context,
            remoteDataSource = remote,
            preferencesManager = prefs,
            tokenStorage = tokenStorage,
            authEventBus = AuthEventBus(),
            database = db,
            progressSyncEngine = syncEngine,
            scope = testScope,
        )

        db.libraryDao().upsert(LibraryEntity("default", 1, "Manga", 0))
        db.seriesDao().upsert(
            SeriesEntity("default", 10, 1, "Manga", "Berserk", null, "berserk", null, 1, 100, 5, 1f, 10f, 0, "[]", "[]", "[]", false, 1000L, 0),
        )
        db.offlineCacheDao().upsertChapterDownload(
            ChapterDownloadEntity("default", 100, 10, 10, "Berserk", "Ch 1", DownloadStatus.DOWNLOADED.name, 10, 10, 1000L),
        )
        val localId = db.localComicDao().upsertPreservingId(
            LocalComicEntity(uri = "file:///local.cbz", title = "Local", pageCount = 12, lastOpenedAtEpochMs = 100L, createdAtEpochMs = 100L),
        )
        db.readingProgressDao().upsert(
            ReadingProgressEntity(ReadingProgressEntity.localKey(localId), localComicId = localId, pageNum = 7, totalPages = 12, updatedAtEpochMs = 200L),
        )

        // Same-user login preserves Kavita data
        assertTrue(authRepo.login("https://kavita.example.com", "alice", "pw").isSuccess)
        assertNotNull(db.seriesDao().getById("default", 10))
        assertNotNull(db.offlineCacheDao().getChapterDownload("default", 100))

        // Different-user login adds a second profile without wiping first profile; removing first profile wipes only its data while preserving LocalComicEntity
        assertTrue(authRepo.login("https://kavita.example.com", "bob", "pw").isSuccess)
        assertNotNull(db.seriesDao().getById("default", 10))
        authRepo.removeServerProfile("default")
        assertTrue(db.libraryDao().getAll("default").isEmpty())
        assertNull(db.seriesDao().getById("default", 10))
        assertNull(db.offlineCacheDao().getChapterDownload("default", 100))
        assertNotNull(db.localComicDao().getById(localId))
        assertEquals(7, db.readingProgressDao().getByLocalComicId(localId)?.pageNum)
    }

    private fun createRealRemoteDataSource(
        prefs: PreferencesManager,
        tokenStorage: TokenStorage,
    ): KavitaRemoteDataSource {
        stopKoin()
        val koin = startKoin {
            modules(
                coreNetworkModule,
                module {
                    single<PreferencesManager> { prefs }
                    single<TokenStorage> { tokenStorage }
                },
            )
        }.koin
        return koin.get()
    }

    private fun startServer(handler: (HttpExchange) -> Unit): HttpServer {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            try {
                handler(exchange)
            } finally {
                exchange.close()
            }
        }
        server.start()
        servers.add(server)
        return server
    }

    private fun respond(exchange: HttpExchange, status: Int, body: String) {
        val bytes = body.toByteArray()
        exchange.responseHeaders.add("Content-Type", "application/json")
        exchange.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
        if (bytes.isNotEmpty()) {
            exchange.responseBody.use { it.write(bytes) }
        }
    }

    private fun cleanupAppDirs() {
        File(context.filesDir, "local_comics").deleteRecursively()
        File(context.filesDir, "local_covers").deleteRecursively()
        File(context.filesDir, "offline_pages").deleteRecursively()
        File(context.cacheDir, "cbz_cache").deleteRecursively()
    }

    private object NoopListUpdateCallback : ListUpdateCallback {
        override fun onInserted(position: Int, count: Int) = Unit
        override fun onRemoved(position: Int, count: Int) = Unit
        override fun onMoved(fromPosition: Int, toPosition: Int) = Unit
        override fun onChanged(position: Int, count: Int, payload: Any?) = Unit
    }
}
