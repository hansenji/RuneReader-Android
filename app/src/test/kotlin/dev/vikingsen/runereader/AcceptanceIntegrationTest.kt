package dev.vikingsen.runereader

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import dev.vikingsen.runereader.core.archive.coreArchiveModule
import dev.vikingsen.runereader.core.database.RuneReaderDatabase
import dev.vikingsen.runereader.core.database.dao.OfflineCacheDao
import dev.vikingsen.runereader.core.database.dao.ReadingProgressDao
import dev.vikingsen.runereader.core.database.di.coreDatabaseModule
import dev.vikingsen.runereader.core.database.entity.ReadingProgressEntity
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.PageSource
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.model.ReaderSpread
import dev.vikingsen.runereader.core.model.ReadingProgress
import dev.vikingsen.runereader.core.network.KavitaRemoteDataSource
import dev.vikingsen.runereader.core.network.di.coreNetworkModule
import dev.vikingsen.runereader.core.network.dto.ChapterInfoDto
import dev.vikingsen.runereader.core.network.dto.FileDimensionDto
import dev.vikingsen.runereader.core.network.dto.ProgressDto
import dev.vikingsen.runereader.core.preferences.di.corePreferencesModule
import dev.vikingsen.runereader.data.di.dataModule
import dev.vikingsen.runereader.domain.di.domainModule
import dev.vikingsen.runereader.domain.network.NetworkMonitor
import dev.vikingsen.runereader.domain.repository.AuthRepository
import dev.vikingsen.runereader.domain.repository.LibraryRepository
import dev.vikingsen.runereader.domain.repository.LocalComicRepository
import dev.vikingsen.runereader.domain.repository.OfflineRepository
import dev.vikingsen.runereader.domain.repository.ReaderRepository
import dev.vikingsen.runereader.domain.usecase.ComputeReaderSpreadsUseCase
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.Koin
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.module.Module
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.Properties
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AcceptanceIntegrationTest {

    private lateinit var context: Context
    private var startedDatabase: RuneReaderDatabase? = null

    @Before
    fun setUp() {
        stopKoin()
        context = ApplicationProvider.getApplicationContext()
        cleanupAppDirs()
    }

    @After
    fun tearDown() {
        startedDatabase?.let { db ->
            runCatching { db.javaClass.getMethod("close").invoke(db) }
        }
        startedDatabase = null
        stopKoin()
        cleanupAppDirs()
    }

    @Test
    fun localCbzPipeline_samplesArchive_endToEnd() = runBlocking {
        val sampleFiles = findSampleCbzFiles()
        assumeTrue("No sample .cbz files found in samples/", sampleFiles.isNotEmpty())

        // Pick the smallest sample archive for fast, deterministic verification; keep strictly read-only.
        val sampleFile = sampleFiles.minByOrNull { it.length() }!!
        val initialLength = sampleFile.length()
        val initialLastModified = sampleFile.lastModified()
        assertTrue("Sample CBZ must be non-empty", initialLength > 0L)

        val koin = startRealKoinGraph()
        val localComicRepository = koin.get<LocalComicRepository>()
        val readerRepository = koin.get<ReaderRepository>()
        val computeSpreads = koin.get<ComputeReaderSpreadsUseCase>()

        // 1. Import from file:// URI
        val importResult = localComicRepository.importFromUri(
            uri = sampleFile.toURI().toString(),
            isActionView = false,
        )
        assertTrue("Import failed: ${importResult.exceptionOrNull()}", importResult.isSuccess)
        val imported = importResult.getOrThrow()
        assertTrue("Expected positive page count", imported.pageCount > 0)
        assertTrue("Expected non-blank title", imported.title.isNotBlank())
        assertNotNull("Expected extracted cover path", imported.coverCachePath)
        assertTrue("Expected extracted cover file to exist", File(imported.coverCachePath!!).exists())

        // Verify source sample file was never modified
        assertEquals(initialLength, sampleFile.length())
        assertEquals(initialLastModified, sampleFile.lastModified())

        // 2. Load via ReaderRepository
        val loadResult = readerRepository.loadLocalComic(imported.id)
        assertTrue("loadLocalComic failed: ${loadResult.exceptionOrNull()}", loadResult.isSuccess)
        val chapterInfo = loadResult.getOrThrow()
        assertTrue(chapterInfo.isLocal)
        assertEquals(imported.id, chapterInfo.localComicId)
        assertEquals(imported.pageCount, chapterInfo.pageCount)
        assertEquals(imported.pageCount, chapterInfo.pageDimensions.size)

        val firstPageSource = readerRepository.resolvePage(chapterInfo, 0)
        assertTrue(firstPageSource is PageSource.LocalCbzArchive)

        // 3. Verify ComputeReaderSpreadsUseCase (portrait & landscape double-page spreads, cover offset, page index preservation)
        val portraitSpreads = computeSpreads(
            pageCount = chapterInfo.pageCount,
            dimensions = chapterInfo.pageDimensions,
            readerMode = ReaderMode.LTR,
            doublePageActive = false,
            coverOffsetEnabled = true,
        )
        assertEquals(chapterInfo.pageCount, portraitSpreads.size)
        assertTrue(portraitSpreads.all { it is ReaderSpread.Single })

        val landscapeSpreadsWithCoverOffset = computeSpreads(
            pageCount = chapterInfo.pageCount,
            dimensions = chapterInfo.pageDimensions,
            readerMode = ReaderMode.LTR,
            doublePageActive = true,
            coverOffsetEnabled = true,
        )
        assertTrue(landscapeSpreadsWithCoverOffset.isNotEmpty())
        assertEquals(ReaderSpread.Single(0), landscapeSpreadsWithCoverOffset.first())

        val flattenedPages = landscapeSpreadsWithCoverOffset.flatMap { spread ->
            when (spread) {
                is ReaderSpread.Single -> listOf(spread.pageIndex)
                is ReaderSpread.Double -> listOf(spread.leadingPageIndex, spread.trailingPageIndex)
            }
        }
        assertEquals((0 until chapterInfo.pageCount).toList(), flattenedPages)

        val widePages = chapterInfo.pageDimensions.filter { it.isWide }.map { it.pageNumber }.toSet()
        for (spread in landscapeSpreadsWithCoverOffset) {
            if (spread is ReaderSpread.Double) {
                assertFalse(
                    "Wide page ${spread.leadingPageIndex} must not be paired in a double spread",
                    spread.leadingPageIndex in widePages,
                )
                assertFalse(
                    "Wide page ${spread.trailingPageIndex} must not be paired in a double spread",
                    spread.trailingPageIndex in widePages,
                )
            }
        }

        if (chapterInfo.pageCount >= 3) {
            val landscapeNoCoverOffset = computeSpreads(
                pageCount = chapterInfo.pageCount,
                dimensions = chapterInfo.pageDimensions,
                readerMode = ReaderMode.LTR,
                doublePageActive = true,
                coverOffsetEnabled = false,
            )
            if (0 !in widePages && 1 !in widePages) {
                assertEquals(ReaderSpread.Double(0, 1), landscapeNoCoverOffset.first())
            }
        }

        val preservedPage = (chapterInfo.pageCount / 2).coerceIn(0, chapterInfo.pageCount - 1)
        val landscapeSpreadIndex = computeSpreads.spreadIndexForPage(landscapeSpreadsWithCoverOffset, preservedPage)
        val matchedSpread = landscapeSpreadsWithCoverOffset[landscapeSpreadIndex]
        val containsPreservedPage = when (matchedSpread) {
            is ReaderSpread.Single -> matchedSpread.pageIndex == preservedPage
            is ReaderSpread.Double ->
                matchedSpread.leadingPageIndex == preservedPage || matchedSpread.trailingPageIndex == preservedPage
        }
        assertTrue("Spread at index $landscapeSpreadIndex must contain page $preservedPage", containsPreservedPage)
        assertEquals(
            preservedPage,
            computeSpreads.spreadIndexForPage(portraitSpreads, preservedPage),
        )

        // 4. Save progress & verify reload persistence
        readerRepository.saveProgress(
            ReadingProgress(
                id = ReadingProgressEntity.localKey(imported.id),
                localComicId = imported.id,
                pageNum = preservedPage,
                totalPages = chapterInfo.pageCount,
                updatedAtEpochMs = System.currentTimeMillis(),
            ),
            immediate = true,
        )

        val observedProgress = readerRepository.observeProgress(localComicId = imported.id).first()
        assertNotNull(observedProgress)
        assertEquals(preservedPage, observedProgress!!.pageNum)

        val listedComics = localComicRepository.observeLocalComics().first()
        val reloadedComic = listedComics.firstOrNull { it.id == imported.id }
        assertNotNull(reloadedComic)
        assertEquals(preservedPage, reloadedComic!!.currentPage)

        val reopenedChapter = readerRepository.loadLocalComic(imported.id).getOrThrow()
        assertEquals(chapterInfo.pageCount, reopenedChapter.pageCount)
        assertEquals(preservedPage, readerRepository.observeProgress(localComicId = imported.id).first()?.pageNum)
    }

    @Test
    fun kavitaOfflinePipeline_prefetchOfflineReadDirtySyncAndFlush_endToEnd() = runBlocking {
        val fakeNetworkMonitor = FakeNetworkMonitor(initialOnline = true, isUnmetered = true)
        val savedRemoteProgress = CopyOnWriteArrayList<ProgressDto>()

        val chapterId = 5001
        val seriesId = 500
        val volumeId = 50
        val libraryId = 5
        val totalPages = 5
        val pageBytesByIndex = (0 until totalPages).associateWith { page ->
            if (page == 2) createPngBytes(1600, 1000) else createPngBytes(800, 1200)
        }

        val fakeRemote = mockk<KavitaRemoteDataSource> {
            coEvery { getChapterInfo("default", chapterId, any()) } coAnswers {
                if (!fakeNetworkMonitor.isOnline.value) throw IOException("Network offline")
                ChapterInfoDto(
                    chapterNumber = "1",
                    volumeNumber = "1",
                    volumeId = volumeId,
                    seriesName = "Acceptance Manga",
                    seriesFormat = ContentFormat.ARCHIVE.kavitaValue,
                    seriesId = seriesId,
                    libraryId = libraryId,
                    chapterTitle = "Chapter 1",
                    pages = totalPages,
                    pageDimensions = (0 until totalPages).map { p ->
                        FileDimensionDto(
                            width = if (p == 2) 1600 else 800,
                            height = if (p == 2) 1000 else 1200,
                            pageNumber = p,
                            isWide = p == 2,
                        )
                    },
                )
            }
            coEvery { getNextChapter("default", any(), any(), any()) } coAnswers {
                if (!fakeNetworkMonitor.isOnline.value) throw IOException("Network offline")
                -1
            }
            coEvery { getPrevChapter("default", any(), any(), any()) } coAnswers {
                if (!fakeNetworkMonitor.isOnline.value) throw IOException("Network offline")
                -1
            }
            coEvery { getReaderImage("default", chapterId, any()) } coAnswers {
                if (!fakeNetworkMonitor.isOnline.value) throw IOException("Network offline")
                val page = arg<Int>(2)
                pageBytesByIndex[page] ?: error("Missing fake page $page")
            }
            coEvery { getProgress("default", chapterId) } coAnswers {
                if (!fakeNetworkMonitor.isOnline.value) throw IOException("Network offline")
                savedRemoteProgress.lastOrNull() ?: ProgressDto(
                    chapterId = chapterId,
                    pageNum = 0,
                    volumeId = volumeId,
                    seriesId = seriesId,
                    libraryId = libraryId,
                )
            }
            coEvery { saveProgress("default", any()) } coAnswers {
                if (!fakeNetworkMonitor.isOnline.value) throw IOException("Network offline")
                savedRemoteProgress.add(arg(1))
            }
        }

        val koin = startRealKoinGraph(
            overrideModule = module {
                single<NetworkMonitor> { fakeNetworkMonitor }
                single<KavitaRemoteDataSource> { fakeRemote }
            },
        )

        val readerRepository = koin.get<ReaderRepository>()
        val offlineRepository = koin.get<OfflineRepository>()
        val offlineCacheDao = koin.get<OfflineCacheDao>()
        val readingProgressDao = koin.get<ReadingProgressDao>()

        // 1. Load chapter while online
        val loadResult = readerRepository.loadKavitaChapter(
            serverId = "default",
            chapterId = chapterId,
            seriesId = seriesId,
            volumeId = volumeId,
            libraryId = libraryId,
        )
        assertTrue("Online load failed: ${loadResult.exceptionOrNull()}", loadResult.isSuccess)
        val onlineInfo = loadResult.getOrThrow()
        assertEquals(totalPages, onlineInfo.pageCount)

        // 2. Start prefetch and wait until all pages are written to disk and Room
        offlineRepository.startPrefetch(onlineInfo, currentPage = 0)
        val deadlineMs = System.currentTimeMillis() + 10_000L
        while (System.currentTimeMillis() < deadlineMs) {
            val cached = offlineCacheDao.getPagesForChapter("default", chapterId)
            if (cached.size == totalPages && cached.all { File(it.filePath).exists() }) {
                break
            }
            delay(50L)
        }
        val prefetchedPages = offlineCacheDao.getPagesForChapter("default", chapterId)
        assertEquals("Expected all $totalPages pages prefetched", totalPages, prefetchedPages.size)
        assertTrue(prefetchedPages.all { File(it.filePath).exists() && !it.isPinned })

        // 3. Switch network offline & reopen chapter
        fakeNetworkMonitor.setOnline(false)

        val offlineReopen = readerRepository.loadKavitaChapter(
            serverId = "default",
            chapterId = chapterId,
            seriesId = seriesId,
            volumeId = volumeId,
            libraryId = libraryId,
        )
        assertTrue("Offline reopen failed: ${offlineReopen.exceptionOrNull()}", offlineReopen.isSuccess)
        val offlineInfo = offlineReopen.getOrThrow()
        assertEquals(totalPages, offlineInfo.pageCount)

        for (page in 0 until totalPages) {
            val resolved = readerRepository.resolvePage(offlineInfo, page)
            assertTrue("Expected PageSource.LocalFile for page $page, got $resolved", resolved is PageSource.LocalFile)
            val localFile = File((resolved as PageSource.LocalFile).filePath)
            assertTrue("Expected cached file on disk for page $page", localFile.exists())
            assertTrue("Expected non-empty cached file for page $page", localFile.length() > 0L)
        }

        // 4. Page turn offline writes isDirty = true in Room
        val targetPage = 3
        readerRepository.saveProgress(
            ReadingProgress(
                id = ReadingProgressEntity.kavitaKey("default", chapterId),
                serverId = "default",
                chapterId = chapterId,
                seriesId = seriesId,
                volumeId = volumeId,
                libraryId = libraryId,
                pageNum = targetPage,
                totalPages = totalPages,
                updatedAtEpochMs = System.currentTimeMillis(),
            ),
            immediate = true,
        )

        val dirtyRow = readingProgressDao.getByChapterId("default", chapterId)
        assertNotNull(dirtyRow)
        assertEquals(targetPage, dirtyRow!!.pageNum)
        assertTrue("Expected isDirty = true while offline", dirtyRow.isDirty)
        assertTrue("Remote server must not have received progress while offline", savedRemoteProgress.isEmpty())

        // 5. Network back online -> flushDirtyProgress() syncs and clears dirty flag
        fakeNetworkMonitor.setOnline(true)
        val flushResult = readerRepository.flushDirtyProgress()
        assertEquals(Result.success(1), flushResult)

        assertEquals(1, savedRemoteProgress.size)
        assertEquals(chapterId, savedRemoteProgress.first().chapterId)
        assertEquals(targetPage, savedRemoteProgress.first().pageNum)

        val syncedRow = readingProgressDao.getByChapterId("default", chapterId)
        assertNotNull(syncedRow)
        assertFalse("Expected isDirty = false after flush", syncedRow!!.isDirty)
        assertEquals(targetPage, syncedRow.pageNum)
    }

    @Test
    fun liveKavitaSmokeTest() = runBlocking {
        assumeTrue(
            "Live Kavita smoke test skipped unless -DrunLiveKavitaSmoke=true",
            System.getProperty("runLiveKavitaSmoke") == "true",
        )

        val props = loadLocalProperties()
        assumeTrue("local.properties not present", props != null)

        val url = props!!.getProperty("kavita.test.url")?.trim().orEmpty()
        val username = props.getProperty("kavita.test.username")?.trim().orEmpty()
        val password = props.getProperty("kavita.test.password")?.trim().orEmpty()
        assumeTrue(
            "Kavita test properties not configured",
            url.isNotBlank() && username.isNotBlank() && password.isNotBlank(),
        )

        val koin = startRealKoinGraph()
        val authRepository = koin.get<AuthRepository>()
        val libraryRepository = koin.get<LibraryRepository>()
        val remoteDataSource = koin.get<KavitaRemoteDataSource>()

        val loginResult = authRepository.login(url, username, password)
        assertTrue("Kavita login failed", loginResult.isSuccess)
        val serverId = (authRepository.authState.value as dev.vikingsen.runereader.core.model.AuthState.Authenticated).activeServerId

        val librariesResult = libraryRepository.refreshLibraries(serverId)
        assertTrue("Libraries fetch failed", librariesResult.isSuccess)
        assertTrue("Expected at least one library", librariesResult.getOrThrow().isNotEmpty())

        val seriesPage = remoteDataSource.getSeriesAllV2(serverId, pageNumber = 1, pageSize = 20)
        val comicSeries = seriesPage.items.firstOrNull {
            ContentFormat.fromKavitaInt(it.format).isComicReadable
        }
        assertNotNull("Expected at least one comic-readable series", comicSeries)

        val detailResult = libraryRepository.getSeriesDetail(serverId, comicSeries!!.id)
        assertTrue("Series detail fetch failed", detailResult.isSuccess)
        val detail = detailResult.getOrThrow()
        val firstChapter = detail.volumes.flatMap { it.chapters }.firstOrNull()
            ?: detail.chapters.firstOrNull()
            ?: detail.specials.firstOrNull()
        assertNotNull("Expected at least one chapter", firstChapter)

        val chapterInfo = remoteDataSource.getChapterInfo(serverId, firstChapter!!.id, includeDimensions = true)
        assertTrue("Expected chapter pages > 0", chapterInfo.pages > 0)

        val pageBytes = remoteDataSource.getReaderImage(serverId, firstChapter.id, 0)
        assertTrue("Expected non-empty page image bytes", pageBytes.isNotEmpty())

        val progress = remoteDataSource.getProgress(serverId, firstChapter.id)
        assertTrue("Expected non-negative progress pageNum", progress.pageNum >= 0)
    }

    private fun startRealKoinGraph(overrideModule: Module? = null): Koin {
        val moduleList = buildList {
            add(corePreferencesModule)
            add(coreNetworkModule)
            add(coreDatabaseModule)
            add(coreArchiveModule)
            add(domainModule)
            add(dataModule)
            if (overrideModule != null) {
                add(overrideModule)
            }
        }
        val koin = startKoin {
            androidContext(context)
            modules(moduleList)
        }.koin
        startedDatabase = koin.get<RuneReaderDatabase>()
        return koin
    }

    private fun cleanupAppDirs() {
        runCatching { context.deleteDatabase(RuneReaderDatabase.DATABASE_NAME) }
        File(context.filesDir, "local_comics").deleteRecursively()
        File(context.filesDir, "local_covers").deleteRecursively()
        File(context.filesDir, "offline_pages").deleteRecursively()
        File(context.filesDir, "secure_tokens.pb").delete()
        File(context.filesDir, "app_preferences.json").delete()
        File(context.cacheDir, "cbz_cache").deleteRecursively()
    }

    private fun findSampleCbzFiles(): List<File> {
        val candidates = listOf(File("samples"), File("../samples"), File("../../samples"))
        val samplesDir = candidates.firstOrNull { it.isDirectory } ?: return emptyList()
        return samplesDir.listFiles()
            ?.filter { it.isFile && it.extension.equals("cbz", ignoreCase = true) }
            ?.sortedBy { it.name }
            .orEmpty()
    }

    private fun loadLocalProperties(): Properties? {
        val candidates = listOf(File("local.properties"), File("../local.properties"), File("../../local.properties"))
        val file = candidates.firstOrNull { it.isFile } ?: return null
        return Properties().apply {
            file.inputStream().use { load(it) }
        }
    }

    private fun createPngBytes(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }

    private class FakeNetworkMonitor(
        initialOnline: Boolean,
        override val isUnmetered: Boolean = true,
    ) : NetworkMonitor {
        private val _isOnline = MutableStateFlow(initialOnline)
        override val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

        fun setOnline(online: Boolean) {
            _isOnline.value = online
        }
    }
}
