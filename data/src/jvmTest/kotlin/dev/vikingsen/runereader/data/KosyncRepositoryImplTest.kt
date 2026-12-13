package dev.vikingsen.runereader.data

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import dev.vikingsen.runereader.core.database.RuneReaderDatabase
import dev.vikingsen.runereader.core.database.entity.LocalComicEntity
import dev.vikingsen.runereader.core.database.entity.ReadingProgressEntity
import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.KosyncConfig
import dev.vikingsen.runereader.core.model.KosyncDocumentMatchMode
import dev.vikingsen.runereader.core.model.KosyncServerType
import dev.vikingsen.runereader.core.model.OpdsCatalogProfile
import dev.vikingsen.runereader.core.model.OpdsServerType
import dev.vikingsen.runereader.core.model.ServerProfile
import dev.vikingsen.runereader.core.network.KosyncHasher
import dev.vikingsen.runereader.core.network.KosyncRemoteDataSource
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.core.preferences.SecureTokens
import dev.vikingsen.runereader.core.preferences.TokenStorage
import dev.vikingsen.runereader.data.repository.KosyncRepositoryImpl
import dev.vikingsen.runereader.data.repository.LocalComicUriHandler
import dev.vikingsen.runereader.data.repository.PersistedLocalComicUri
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okio.Path
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class KosyncRepositoryImplTest {

    private lateinit var tempDir: File
    private lateinit var db: RuneReaderDatabase

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("kosync-repo-test").toFile()
        db = Room.databaseBuilder<RuneReaderDatabase>(
            name = File(tempDir, "test.db").absolutePath,
        )
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
    }

    @After
    fun tearDown() {
        db.close()
        tempDir.deleteRecursively()
    }

    @Test
    fun `pushLocalProgress computes and caches partial MD5 lazily and flushes dirty local progress`() = runTest {
        val prefs = InMemoryPreferencesManager()
        val tokens = InMemoryTokenStorage()
        var putCount = 0
        val engine = MockEngine { _ ->
            putCount++
            respond(
                content = """{"document":"hash123","timestamp":1700000000}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }
        val uriHandler = object : LocalComicUriHandler {
            override fun resolveDisplayName(uri: String): String = "book.epub"
            override fun resolvePersistedUri(
                sourceUri: String,
                isActionView: Boolean,
                localComicsDir: Path,
            ): PersistedLocalComicUri = PersistedLocalComicUri(sourceUri, null)
            override fun extractFilePathIfFileUri(uri: String): Path? = null
            override fun computePartialMd5(uri: String): String = "computed-partial-md5"
        }

        val repo = KosyncRepositoryImpl(
            remoteDataSource = KosyncRemoteDataSource(HttpClient(engine)),
            preferencesManager = prefs,
            tokenStorage = tokens,
            localComicDao = db.localComicDao(),
            readingProgressDao = db.readingProgressDao(),
            uriHandler = uriHandler,
        )

        tokens.saveOpdsPassword("cwa-1", "secret")
        prefs.updatePreferences { current ->
            current.copy(
                kosyncConfig = KosyncConfig(
                    deviceName = "Pixel 9",
                    matchMode = KosyncDocumentMatchMode.PARTIAL_MD5,
                ),
                opdsCatalogs = listOf(
                    OpdsCatalogProfile(
                        id = "cwa-1",
                        name = "Calibre-Web",
                        catalogUrl = "https://cwa.example.com/opds",
                        username = "reader",
                        serverType = OpdsServerType.CALIBRE_WEB_AUTOMATED,
                        kosyncEnabled = true,
                    ),
                ),
            )
        }
        assertTrue(repo.isSyncEnabled())

        val localId = db.localComicDao().insert(
            LocalComicEntity(
                uri = "file:///books/book.epub",
                title = "Book",
                pageCount = 10,
                lastOpenedAtEpochMs = 1000L,
                createdAtEpochMs = 1000L,
            ),
        )
        db.readingProgressDao().upsert(
            ReadingProgressEntity(
                id = ReadingProgressEntity.localKey(localId),
                localComicId = localId,
                pageNum = 4,
                totalPages = 10,
                updatedAtEpochMs = 2000L,
                isDirty = true,
            ),
        )

        val flushed = repo.flushDirtyLocalProgress().getOrThrow()
        assertEquals(1, flushed)
        assertEquals(1, putCount)
        assertEquals("computed-partial-md5", db.localComicDao().getById(localId)?.kosyncHash)
        assertFalse(db.readingProgressDao().getByLocalComicId(localId)!!.isDirty)
    }

    @Test
    fun `fetchRemoteProgress uses filename MD5 when FILENAME match mode is selected`() = runTest {
        val prefs = InMemoryPreferencesManager()
        val tokens = InMemoryTokenStorage()
        var requestedPath: String? = null
        val engine = MockEngine { request ->
            requestedPath = request.url.encodedPath
            respond(
                content = """{"document":"doc","progress":"5","percentage":0.4,"device":"KOReader","device_id":"k","timestamp":1700000000}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }
        val uriHandler = object : LocalComicUriHandler {
            override fun resolveDisplayName(uri: String): String = "MyManga.cbz"
            override fun resolvePersistedUri(
                sourceUri: String,
                isActionView: Boolean,
                localComicsDir: Path,
            ): PersistedLocalComicUri = PersistedLocalComicUri(sourceUri, null)
            override fun extractFilePathIfFileUri(uri: String): Path? = null
            override fun computePartialMd5(uri: String): String = "ignored-partial-md5"
        }

        val repo = KosyncRepositoryImpl(
            remoteDataSource = KosyncRemoteDataSource(HttpClient(engine)),
            preferencesManager = prefs,
            tokenStorage = tokens,
            localComicDao = db.localComicDao(),
            readingProgressDao = db.readingProgressDao(),
            uriHandler = uriHandler,
        )
        tokens.saveTokens("kavita-1", SecureTokens(accessToken = "jwt", apiKey = "kavita-api-key"))
        prefs.updatePreferences { current ->
            current.copy(
                kosyncConfig = KosyncConfig(matchMode = KosyncDocumentMatchMode.FILENAME),
                serverProfiles = listOf(
                    ServerProfile(
                        id = "kavita-1",
                        name = "Home Kavita",
                        serverUrl = "https://kavita.example.com",
                        username = "alice",
                        kosyncEnabled = true,
                    ),
                ),
                activeServerId = "kavita-1",
            )
        }
        val localId = db.localComicDao().insert(
            LocalComicEntity(
                uri = "file:///books/MyManga.cbz",
                title = "MyManga",
                pageCount = 20,
                lastOpenedAtEpochMs = 1000L,
                createdAtEpochMs = 1000L,
            ),
        )

        val remote = repo.fetchRemoteProgress(localId).getOrThrow()
        assertEquals("/api/koreader/kavita-api-key/syncs/progress/${KosyncHasher.md5Hex("MyManga.cbz")}", requestedPath)
        assertEquals(0.4, remote!!.percentage, 0.0001)
    }

    @Test
    fun `routes OPDS books strictly to source server and local books to KOSync-enabled Kavita server`() = runTest {
        val prefs = InMemoryPreferencesManager()
        val tokens = InMemoryTokenStorage()
        tokens.saveOpdsPassword("cat-cwa", "cwa-pass")
        tokens.saveTokens("kavita-main", SecureTokens(accessToken = "jwt", apiKey = "kavita-secret"))
        prefs.updatePreferences { current ->
            current.copy(
                serverProfiles = listOf(
                    ServerProfile(
                        id = "kavita-main",
                        name = "Main Kavita",
                        serverUrl = "https://main-kavita.example.com",
                        username = "reader",
                        kosyncEnabled = true,
                    ),
                ),
                activeServerId = "kavita-main",
                opdsCatalogs = listOf(
                    OpdsCatalogProfile(
                        id = "cat-cwa",
                        name = "CWA",
                        catalogUrl = "https://read.example.com/opds",
                        username = "cwa-user",
                        serverType = OpdsServerType.CALIBRE_WEB_AUTOMATED,
                        kosyncEnabled = true,
                    ),
                    OpdsCatalogProfile(
                        id = "cat-kavita",
                        name = "Kavita",
                        catalogUrl = "https://kavita.example.com/api/opds/my-auth-key",
                        serverType = OpdsServerType.KAVITA,
                        kosyncEnabled = true,
                    ),
                    OpdsCatalogProfile(
                        id = "cat-generic",
                        name = "Generic OPDS",
                        catalogUrl = "https://generic.example.com/opds",
                        serverType = OpdsServerType.GENERIC,
                        kosyncEnabled = false,
                    ),
                ),
            )
        }

        val capturedUrls = mutableListOf<String>()
        val capturedAuthHeaders = mutableListOf<String?>()
        val engine = MockEngine { request ->
            capturedUrls.add(request.url.toString())
            capturedAuthHeaders.add(request.headers[HttpHeaders.Authorization])
            respond(
                content = """{"document":"hash","timestamp":1700000000}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }
        val uriHandler = object : LocalComicUriHandler {
            override fun resolveDisplayName(uri: String): String = "book.epub"
            override fun resolvePersistedUri(
                sourceUri: String,
                isActionView: Boolean,
                localComicsDir: Path,
            ): PersistedLocalComicUri = PersistedLocalComicUri(sourceUri, null)
            override fun extractFilePathIfFileUri(uri: String): Path? = null
            override fun computePartialMd5(uri: String): String = "hash"
        }

        val repo = KosyncRepositoryImpl(
            remoteDataSource = KosyncRemoteDataSource(HttpClient(engine)),
            preferencesManager = prefs,
            tokenStorage = tokens,
            localComicDao = db.localComicDao(),
            readingProgressDao = db.readingProgressDao(),
            uriHandler = uriHandler,
        )

        // Book 1: legacy CWA OPDS download (no sourceOpdsCatalogId, inferred from path!)
        val cwaBookId = db.localComicDao().insert(
            LocalComicEntity(
                uri = "file:///data/files/local_comics/opds/cat-cwa/abc.epub",
                title = "CWA Book",
                pageCount = 10,
                lastOpenedAtEpochMs = 1000L,
                createdAtEpochMs = 1000L,
                kosyncHash = "cwa-hash",
            ),
        )
        // Book 2: Kavita OPDS download (explicit sourceOpdsCatalogId)
        val kavitaBookId = db.localComicDao().insert(
            LocalComicEntity(
                uri = "file:///data/files/local_comics/opds/cat-kavita/def.epub",
                title = "Kavita Book",
                pageCount = 10,
                lastOpenedAtEpochMs = 1000L,
                createdAtEpochMs = 1000L,
                kosyncHash = "kavita-hash",
                sourceOpdsCatalogId = "cat-kavita",
            ),
        )
        // Book 3: Generic OPDS download (KOSync disabled -> must NOT fall back to Kavita/CWA)
        val genericBookId = db.localComicDao().insert(
            LocalComicEntity(
                uri = "file:///data/files/local_comics/opds/cat-generic/ghi.epub",
                title = "Generic Book",
                pageCount = 10,
                lastOpenedAtEpochMs = 1000L,
                createdAtEpochMs = 1000L,
                kosyncHash = "generic-hash",
                sourceOpdsCatalogId = "cat-generic",
            ),
        )
        // Book 4: side-loaded local book (routes to active KOSync-enabled Kavita server)
        val localBookId = db.localComicDao().insert(
            LocalComicEntity(
                uri = "file:///data/files/local_comics/standalone.cbz",
                title = "Standalone",
                pageCount = 10,
                lastOpenedAtEpochMs = 1000L,
                createdAtEpochMs = 1000L,
                kosyncHash = "local-hash",
            ),
        )

        assertTrue(repo.isSyncEnabledForBook(cwaBookId))
        assertTrue(repo.isSyncEnabledForBook(kavitaBookId))
        assertFalse(repo.isSyncEnabledForBook(genericBookId))
        assertTrue(repo.isSyncEnabledForBook(localBookId))

        repo.pushLocalProgress(cwaBookId, pageNum = 3, totalPages = 10).getOrThrow()
        repo.pushLocalProgress(kavitaBookId, pageNum = 5, totalPages = 10).getOrThrow()
        repo.pushLocalProgress(localBookId, pageNum = 7, totalPages = 10).getOrThrow()

        assertEquals(
            listOf(
                "https://read.example.com/kosync/syncs/progress",
                "https://kavita.example.com/api/koreader/my-auth-key/syncs/progress",
                "https://main-kavita.example.com/api/koreader/kavita-secret/syncs/progress",
            ),
            capturedUrls,
        )
        assertTrue(capturedAuthHeaders[0]?.startsWith("Basic ") == true)
        assertEquals(null, capturedAuthHeaders[1])
        assertEquals(null, capturedAuthHeaders[2])
    }

    private class InMemoryPreferencesManager : PreferencesManager {
        private val state = MutableStateFlow(AppPreferences())
        override val preferencesFlow: Flow<AppPreferences> = state
        override suspend fun getPreferences(): AppPreferences = state.value
        override suspend fun getServerUrl(): String? = state.value.serverUrl
        override suspend fun getServerUrl(serverId: String): String? = null
        override suspend fun getServerProfile(serverId: String): ServerProfile? = null
        override suspend fun updatePreferences(transform: (AppPreferences) -> AppPreferences) {
            state.value = transform(state.value)
        }
        override suspend fun setSessionMetadata(serverUrl: String, username: String, isLocalOnly: Boolean) = Unit
    }

    private class InMemoryTokenStorage : TokenStorage {
        private var kosyncPassword: String? = null
        private val opdsPasswords = mutableMapOf<String, String>()
        private val serverTokens = MutableStateFlow<Map<String, SecureTokens>>(emptyMap())
        override val tokensByServerFlow: Flow<Map<String, SecureTokens>> = serverTokens
        override suspend fun getAllTokens(): Map<String, SecureTokens> = serverTokens.value
        override suspend fun getTokens(serverId: String): SecureTokens = serverTokens.value[serverId] ?: SecureTokens()
        override suspend fun saveTokens(serverId: String, tokens: SecureTokens) {
            serverTokens.value = serverTokens.value + (serverId to tokens)
        }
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
        override suspend fun getKosyncPassword(): String? = kosyncPassword
        override suspend fun saveKosyncPassword(password: String) {
            kosyncPassword = password
        }
        override suspend fun removeKosyncPassword() {
            kosyncPassword = null
        }
    }
}
