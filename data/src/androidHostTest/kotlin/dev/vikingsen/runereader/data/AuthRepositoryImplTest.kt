package dev.vikingsen.runereader.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.vikingsen.runereader.core.database.RuneReaderDatabase
import dev.vikingsen.runereader.core.database.entity.LibraryEntity
import dev.vikingsen.runereader.core.database.entity.LocalComicEntity
import dev.vikingsen.runereader.core.database.entity.OfflinePageCacheEntity
import dev.vikingsen.runereader.core.database.entity.ReadingProgressEntity
import dev.vikingsen.runereader.core.database.entity.SeriesEntity
import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID
import dev.vikingsen.runereader.core.model.ServerProfile
import dev.vikingsen.runereader.core.network.AuthEvent
import dev.vikingsen.runereader.core.network.AuthEventBus
import dev.vikingsen.runereader.core.network.KavitaRemoteDataSource
import dev.vikingsen.runereader.core.network.dto.UserDto
import dev.vikingsen.runereader.core.preferences.SecureTokens
import dev.vikingsen.runereader.data.repository.AuthRepositoryImpl
import dev.vikingsen.runereader.data.sync.ProgressSyncEngine
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

@RunWith(OfflineRobolectricRunner::class)
@Config(sdk = [34])
class AuthRepositoryImplTest {

    private lateinit var context: Context
    private lateinit var db: RuneReaderDatabase
    private lateinit var remoteDataSource: KavitaRemoteDataSource
    private lateinit var authEventBus: AuthEventBus
    private lateinit var testScope: CoroutineScope

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        File(context.filesDir, "offline_pages").deleteRecursively()
        db = Room.inMemoryDatabaseBuilder(context, RuneReaderDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        remoteDataSource = mockk(relaxed = true)
        authEventBus = AuthEventBus()
        testScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        testScope.cancel()
        db.close()
        File(context.filesDir, "offline_pages").deleteRecursively()
    }

    private fun createRepo(
        prefs: FakePreferencesManager,
        tokens: FakeTokenStorage,
    ): AuthRepositoryImpl {
        val syncEngine = ProgressSyncEngine(
            readingProgressDao = db.readingProgressDao(),
            chapterDao = db.chapterDao(),
            remoteDataSource = remoteDataSource,
            scope = testScope,
            localDebounceMs = 0L,
            remoteDebounceMs = 0L,
        )
        return AuthRepositoryImpl(
            context = context,
            remoteDataSource = remoteDataSource,
            preferencesManager = prefs,
            tokenStorage = tokens,
            authEventBus = authEventBus,
            database = db,
            progressSyncEngine = syncEngine,
            scope = testScope,
        )
    }

    @Test
    fun `legacy single-server migrates on startup and same-user re-login preserves caches and flushes dirty progress`() = runTest {
        val prefs = FakePreferencesManager(
            AppPreferences(
                serverUrl = "https://kavita.example.com",
                username = "alice",
                isLocalOnlyMode = false,
            ),
        )
        val tokens = FakeTokenStorage(
            SecureTokens(accessToken = null, refreshToken = null, apiKey = "old-api-key"),
        )
        seedKavitaAndLocalData(serverId = DEFAULT_LEGACY_SERVER_ID)

        // Legacy layout: offline_pages/1000/0 should migrate to offline_pages/default/1000/0
        val legacyOfflinePageFile = File(context.filesDir, "offline_pages/1000/0").apply {
            parentFile?.mkdirs()
            writeText("page-bytes")
        }

        val repo = createRepo(prefs, tokens)
        repo.refreshAuthState()
        val initialAuth = repo.authState.value as AuthState.Authenticated
        assertEquals(1, initialAuth.profiles.size)
        assertEquals(DEFAULT_LEGACY_SERVER_ID, initialAuth.activeServerId)
        assertEquals("https://kavita.example.com", initialAuth.serverUrl)
        assertEquals("alice", initialAuth.username)
        assertTrue(initialAuth.sessionExpired)

        val migratedOfflinePageFile = File(context.filesDir, "offline_pages/$DEFAULT_LEGACY_SERVER_ID/1000/0")
        assertTrue(migratedOfflinePageFile.exists())
        assertFalse(legacyOfflinePageFile.exists())

        coEvery {
            remoteDataSource.login("https://kavita.example.com", "alice", "pw")
        } returns UserDto(
            username = "alice",
            token = "new-jwt",
            refreshToken = "new-refresh",
            apiKey = "new-api-key",
        )
        coEvery { remoteDataSource.saveProgress(DEFAULT_LEGACY_SERVER_ID, any()) } returns Unit

        val result = repo.login("https://kavita.example.com", "alice", "pw")
        assertTrue(result.isSuccess)
        val afterAuth = repo.authState.value as AuthState.Authenticated
        assertEquals(1, afterAuth.profiles.size)
        assertEquals(DEFAULT_LEGACY_SERVER_ID, afterAuth.activeServerId)
        assertFalse(afterAuth.sessionExpired)

        // Kavita caches & offline files MUST remain intact
        assertNotNull(db.seriesDao().getById(DEFAULT_LEGACY_SERVER_ID, 10))
        assertTrue(migratedOfflinePageFile.exists())
        // Dirty progress flushed
        coVerify(exactly = 1) {
            remoteDataSource.saveProgress(DEFAULT_LEGACY_SERVER_ID, match { it.chapterId == 1000 && it.pageNum == 7 })
        }
        assertFalse(db.readingProgressDao().getByChapterId(DEFAULT_LEGACY_SERVER_ID, 1000)!!.isDirty)
    }

    @Test
    fun `different-user login adds second profile without wiping first server and supports switch rename and scoped removal`() = runTest {
        val aliceProfile = ServerProfile(
            id = "server-alice",
            name = "Alice Server",
            serverUrl = "https://kavita.example.com",
            username = "alice",
            selectedLibraryId = 1,
        )
        val prefs = FakePreferencesManager(
            AppPreferences(
                serverProfiles = listOf(aliceProfile),
                activeServerId = "server-alice",
            ),
        )
        val tokens = FakeTokenStorage(
            initialByServer = mapOf(
                "server-alice" to SecureTokens(accessToken = "old-jwt", refreshToken = "old-ref", apiKey = "old-key"),
            ),
        )
        val localId = seedKavitaAndLocalData(serverId = "server-alice")

        val aliceOfflineFile = File(context.filesDir, "offline_pages/server-alice/1000/0").apply {
            parentFile?.mkdirs()
            writeText("alice-bytes")
        }

        val repo = createRepo(prefs, tokens)
        repo.refreshAuthState()

        coEvery {
            remoteDataSource.login("https://kavita.example.com", "bob", "pw2")
        } returns UserDto(
            username = "bob",
            token = "bob-jwt",
            refreshToken = "bob-ref",
            apiKey = "bob-key",
        )

        val result = repo.login("https://kavita.example.com", "bob", "pw2", displayName = "Bob Account")
        assertTrue(result.isSuccess)
        val auth = repo.authState.value as AuthState.Authenticated
        assertEquals(2, auth.profiles.size)
        val bobProfile = auth.profiles.first { it.username == "bob" }
        assertEquals("Bob Account", bobProfile.name)
        assertEquals(bobProfile.id, auth.activeServerId)

        // Alice's data MUST still be intact
        assertNotNull(db.seriesDao().getById("server-alice", 10))
        assertTrue(aliceOfflineFile.exists())

        // Switch active server back to Alice & rename Bob
        repo.switchActiveServer("server-alice")
        assertEquals("server-alice", (repo.authState.value as AuthState.Authenticated).activeServerId)
        repo.renameServerProfile(bobProfile.id, "Bob Comics")
        assertEquals("Bob Comics", (repo.authState.value as AuthState.Authenticated).profileFor(bobProfile.id)?.name)

        // Seed Bob data + offline file, then remove Alice -> Bob & Local MUST survive
        seedKavitaOnlyData(serverId = bobProfile.id)
        val bobOfflineFile = File(context.filesDir, "offline_pages/${bobProfile.id}/1000/0").apply {
            parentFile?.mkdirs()
            writeText("bob-bytes")
        }

        repo.removeServerProfile("server-alice")
        val afterRemove = repo.authState.value as AuthState.Authenticated
        assertEquals(listOf(bobProfile.id), afterRemove.profiles.map { it.id })
        assertEquals(bobProfile.id, afterRemove.activeServerId)

        // Alice's data & offline files wiped
        assertNull(db.seriesDao().getById("server-alice", 10))
        assertNull(db.readingProgressDao().getByChapterId("server-alice", 1000))
        assertFalse(aliceOfflineFile.exists())
        assertNull(tokens.getTokens("server-alice").accessToken)

        // Bob's data & Local comic survive
        assertNotNull(db.seriesDao().getById(bobProfile.id, 10))
        assertTrue(bobOfflineFile.exists())
        assertNotNull(db.localComicDao().getById(localId))
        assertEquals(4, db.readingProgressDao().getByLocalComicId(localId)?.pageNum)
    }

    @Test
    fun `session expired event updates only affected server without wiping data`() = runTest {
        val profile = ServerProfile(
            id = "server-1",
            name = "Home Kavita",
            serverUrl = "https://kavita.example.com",
            username = "alice",
        )
        val prefs = FakePreferencesManager(
            AppPreferences(serverProfiles = listOf(profile), activeServerId = "server-1"),
        )
        val tokens = FakeTokenStorage(
            initialByServer = mapOf(
                "server-1" to SecureTokens(accessToken = "jwt", refreshToken = "ref", apiKey = "key"),
            ),
        )
        seedKavitaAndLocalData(serverId = "server-1")

        val repo = createRepo(prefs, tokens)
        repo.refreshAuthState()
        assertFalse((repo.authState.value as AuthState.Authenticated).isExpired("server-1"))

        val expiredEvent = async(start = CoroutineStart.UNDISPATCHED) {
            repo.sessionExpiredEvents.first()
        }
        authEventBus.emit(AuthEvent.SessionExpired("server-1"))
        val updated = repo.authState.value as AuthState.Authenticated
        assertTrue(updated.isExpired("server-1"))
        assertTrue(updated.sessionExpired)
        assertNotNull(db.seriesDao().getById("server-1", 10))
        assertEquals("server-1", expiredEvent.await())
    }

    @Test
    fun `full logout wipes all Kavita data and resets preferences while keeping local comics`() = runTest {
        val profile = ServerProfile(
            id = "server-1",
            name = "Home Kavita",
            serverUrl = "https://kavita.example.com",
            username = "alice",
            selectedLibraryId = 1,
        )
        val prefs = FakePreferencesManager(
            AppPreferences(serverProfiles = listOf(profile), activeServerId = "server-1"),
        )
        val tokens = FakeTokenStorage(
            initialByServer = mapOf(
                "server-1" to SecureTokens(accessToken = "jwt", refreshToken = "ref", apiKey = "key"),
            ),
        )
        val localId = seedKavitaAndLocalData(serverId = "server-1")
        val offlinePageFile = File(context.filesDir, "offline_pages/server-1/1000/0").apply {
            parentFile?.mkdirs()
            writeText("page-bytes")
        }

        val repo = createRepo(prefs, tokens)
        repo.logout(clearLocalServerSessionOnly = false)

        assertEquals(AuthState.Unauthenticated, repo.authState.value)
        assertTrue(prefs.getPreferences().serverProfiles.isEmpty())
        assertNull(prefs.getPreferences().activeServerId)
        assertNull(tokens.getTokens("server-1").accessToken)
        assertNull(tokens.getTokens("server-1").apiKey)
        assertNull(db.seriesDao().getById("server-1", 10))
        assertFalse(offlinePageFile.exists())
        assertNotNull(db.localComicDao().getById(localId))
    }

    @Test
    fun `login persists resolvedBaseUrl from redirect and deduplicates existing profile`() = runTest {
        val profile = ServerProfile(
            id = "server-1",
            name = "Home Kavita",
            serverUrl = "https://kavita.example.com",
            username = "alice",
            selectedLibraryId = 1,
        )
        val prefs = FakePreferencesManager(
            AppPreferences(serverProfiles = listOf(profile), activeServerId = "server-1"),
        )
        val tokens = FakeTokenStorage(
            initialByServer = mapOf(
                "server-1" to SecureTokens(accessToken = null, refreshToken = null, apiKey = "old-key"),
            ),
        )
        seedKavitaAndLocalData(serverId = "server-1")

        val repo = createRepo(prefs, tokens)
        repo.refreshAuthState()

        coEvery {
            remoteDataSource.login("http://kavita.example.com", "alice", "pw")
        } returns UserDto(
            username = "alice",
            token = "new-jwt",
            refreshToken = "new-refresh",
            apiKey = "new-api-key",
            resolvedBaseUrl = "https://kavita.example.com/",
        )
        coEvery { remoteDataSource.saveProgress("server-1", any()) } returns Unit

        val result = repo.login("http://kavita.example.com", "alice", "pw")
        assertTrue(result.isSuccess)
        val auth = repo.authState.value as AuthState.Authenticated
        assertEquals(1, auth.profiles.size)
        assertEquals("server-1", auth.activeServerId)
        assertEquals("https://kavita.example.com", auth.serverUrl)
        assertFalse(auth.sessionExpired)
        // Same-user detection uses effectiveUrl (https://...), preserving cached series and flushing progress
        assertNotNull(db.seriesDao().getById("server-1", 10))
        coVerify(exactly = 1) {
            remoteDataSource.saveProgress("server-1", match { it.chapterId == 1000 && it.pageNum == 7 })
        }
    }

    private suspend fun seedKavitaOnlyData(serverId: String) {
        db.libraryDao().upsert(LibraryEntity(serverId = serverId, id = 1, name = "Comics", typeValue = 1))
        db.seriesDao().upsert(
            SeriesEntity(
                serverId = serverId,
                id = 10,
                libraryId = 1,
                libraryName = "Comics",
                name = "Saga",
                localizedName = null,
                sortName = "Saga",
                summary = null,
                formatValue = 1,
                pages = 100,
                pagesRead = 10,
                minNumber = 1f,
                maxNumber = 1f,
                publicationStatus = 0,
                genresJson = "[]",
                tagsJson = "[]",
                writersJson = "[]",
                isWantToRead = false,
                lastModifiedEpochMs = 1000L,
                sortIndex = 0,
            ),
        )
        db.offlineCacheDao().upsertPage(
            OfflinePageCacheEntity(
                serverId = serverId,
                chapterId = 1000,
                pageNumber = 0,
                seriesId = 10,
                volumeId = 100,
                filePath = File(context.filesDir, "offline_pages/$serverId/1000/0").absolutePath,
                sizeBytes = 10L,
                lastAccessedAtEpochMs = 100L,
                isPinned = true,
            ),
        )
        db.readingProgressDao().upsert(
            ReadingProgressEntity(
                id = ReadingProgressEntity.kavitaKey(serverId, 1000),
                serverId = serverId,
                chapterId = 1000,
                seriesId = 10,
                volumeId = 100,
                libraryId = 1,
                pageNum = 7,
                totalPages = 20,
                updatedAtEpochMs = 500L,
                isDirty = true,
            ),
        )
    }

    private suspend fun seedKavitaAndLocalData(serverId: String = DEFAULT_LEGACY_SERVER_ID): Long {
        seedKavitaOnlyData(serverId)
        val localId = db.localComicDao().upsertPreservingId(
            LocalComicEntity(
                uri = "file:///local/comic.cbz",
                title = "Local Comic",
                pageCount = 12,
                lastOpenedAtEpochMs = 1000L,
                createdAtEpochMs = 1000L,
            ),
        )
        db.readingProgressDao().upsert(
            ReadingProgressEntity(
                id = ReadingProgressEntity.localKey(localId),
                localComicId = localId,
                pageNum = 4,
                totalPages = 12,
                updatedAtEpochMs = 1000L,
            ),
        )
        return localId
    }
}
