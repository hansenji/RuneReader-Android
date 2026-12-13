package dev.vikingsen.runereader.data

import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.LocalComic
import dev.vikingsen.runereader.core.model.OpdsAcquisition
import dev.vikingsen.runereader.core.model.OpdsEntry
import dev.vikingsen.runereader.core.model.OpdsSearchLink
import dev.vikingsen.runereader.core.model.ServerProfile
import dev.vikingsen.runereader.core.network.AuthEventBus
import dev.vikingsen.runereader.core.network.HttpClientFactory
import dev.vikingsen.runereader.core.network.OpdsRemoteDataSource
import dev.vikingsen.runereader.core.network.createKavitaJson
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.core.preferences.SecureTokens
import dev.vikingsen.runereader.core.preferences.TokenStorage
import dev.vikingsen.runereader.data.offline.AppStorageProvider
import dev.vikingsen.runereader.data.repository.OpdsRepositoryImpl
import dev.vikingsen.runereader.domain.repository.LocalComicRepository
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpdsRepositoryImplTest {

    private class InMemoryPrefs : PreferencesManager {
        private val flow = MutableStateFlow(AppPreferences())
        override val preferencesFlow: Flow<AppPreferences> = flow.asStateFlow()
        override suspend fun getPreferences(): AppPreferences = flow.value
        override suspend fun getServerUrl(): String? = flow.value.serverUrl
        override suspend fun getServerUrl(serverId: String): String? = null
        override suspend fun getServerProfile(serverId: String): ServerProfile? = null
        override suspend fun updatePreferences(transform: (AppPreferences) -> AppPreferences) {
            flow.value = transform(flow.value)
        }
        override suspend fun setSessionMetadata(serverUrl: String, username: String, isLocalOnly: Boolean) = Unit
    }

    private class InMemoryTokens : TokenStorage {
        private val tokens = MutableStateFlow<Map<String, SecureTokens>>(emptyMap())
        val opdsPasswords = mutableMapOf<String, String>()
        override val tokensByServerFlow: Flow<Map<String, SecureTokens>> = tokens.asStateFlow()
        override suspend fun getAllTokens(): Map<String, SecureTokens> = tokens.value
        override suspend fun getTokens(serverId: String): SecureTokens = tokens.value[serverId] ?: SecureTokens()
        override suspend fun saveTokens(serverId: String, tokens: SecureTokens) = Unit
        override suspend fun clearAuthTokens(serverId: String) = Unit
        override suspend fun removeServerTokens(serverId: String) = Unit
        override suspend fun clearAll() = Unit
        override suspend fun getOpdsPassword(catalogId: String): String? = opdsPasswords[catalogId]
        override suspend fun saveOpdsPassword(catalogId: String, password: String) {
            opdsPasswords[catalogId] = password
        }
        override suspend fun removeOpdsPassword(catalogId: String) {
            opdsPasswords.remove(catalogId)
        }
    }

    private class FakeStorageProvider(
        override val fileSystem: FileSystem = FakeFileSystem(),
    ) : AppStorageProvider {
        override val filesDir: Path = "/app/files".toPath()
        override val cacheDir: Path = "/app/cache".toPath()
        override fun usableSpaceBytes(path: Path): Long = 1024L * 1024L * 1024L
    }

    private class CapturingLocalComicRepo : LocalComicRepository {
        var lastImportedUri: String? = null
        var lastTitleOverride: String? = null
        override fun observeLocalComics(): Flow<List<LocalComic>> = MutableStateFlow(emptyList())
        override suspend fun importFromUri(
            uri: String,
            isActionView: Boolean,
            titleOverride: String?,
            sourceOpdsCatalogId: String?,
        ): Result<LocalComic> {
            lastImportedUri = uri
            lastTitleOverride = titleOverride
            return Result.success(
                LocalComic(
                    id = 99L,
                    uri = uri,
                    title = titleOverride ?: "Imported",
                    pageCount = 12,
                    coverCachePath = null,
                    lastOpenedAtEpochMs = 100L,
                    createdAtEpochMs = 100L,
                    currentPage = 0,
                ),
            )
        }
        override suspend fun deleteLocalComic(id: Long) = Unit
    }

    @Test
    fun `addOrUpdateCatalog validates feed, stores password, and sets active`() = runTest {
        val prefs = InMemoryPrefs()
        val tokens = InMemoryTokens()
        val engine = MockEngine { request ->
            val auth = request.headers[HttpHeaders.Authorization]
            if (auth == OpdsRemoteDataSource.encodeBasicAuth("alice", "pw123")) {
                respond(
                    content = """<feed xmlns="http://www.w3.org/2005/Atom"><title>Alice's Calibre</title></feed>""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/atom+xml"),
                )
            } else {
                respond("Unauthorized", status = HttpStatusCode.Unauthorized)
            }
        }
        val factory = HttpClientFactory(createKavitaJson(), tokens, prefs, AuthEventBus())
        val repo = OpdsRepositoryImpl(
            remoteDataSource = OpdsRemoteDataSource(factory.createOpdsClient(engine), prefs, tokens),
            preferencesManager = prefs,
            tokenStorage = tokens,
            localComicRepository = CapturingLocalComicRepo(),
            storageProvider = FakeStorageProvider(),
            idGenerator = { "cat-1" },
        )

        val failed = repo.addOrUpdateCatalog(
            name = "",
            catalogUrl = "books.example.com/opds",
            username = "alice",
            password = "wrong",
        )
        assertTrue(failed.isFailure)
        assertTrue(repo.observeCatalogs().first().isEmpty())

        val added = repo.addOrUpdateCatalog(
            name = "",
            catalogUrl = "books.example.com/opds/",
            username = "alice",
            password = "pw123",
        ).getOrThrow()

        assertEquals("cat-1", added.id)
        assertEquals("Alice's Calibre", added.name)
        assertEquals("https://books.example.com/opds", added.catalogUrl)
        assertEquals("pw123", tokens.getOpdsPassword("cat-1"))
        assertEquals("cat-1", repo.observeActiveCatalogId().first())

        repo.removeCatalog("cat-1")
        assertTrue(repo.observeCatalogs().first().isEmpty())
        assertNull(tokens.getOpdsPassword("cat-1"))
        assertNull(repo.observeActiveCatalogId().first())
    }

    @Test
    fun `searchFeed resolves OpenSearch and downloads acquisition into local library`() = runTest {
        val prefs = InMemoryPrefs()
        val tokens = InMemoryTokens()
        val storage = FakeStorageProvider()
        val localRepo = CapturingLocalComicRepo()
        val epubBytes = "fake-epub-content".encodeToByteArray()

        val engine = MockEngine { request ->
            when {
                request.url.encodedPath.endsWith("opensearch.xml") -> respond(
                    content = """
                        <OpenSearchDescription xmlns="http://a9.com/-/spec/opensearch/1.1/">
                            <Url type="application/atom+xml" template="/opds/search?q={searchTerms}"/>
                        </OpenSearchDescription>
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/opensearchdescription+xml"),
                )
                request.url.encodedPath.endsWith("/opds/search") -> respond(
                    content = """
                        <feed xmlns="http://www.w3.org/2005/Atom">
                            <title>Search Results</title>
                            <entry>
                                <id>book-1</id>
                                <title>Foundation</title>
                                <link rel="http://opds-spec.org/acquisition" href="/download/foundation.epub" type="application/epub+zip"/>
                            </entry>
                        </feed>
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/atom+xml"),
                )
                request.url.encodedPath.endsWith("/download/foundation.epub") -> respond(
                    content = epubBytes,
                    status = HttpStatusCode.OK,
                    headers = headersOf(
                        HttpHeaders.ContentType to listOf("application/epub+zip"),
                        HttpHeaders.ContentLength to listOf(epubBytes.size.toString()),
                    ),
                )
                else -> respond("Not found", status = HttpStatusCode.NotFound)
            }
        }
        val factory = HttpClientFactory(createKavitaJson(), tokens, prefs, AuthEventBus())
        val repo = OpdsRepositoryImpl(
            remoteDataSource = OpdsRemoteDataSource(factory.createOpdsClient(engine), prefs, tokens),
            preferencesManager = prefs,
            tokenStorage = tokens,
            localComicRepository = localRepo,
            storageProvider = storage,
        )

        val searchFeed = repo.searchFeed(
            catalogId = "cat-1",
            searchLink = OpdsSearchLink(
                href = "https://books.example.com/opds/opensearch.xml",
                type = "application/opensearchdescription+xml",
            ),
            query = "foundation",
        ).getOrThrow()

        assertEquals(1, searchFeed.entries.size)
        val entry: OpdsEntry = searchFeed.entries[0]
        val acq: OpdsAcquisition = entry.supportedAcquisitions[0]
        assertEquals(ContentFormat.EPUB, acq.format)

        val imported = repo.downloadAndImport(
            catalogId = "cat-1",
            entry = entry,
            acquisition = acq,
        ).getOrThrow()

        assertEquals(99L, imported.id)
        assertEquals("Foundation", imported.title)
        assertEquals("Foundation", localRepo.lastTitleOverride)
        assertTrue(localRepo.lastImportedUri!!.startsWith("file:///app/files/local_comics/opds/cat-1/"))
        assertTrue(localRepo.lastImportedUri!!.endsWith(".epub"))
    }
}
