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
    fun `same-user re-login preserves Room caches, offline files, and flushes dirty progress`() = runTest {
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
        seedKavitaAndLocalData()

        val offlinePageFile = File(context.filesDir, "offline_pages/1000/0").apply {
            parentFile?.mkdirs()
            writeText("page-bytes")
        }

        val repo = createRepo(prefs, tokens)
        repo.refreshAuthState()
        assertEquals(
            AuthState.Authenticated("https://kavita.example.com", "alice", sessionExpired = true),
            repo.authState.value,
        )

        coEvery {
            remoteDataSource.login("https://kavita.example.com", "alice", "pw")
        } returns UserDto(
            username = "alice",
            token = "new-jwt",
            refreshToken = "new-refresh",
            apiKey = "new-api-key",
        )
        coEvery { remoteDataSource.saveProgress(any()) } returns Unit

        val result = repo.login("https://kavita.example.com", "alice", "pw")
        assertTrue(result.isSuccess)
        assertEquals(
            AuthState.Authenticated("https://kavita.example.com", "alice", sessionExpired = false),
            repo.authState.value,
        )

        // Kavita caches & offline files MUST remain intact
        assertNotNull(db.seriesDao().getById(10))
        assertTrue(offlinePageFile.exists())
        // Dirty progress flushed
        coVerify(exactly = 1) { remoteDataSource.saveProgress(match { it.chapterId == 1000 && it.pageNum == 7 }) }
        assertFalse(db.readingProgressDao().getByChapterId(1000)!!.isDirty)
    }

    @Test
    fun `different-user login wipes Kavita data and offline_pages while preserving local comics`() = runTest {
        val prefs = FakePreferencesManager(
            AppPreferences(
                serverUrl = "https://kavita.example.com",
                username = "alice",
                selectedLibraryId = 1,
            ),
        )
        val tokens = FakeTokenStorage(
            SecureTokens(accessToken = "old-jwt", refreshToken = "old-ref", apiKey = "old-key"),
        )
        val localId = seedKavitaAndLocalData()

        val offlinePageFile = File(context.filesDir, "offline_pages/1000/0").apply {
            parentFile?.mkdirs()
            writeText("page-bytes")
        }

        val repo = createRepo(prefs, tokens)

        coEvery {
            remoteDataSource.login("https://kavita.example.com", "bob", "pw2")
        } returns UserDto(
            username = "bob",
            token = "bob-jwt",
            refreshToken = "bob-ref",
            apiKey = "bob-key",
        )

        val result = repo.login("https://kavita.example.com", "bob", "pw2")
        assertTrue(result.isSuccess)
        assertEquals(
            AuthState.Authenticated("https://kavita.example.com", "bob", sessionExpired = false),
            repo.authState.value,
        )
        assertNull(prefs.getPreferences().selectedLibraryId)

        // Kavita tables & offline_pages MUST be wiped
        assertNull(db.seriesDao().getById(10))
        assertTrue(db.libraryDao().getAll().isEmpty())
        assertNull(db.readingProgressDao().getByChapterId(1000))
        assertFalse(offlinePageFile.exists())

        // Local comic & local progress MUST survive
        assertNotNull(db.localComicDao().getById(localId))
        assertEquals(4, db.readingProgressDao().getByLocalComicId(localId)?.pageNum)
    }

    @Test
    fun `session expired event updates authState without wiping data`() = runTest {
        val prefs = FakePreferencesManager(
            AppPreferences(serverUrl = "https://kavita.example.com", username = "alice"),
        )
        val tokens = FakeTokenStorage(
            SecureTokens(accessToken = "jwt", refreshToken = "ref", apiKey = "key"),
        )
        seedKavitaAndLocalData()

        val repo = createRepo(prefs, tokens)
        repo.refreshAuthState()
        assertEquals(
            AuthState.Authenticated("https://kavita.example.com", "alice", sessionExpired = false),
            repo.authState.value,
        )

        val expiredEvent = async(start = CoroutineStart.UNDISPATCHED) {
            repo.sessionExpiredEvents.first()
        }
        authEventBus.emit(AuthEvent.SessionExpired)
        assertEquals(
            AuthState.Authenticated("https://kavita.example.com", "alice", sessionExpired = true),
            repo.authState.value,
        )
        assertNotNull(db.seriesDao().getById(10))
        assertEquals(Unit, expiredEvent.await())
    }

    @Test
    fun `full logout wipes Kavita data and resets preferences while keeping local comics`() = runTest {
        val prefs = FakePreferencesManager(
            AppPreferences(serverUrl = "https://kavita.example.com", username = "alice", selectedLibraryId = 1),
        )
        val tokens = FakeTokenStorage(
            SecureTokens(accessToken = "jwt", refreshToken = "ref", apiKey = "key"),
        )
        val localId = seedKavitaAndLocalData()
        val offlinePageFile = File(context.filesDir, "offline_pages/1000/0").apply {
            parentFile?.mkdirs()
            writeText("page-bytes")
        }

        val repo = createRepo(prefs, tokens)
        repo.logout(clearLocalServerSessionOnly = false)

        assertEquals(AuthState.Unauthenticated, repo.authState.value)
        assertNull(prefs.getPreferences().serverUrl)
        assertNull(prefs.getPreferences().username)
        assertNull(prefs.getPreferences().selectedLibraryId)
        assertNull(tokens.getTokens().accessToken)
        assertNull(tokens.getTokens().apiKey)
        assertNull(db.seriesDao().getById(10))
        assertFalse(offlinePageFile.exists())
        assertNotNull(db.localComicDao().getById(localId))
    }

    @Test
    fun `login persists resolvedBaseUrl from redirect in PreferencesManager and AuthState`() = runTest {
        val prefs = FakePreferencesManager(
            AppPreferences(
                serverUrl = "https://kavita.example.com",
                username = "alice",
                selectedLibraryId = 1,
            ),
        )
        val tokens = FakeTokenStorage(
            SecureTokens(accessToken = null, refreshToken = null, apiKey = "old-key"),
        )
        seedKavitaAndLocalData()

        val repo = createRepo(prefs, tokens)

        coEvery {
            remoteDataSource.login("http://kavita.example.com", "alice", "pw")
        } returns UserDto(
            username = "alice",
            token = "new-jwt",
            refreshToken = "new-refresh",
            apiKey = "new-api-key",
            resolvedBaseUrl = "https://kavita.example.com/",
        )
        coEvery { remoteDataSource.saveProgress(any()) } returns Unit

        val result = repo.login("http://kavita.example.com", "alice", "pw")
        assertTrue(result.isSuccess)
        assertEquals("https://kavita.example.com", prefs.getPreferences().serverUrl)
        assertEquals(
            AuthState.Authenticated("https://kavita.example.com", "alice", sessionExpired = false),
            repo.authState.value,
        )
        // Same-user detection uses effectiveUrl (https://...), preserving cached series and flushing progress
        assertNotNull(db.seriesDao().getById(10))
        coVerify(exactly = 1) { remoteDataSource.saveProgress(match { it.chapterId == 1000 && it.pageNum == 7 }) }
    }

    private suspend fun seedKavitaAndLocalData(): Long {
        db.libraryDao().upsert(LibraryEntity(id = 1, name = "Comics", typeValue = 1))
        db.seriesDao().upsert(
            SeriesEntity(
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
                chapterId = 1000,
                pageNumber = 0,
                seriesId = 10,
                volumeId = 100,
                filePath = File(context.filesDir, "offline_pages/1000/0").absolutePath,
                sizeBytes = 10L,
                lastAccessedAtEpochMs = 100L,
                isPinned = true,
            ),
        )
        db.readingProgressDao().upsert(
            ReadingProgressEntity(
                id = ReadingProgressEntity.kavitaKey(1000),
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
