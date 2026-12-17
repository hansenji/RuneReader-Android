package dev.vikingsen.runereader.feature.library.impl

import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.ContentSource
import dev.vikingsen.runereader.core.model.ContentSourceIds
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.LocalComic
import dev.vikingsen.runereader.core.model.OpdsAcquisition
import dev.vikingsen.runereader.core.model.OpdsCatalogProfile
import dev.vikingsen.runereader.core.model.OpdsEntry
import dev.vikingsen.runereader.core.model.OpdsFeed
import dev.vikingsen.runereader.core.model.OpdsFeedVersion
import dev.vikingsen.runereader.core.model.OpdsSearchLink
import dev.vikingsen.runereader.core.model.OpdsServerType
import dev.vikingsen.runereader.core.model.SourceDownloadItem
import dev.vikingsen.runereader.core.model.SourceDownloadKind
import dev.vikingsen.runereader.domain.repository.OpdsRepository
import dev.vikingsen.runereader.domain.repository.SourceRepository
import dev.vikingsen.runereader.feature.library.impl.ui.OpdsCatalogEvent
import dev.vikingsen.runereader.feature.library.impl.ui.OpdsCatalogViewModel
import dev.vikingsen.runereader.feature.library.impl.ui.OpdsDownloadError
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OpdsCatalogViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeOpdsRepository : OpdsRepository {
        val catalogs = MutableStateFlow(
            listOf(
                OpdsCatalogProfile(
                    id = "cat-1",
                    name = "Standard Ebooks",
                    catalogUrl = "https://standardebooks.org/feeds/opds",
                ),
            ),
        )
        val activeId = MutableStateFlow<String?>("cat-1")
        val feedsByUrl = mutableMapOf<String, OpdsFeed>()
        var searchResult: OpdsFeed? = null

        override fun observeCatalogs(): Flow<List<OpdsCatalogProfile>> = catalogs
        override fun observeActiveCatalogId(): Flow<String?> = activeId
        override suspend fun setActiveCatalog(catalogId: String) {
            activeId.value = catalogId
        }
        override suspend fun addOrUpdateCatalog(
            name: String,
            catalogUrl: String,
            username: String?,
            password: String?,
            editingCatalogId: String?,
            serverType: OpdsServerType,
            kosyncEnabled: Boolean,
            kosyncUrlOverride: String?,
        ): Result<OpdsCatalogProfile> {
            val profile = OpdsCatalogProfile(
                id = editingCatalogId ?: "cat-new",
                name = name.ifBlank { "New Catalog" },
                catalogUrl = catalogUrl,
                username = username,
                serverType = serverType,
                kosyncEnabled = kosyncEnabled,
                kosyncUrlOverride = kosyncUrlOverride,
            )
            catalogs.value = catalogs.value + profile
            activeId.value = profile.id
            return Result.success(profile)
        }
        override suspend fun removeCatalog(catalogId: String) {
            catalogs.value = catalogs.value.filterNot { it.id == catalogId }
        }
        override suspend fun fetchFeed(catalogId: String, url: String): Result<OpdsFeed> =
            feedsByUrl[url]?.let { Result.success(it) }
                ?: Result.failure(IllegalArgumentException("No feed for $url"))

        override suspend fun searchFeed(
            catalogId: String,
            searchLink: OpdsSearchLink,
            query: String,
        ): Result<OpdsFeed> =
            searchResult?.let { Result.success(it) }
                ?: Result.failure(IllegalStateException("No search result"))

        override suspend fun downloadAndImport(
            catalogId: String,
            entry: OpdsEntry,
            acquisition: OpdsAcquisition,
            onProgress: (Float?) -> Unit,
        ): Result<LocalComic> {
            onProgress(0.5f)
            onProgress(1.0f)
            return Result.success(
                LocalComic(
                    id = 42L,
                    uri = "file:///local_comics/opds/cat-1/book.epub",
                    title = entry.title,
                    pageCount = 10,
                    coverCachePath = null,
                    lastOpenedAtEpochMs = 1L,
                    createdAtEpochMs = 1L,
                    currentPage = 0,
                ),
            )
        }
    }

    @Test
    fun `browse navigation, paginate, search, and download acquisition`() = runTest(testDispatcher) {
        val repo = FakeOpdsRepository()
        val navEntry = OpdsEntry(
            id = "nav-1",
            title = "All Books",
            navigationHref = "https://standardebooks.org/feeds/opds/all",
        )
        val book1 = OpdsEntry(
            id = "book-1",
            title = "Frankenstein",
            acquisitions = listOf(
                OpdsAcquisition(
                    href = "https://standardebooks.org/books/frankenstein.epub",
                    mimeType = "application/epub+zip",
                    format = ContentFormat.EPUB,
                    formatLabel = "EPUB",
                ),
            ),
        )
        val book2 = OpdsEntry(
            id = "book-2",
            title = "Dracula",
            acquisitions = listOf(
                OpdsAcquisition(
                    href = "https://standardebooks.org/books/dracula.epub",
                    mimeType = "application/epub+zip",
                    format = ContentFormat.EPUB,
                    formatLabel = "EPUB",
                ),
            ),
        )

        repo.feedsByUrl["https://standardebooks.org/feeds/opds"] = OpdsFeed(
            version = OpdsFeedVersion.OPDS_1,
            url = "https://standardebooks.org/feeds/opds",
            title = "Standard Ebooks",
            searchLink = OpdsSearchLink(href = "https://standardebooks.org/feeds/opds/search?q={searchTerms}"),
            entries = listOf(navEntry),
        )
        repo.feedsByUrl["https://standardebooks.org/feeds/opds/all"] = OpdsFeed(
            version = OpdsFeedVersion.OPDS_1,
            url = "https://standardebooks.org/feeds/opds/all",
            title = "All Books",
            nextPageUrl = "https://standardebooks.org/feeds/opds/all?page=2",
            entries = listOf(book1),
        )
        repo.feedsByUrl["https://standardebooks.org/feeds/opds/all?page=2"] = OpdsFeed(
            version = OpdsFeedVersion.OPDS_1,
            url = "https://standardebooks.org/feeds/opds/all?page=2",
            title = "All Books",
            nextPageUrl = null,
            entries = listOf(book2),
        )
        repo.searchResult = OpdsFeed(
            version = OpdsFeedVersion.OPDS_1,
            url = "https://standardebooks.org/feeds/opds/search?q=dracula",
            title = "Search",
            entries = listOf(book2),
        )

        val vm = OpdsCatalogViewModel(repo)
        advanceUntilIdle()

        assertEquals("Standard Ebooks", vm.uiState.value.currentFeed?.title)
        assertFalse(vm.uiState.value.canNavigateBack)

        vm.openNavigationEntry(navEntry)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.canNavigateBack)
        assertEquals(1, vm.uiState.value.currentFeed?.entries?.size)

        vm.loadNextPage()
        advanceUntilIdle()
        assertEquals(2, vm.uiState.value.currentFeed?.entries?.size)
        assertFalse(vm.uiState.value.currentFeed!!.hasMorePages)

        vm.updateSearchQuery("dracula")
        vm.submitSearch()
        advanceUntilIdle()
        assertEquals(3, vm.uiState.value.feedStack.size)
        assertEquals("Dracula", vm.uiState.value.currentFeed?.entries?.single()?.title)

        val receivedEvents = mutableListOf<OpdsCatalogEvent>()
        val eventJob = launch {
            receivedEvents.add(vm.events.first())
        }
        vm.downloadAndOpen(book2, book2.acquisitions.first())
        advanceUntilIdle()
        eventJob.join()

        assertEquals(listOf(OpdsCatalogEvent.OpenDownloadedBook(42L, "Dracula")), receivedEvents)

        vm.navigateBack()
        assertEquals(2, vm.uiState.value.feedStack.size)
        vm.navigateToRoot()
        assertEquals(1, vm.uiState.value.feedStack.size)
    }

    @Test
    fun `downloadAndOpen routes through SourceRepository background download pipeline`() = runTest(testDispatcher) {
        val repo = FakeOpdsRepository()
        val book = OpdsEntry(
            id = "book-1",
            title = "Dune",
            acquisitions = listOf(
                OpdsAcquisition(
                    href = "https://standardebooks.org/ebooks/dune.epub",
                    mimeType = "application/epub+zip",
                    format = ContentFormat.EPUB,
                ),
            ),
        )
        repo.feedsByUrl["https://standardebooks.org/feeds/opds"] = OpdsFeed(
            version = OpdsFeedVersion.OPDS_1,
            url = "https://standardebooks.org/feeds/opds",
            title = "Standard Ebooks",
            entries = listOf(book),
        )

        val downloadsFlow = MutableStateFlow<List<SourceDownloadItem>>(emptyList())
        val fakeSourceRepo = object : SourceRepository {
            override fun observeSources(): Flow<List<ContentSource>> = MutableStateFlow(emptyList())
            override fun observeSource(sourceId: String): Flow<ContentSource?> = MutableStateFlow(null)
            override fun observeDownloads(): Flow<List<SourceDownloadItem>> = downloadsFlow
            override suspend fun enqueueOpdsDownload(
                catalogId: String,
                entry: OpdsEntry,
                acquisition: OpdsAcquisition,
            ): Result<String> {
                val id = "opds:$catalogId:task1"
                downloadsFlow.value = listOf(
                    SourceDownloadItem(
                        id = id,
                        kind = SourceDownloadKind.OPDS_ACQUISITION,
                        sourceId = ContentSourceIds.opds(catalogId),
                        sourceName = "Standard Ebooks",
                        title = entry.title,
                        subtitle = "EPUB",
                        format = ContentFormat.EPUB,
                        status = DownloadStatus.DOWNLOADING,
                        progressFraction = 0.5f,
                        acquisitionHref = acquisition.href,
                    ),
                )
                return Result.success(id)
            }
            override suspend fun cancelOpdsDownload(taskId: String) = Unit
            override suspend fun dismissOpdsDownload(taskId: String) = Unit
        }

        val vm = OpdsCatalogViewModel(repo, fakeSourceRepo)
        advanceUntilIdle()

        val receivedEvents = mutableListOf<OpdsCatalogEvent>()
        val eventJob = launch { receivedEvents.add(vm.events.first()) }

        vm.downloadAndOpen(book, book.acquisitions.first())
        advanceUntilIdle()

        assertEquals("https://standardebooks.org/ebooks/dune.epub", vm.uiState.value.downloadingAcquisitionHref)
        assertEquals(0.5f, vm.uiState.value.downloadProgress)

        downloadsFlow.value = listOf(
            downloadsFlow.value.first().copy(
                status = DownloadStatus.DOWNLOADED,
                progressFraction = 1f,
                localComicId = 88L,
            ),
        )
        advanceUntilIdle()
        eventJob.join()

        assertEquals(listOf(OpdsCatalogEvent.OpenDownloadedBook(88L, "Dune")), receivedEvents)
        assertEquals(null, vm.uiState.value.downloadingAcquisitionHref)
    }

    @Test
    fun `failed download shows its error in the open entry sheet, or as a message once the sheet is closed`() = runTest(testDispatcher) {
        val acquisition = OpdsAcquisition(
            href = "https://standardebooks.org/ebooks/dune.epub",
            mimeType = "application/epub+zip",
            format = ContentFormat.EPUB,
        )
        val book = OpdsEntry(id = "book-1", title = "Dune", acquisitions = listOf(acquisition))
        val downloadsFlow = MutableStateFlow<List<SourceDownloadItem>>(emptyList())
        val sourceRepo = mockk<SourceRepository> {
            every { observeDownloads() } returns downloadsFlow
            coEvery { enqueueOpdsDownload(any(), any(), any()) } coAnswers {
                downloadsFlow.value = listOf(
                    SourceDownloadItem(
                        id = "task1",
                        kind = SourceDownloadKind.OPDS_ACQUISITION,
                        sourceId = ContentSourceIds.opds("cat-1"),
                        sourceName = "Standard Ebooks",
                        title = "Dune",
                        status = DownloadStatus.DOWNLOADING,
                        acquisitionHref = acquisition.href,
                    ),
                )
                Result.success("task1")
            }
        }
        fun failDownload() {
            downloadsFlow.value = downloadsFlow.value.map { it.copy(status = DownloadStatus.FAILED, errorMessage = "No connection") }
        }
        val vm = OpdsCatalogViewModel(FakeOpdsRepository(), sourceRepo)
        val receivedEvents = mutableListOf<OpdsCatalogEvent>()
        backgroundScope.launch { vm.events.collect { receivedEvents.add(it) } }
        advanceUntilIdle()

        vm.selectEntry(book)
        vm.downloadAndOpen(book, acquisition)
        advanceUntilIdle()
        failDownload()
        advanceUntilIdle()
        runCurrent() // advanceUntilIdle() does not wait for the background event collector
        assertEquals(OpdsDownloadError(acquisition.href, "No connection"), vm.uiState.value.downloadError)
        assertEquals(emptyList<OpdsCatalogEvent>(), receivedEvents)

        vm.downloadAndOpen(book, acquisition)
        advanceUntilIdle()
        assertEquals("A retry clears the error", null, vm.uiState.value.downloadError)

        vm.selectEntry(null)
        failDownload()
        advanceUntilIdle()
        runCurrent() // advanceUntilIdle() does not wait for the background event collector
        assertEquals(null, vm.uiState.value.downloadError)
        assertEquals(listOf(OpdsCatalogEvent.ShowMessage("No connection")), receivedEvents)
    }
}
