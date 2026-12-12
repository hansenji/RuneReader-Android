package dev.vikingsen.runereader

import dev.vikingsen.runereader.composeapp.resources.Res
import dev.vikingsen.runereader.composeapp.resources.error_open_cbz_failed

import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.LocalComic
import dev.vikingsen.runereader.core.model.ServerProfile
import dev.vikingsen.runereader.domain.repository.AuthRepository
import dev.vikingsen.runereader.domain.repository.LocalComicRepository
import dev.vikingsen.runereader.feature.reader.api.ReaderRoute
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppNavViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `authState mirrors AuthRepository transitions from Loading to Unauthenticated, LocalOnly, and Authenticated`() = runTest {
        val repoAuthState = MutableStateFlow<AuthState>(AuthState.Loading)
        val authRepository = mockk<AuthRepository> {
            every { authState } returns repoAuthState
            every { sessionExpiredEvents } returns MutableSharedFlow()
        }
        val localComicRepository = mockk<LocalComicRepository>(relaxed = true)
        val viewModel = AppNavViewModel(authRepository, localComicRepository)

        val collected = mutableListOf<AuthState>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.authState.collect { collected.add(it) }
        }

        assertEquals(AuthState.Loading, viewModel.authState.value)

        repoAuthState.value = AuthState.Unauthenticated
        advanceUntilIdle()
        assertEquals(AuthState.Unauthenticated, viewModel.authState.value)

        repoAuthState.value = AuthState.LocalOnly
        advanceUntilIdle()
        assertEquals(AuthState.LocalOnly, viewModel.authState.value)

        val authenticated = AuthState.Authenticated(
            profiles = listOf(
                ServerProfile(
                    id = "default",
                    name = "Home Kavita",
                    serverUrl = "https://kavita.example.com",
                    username = "reader",
                ),
            ),
            activeServerId = "default",
        )
        repoAuthState.value = authenticated
        advanceUntilIdle()
        assertEquals(authenticated, viewModel.authState.value)

        job.cancel()
    }

    @Test
    fun `handleActionViewUri imports cbz and emits OpenLocalComic event`() = runTest {
        val authRepository = mockk<AuthRepository> {
            every { authState } returns MutableStateFlow(AuthState.LocalOnly)
            every { sessionExpiredEvents } returns MutableSharedFlow()
        }
        val localComic = LocalComic(
            id = 42L,
            uri = "file:///data/user/0/dev.vikingsen.runereader/files/local_comics/sample.cbz",
            title = "Sample Comic",
            pageCount = 24,
            lastOpenedAtEpochMs = 1_000L,
            createdAtEpochMs = 1_000L,
        )
        val localComicRepository = mockk<LocalComicRepository> {
            coEvery { importFromUri("content://sample/comic.cbz", isActionView = true) } returns Result.success(localComic)
        }
        val viewModel = AppNavViewModel(authRepository, localComicRepository)

        viewModel.handleActionViewUri("content://sample/comic.cbz")
        advanceUntilIdle()

        val event = viewModel.navEvents.first()
        assertEquals(AppNavEvent.OpenLocalComic(ReaderRoute.LocalComic(42L)), event)
        coVerify(exactly = 1) {
            localComicRepository.importFromUri("content://sample/comic.cbz", isActionView = true)
        }
    }

    @Test
    fun `handleActionViewUri emits localized ShowError when import fails`() = runTest {
        val authRepository = mockk<AuthRepository> {
            every { authState } returns MutableStateFlow(AuthState.LocalOnly)
            every { sessionExpiredEvents } returns MutableSharedFlow()
        }
        val localComicRepository = mockk<LocalComicRepository> {
            coEvery { importFromUri(any(), isActionView = true) } returns Result.failure(IllegalStateException("Corrupt archive"))
        }
        val viewModel = AppNavViewModel(authRepository, localComicRepository)

        viewModel.handleActionViewUri("content://bad/file.cbz")
        advanceUntilIdle()

        val event = viewModel.navEvents.first()
        assertEquals(AppNavEvent.ShowError(Res.string.error_open_cbz_failed), event)
    }

    @Test
    fun `handleActionViewUri ignores blank URI`() = runTest {
        val authRepository = mockk<AuthRepository> {
            every { authState } returns MutableStateFlow(AuthState.LocalOnly)
            every { sessionExpiredEvents } returns MutableSharedFlow()
        }
        val localComicRepository = mockk<LocalComicRepository>(relaxed = true)
        val viewModel = AppNavViewModel(authRepository, localComicRepository)

        viewModel.handleActionViewUri("   ")
        advanceUntilIdle()

        coVerify(exactly = 0) { localComicRepository.importFromUri(any(), any()) }
    }

    @Test
    fun `sessionExpiredEvents forwards repository events`() = runTest {
        val expiredFlow = MutableSharedFlow<String>(extraBufferCapacity = 1)
        val profile = ServerProfile(
            id = "default",
            name = "Home Kavita",
            serverUrl = "https://kavita.example.com",
            username = "reader",
        )
        val authRepository = mockk<AuthRepository> {
            every { authState } returns MutableStateFlow(
                AuthState.Authenticated(
                    profiles = listOf(profile),
                    activeServerId = "default",
                    expiredServerIds = setOf("default"),
                ),
            )
            every { sessionExpiredEvents } returns expiredFlow
        }
        val localComicRepository = mockk<LocalComicRepository>(relaxed = true)
        val viewModel = AppNavViewModel(authRepository, localComicRepository)

        var receivedServerId: String? = null
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            receivedServerId = viewModel.sessionExpiredEvents.first()
        }

        expiredFlow.emit("default")
        advanceUntilIdle()
        assertEquals("default", receivedServerId)
        job.cancel()
    }
}
