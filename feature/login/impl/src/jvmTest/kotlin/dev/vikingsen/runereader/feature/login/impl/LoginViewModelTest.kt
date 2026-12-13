package dev.vikingsen.runereader.feature.login.impl

import dev.vikingsen.runereader.feature.login.impl.resources.*

import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.OpdsCatalogProfile
import dev.vikingsen.runereader.core.model.OpdsServerType
import dev.vikingsen.runereader.core.model.ServerProfile
import dev.vikingsen.runereader.core.model.ServerType
import dev.vikingsen.runereader.domain.repository.AuthRepository
import dev.vikingsen.runereader.domain.repository.OpdsRepository
import dev.vikingsen.runereader.domain.usecase.LoginUseCase
import dev.vikingsen.runereader.domain.usecase.NormalizeServerUrlUseCase
import dev.vikingsen.runereader.feature.login.api.LoginRoute
import dev.vikingsen.runereader.feature.login.impl.di.featureLoginModule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.koin.core.parameter.parametersOf
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class FakeAuthRepository(
        initialAuthState: AuthState = AuthState.Unauthenticated,
    ) : AuthRepository {
        val mutableAuthState = MutableStateFlow(initialAuthState)
        override val authState: StateFlow<AuthState> = mutableAuthState

        private val _sessionExpiredEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
        override val sessionExpiredEvents: Flow<String> = _sessionExpiredEvents

        var nextLoginResult: Result<Unit> = Result.success(Unit)
        var lastLoginServerUrl: String? = null
        var lastLoginUsername: String? = null
        var lastLoginPassword: String? = null
        var lastLoginDisplayName: String? = null
        var lastLoginKosyncEnabled: Boolean? = null
        var loginCallCount = 0
        var enterLocalOnlyCount = 0

        override suspend fun login(
            serverUrl: String,
            username: String,
            password: String,
            displayName: String?,
            kosyncEnabled: Boolean,
        ): Result<Unit> {
            loginCallCount++
            lastLoginServerUrl = serverUrl
            lastLoginUsername = username
            lastLoginPassword = password
            lastLoginDisplayName = displayName
            lastLoginKosyncEnabled = kosyncEnabled
            if (nextLoginResult.isSuccess) {
                val profile = ServerProfile(
                    id = "default",
                    name = displayName?.takeIf { it.isNotBlank() } ?: "Kavita",
                    serverUrl = serverUrl,
                    username = username,
                    kosyncEnabled = kosyncEnabled,
                )
                mutableAuthState.value = AuthState.Authenticated(
                    profiles = listOf(profile),
                    activeServerId = profile.id,
                    expiredServerIds = emptySet(),
                )
            }
            return nextLoginResult
        }

        override suspend fun switchActiveServer(serverId: String) = Unit

        override suspend fun renameServerProfile(serverId: String, newName: String) = Unit

        override suspend fun removeServerProfile(serverId: String) = Unit

        override suspend fun enterLocalOnlyMode() {
            enterLocalOnlyCount++
            mutableAuthState.value = AuthState.LocalOnly
        }

        override suspend fun logout(clearLocalServerSessionOnly: Boolean) {
            mutableAuthState.value = AuthState.Unauthenticated
        }
    }

    private fun createViewModel(
        isReauth: Boolean = false,
        reauthServerId: String? = null,
        isAddingServer: Boolean = false,
        authRepository: AuthRepository = FakeAuthRepository(),
        opdsRepository: OpdsRepository? = null,
    ): LoginViewModel {
        val normalizeServerUrlUseCase = NormalizeServerUrlUseCase()
        val loginUseCase = LoginUseCase(
            normalizeServerUrlUseCase = normalizeServerUrlUseCase,
            authRepository = authRepository,
        )
        return LoginViewModel(
            route = LoginRoute(
                isReauth = isReauth,
                reauthServerId = reauthServerId,
                isAddingServer = isAddingServer,
            ),
            authRepository = authRepository,
            loginUseCase = loginUseCase,
            normalizeServerUrlUseCase = normalizeServerUrlUseCase,
            opdsRepository = opdsRepository,
        )
    }

    @Test
    fun `url normalization feedback shows normalized preview and rejects invalid schemes or whitespace`() = runTest {
        val authRepository = FakeAuthRepository()
        val viewModel = createViewModel(authRepository = authRepository)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }

        viewModel.onServerUrlChanged("kavita.example.com/")
        assertEquals("https://kavita.example.com", viewModel.uiState.value.normalizedServerUrl)
        assertNull(viewModel.uiState.value.serverUrlErrorRes)

        viewModel.onServerUrlChanged("https://kavita.example.com")
        assertNull(viewModel.uiState.value.normalizedServerUrl)

        viewModel.onUsernameChanged("alice")
        viewModel.onPasswordChanged("secret")

        viewModel.onServerUrlChanged("ftp://kavita.example.com")
        viewModel.submitLogin()
        assertEquals(Res.string.login_error_server_url_scheme, viewModel.uiState.value.serverUrlErrorRes)
        assertEquals(0, authRepository.loginCallCount)

        viewModel.onServerUrlChanged("my kavita server")
        viewModel.submitLogin()
        assertEquals(Res.string.login_error_server_url_whitespace, viewModel.uiState.value.serverUrlErrorRes)
        assertEquals(0, authRepository.loginCallCount)

        viewModel.onServerUrlChanged("https://kavita.example.com:99999")
        viewModel.submitLogin()
        assertEquals(Res.string.login_error_server_url_port, viewModel.uiState.value.serverUrlErrorRes)
        assertEquals(0, authRepository.loginCallCount)
    }

    @Test
    fun `empty field validation reports errors without calling AuthRepository`() = runTest {
        val authRepository = FakeAuthRepository()
        val viewModel = createViewModel(authRepository = authRepository)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }

        viewModel.submitLogin()

        val state = viewModel.uiState.value
        assertEquals(Res.string.login_error_server_url_empty, state.serverUrlErrorRes)
        assertEquals(Res.string.login_error_username_empty, state.usernameErrorRes)
        assertEquals(Res.string.login_error_password_empty, state.passwordErrorRes)
        assertEquals(0, authRepository.loginCallCount)

        viewModel.onServerUrlChanged("https://kavita.example.com")
        assertNull(viewModel.uiState.value.serverUrlErrorRes)

        viewModel.onUsernameChanged("alice")
        assertNull(viewModel.uiState.value.usernameErrorRes)

        viewModel.onPasswordChanged("secret")
        assertNull(viewModel.uiState.value.passwordErrorRes)
    }

    @Test
    fun `successful login normalizes URL, clears password, and emits LoginSuccess event`() = runTest {
        val authRepository = FakeAuthRepository()
        val viewModel = createViewModel(isReauth = false, authRepository = authRepository)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }

        viewModel.onServerUrlChanged("  kavita.example.com/  ")
        viewModel.onUsernameChanged("  alice ")
        viewModel.onPasswordChanged("hunter2")

        viewModel.submitLogin()

        val event = viewModel.events.first()
        assertEquals(LoginEvent.LoginSuccess(shouldPop = false), event)
        assertEquals("https://kavita.example.com", authRepository.lastLoginServerUrl)
        assertEquals("alice", authRepository.lastLoginUsername)
        assertEquals("hunter2", authRepository.lastLoginPassword)
        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals("", viewModel.uiState.value.password)
        assertNull(viewModel.uiState.value.generalErrorRes)
    }

    @Test
    fun `auth and network errors map to localized error resources`() = runTest {
        val authRepository = FakeAuthRepository()
        val viewModel = createViewModel(authRepository = authRepository)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }

        viewModel.onServerUrlChanged("https://kavita.example.com")
        viewModel.onUsernameChanged("alice")
        viewModel.onPasswordChanged("wrong")

        val cases = listOf(
            Exception("HTTP 401: Unauthorized") to Res.string.login_error_invalid_credentials,
            Exception("HTTP 404: Not Found") to Res.string.login_error_server_not_found,
            Exception("HTTP 502: Bad Gateway") to Res.string.login_error_server_error,
            UnknownHostException("kavita.example.com") to Res.string.login_error_host_unreachable,
            ConnectException("Connection refused") to Res.string.login_error_connection_refused,
            SocketTimeoutException("Timed out") to Res.string.login_error_timeout,
            SSLException("Handshake failed") to Res.string.login_error_ssl,
            IllegalStateException("Unexpected") to Res.string.login_error_generic,
        )

        for ((exception, expectedRes) in cases) {
            authRepository.nextLoginResult = Result.failure(exception)
            viewModel.submitLogin()
            assertEquals(expectedRes, viewModel.uiState.value.generalErrorRes)
            assertFalse(viewModel.uiState.value.isLoading)
        }
    }

    @Test
    fun `isReauth prefills serverUrl and username from AuthState and emits isReauth on success`() = runTest {
        val profile = ServerProfile(
            id = "default",
            name = "Home Kavita",
            serverUrl = "https://comics.lan:5000",
            username = "reader",
        )
        val authRepository = FakeAuthRepository(
            initialAuthState = AuthState.Authenticated(
                profiles = listOf(profile),
                activeServerId = "default",
                expiredServerIds = setOf("default"),
            ),
        )
        val viewModel = createViewModel(isReauth = true, reauthServerId = "default", authRepository = authRepository)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }

        assertEquals("https://comics.lan:5000", viewModel.uiState.value.serverUrl)
        assertEquals("reader", viewModel.uiState.value.username)
        assertTrue(viewModel.uiState.value.isReauth)

        viewModel.onPasswordChanged("new-pass")
        viewModel.submitLogin()

        assertEquals(LoginEvent.LoginSuccess(shouldPop = true), viewModel.events.first())
    }

    @Test
    fun `isReauth prefills when AuthState transitions from Loading to Authenticated`() = runTest {
        val authRepository = FakeAuthRepository(initialAuthState = AuthState.Loading)
        val viewModel = createViewModel(isReauth = true, authRepository = authRepository)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }

        assertEquals("", viewModel.uiState.value.serverUrl)

        authRepository.mutableAuthState.value = AuthState.Authenticated(
            profiles = listOf(
                ServerProfile(
                    id = "default",
                    name = "Delayed",
                    serverUrl = "https://delayed.example.com",
                    username = "bob",
                ),
            ),
            activeServerId = "default",
            expiredServerIds = setOf("default"),
        )

        assertEquals("https://delayed.example.com", viewModel.uiState.value.serverUrl)
        assertEquals("bob", viewModel.uiState.value.username)
    }

    @Test
    fun `enterLocalOnlyMode updates repository and emits LocalOnlySelected`() = runTest {
        val authRepository = FakeAuthRepository()
        val viewModel = createViewModel(authRepository = authRepository)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }

        viewModel.enterLocalOnlyMode()

        assertEquals(LoginEvent.LocalOnlySelected, viewModel.events.first())
        assertEquals(1, authRepository.enterLocalOnlyCount)
        assertEquals(AuthState.LocalOnly, authRepository.authState.value)
    }

    @Test
    fun `togglePasswordVisibility flips visibility flag`() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }

        assertFalse(viewModel.uiState.value.isPasswordVisible)
        viewModel.togglePasswordVisibility()
        assertTrue(viewModel.uiState.value.isPasswordVisible)
        viewModel.togglePasswordVisibility()
        assertFalse(viewModel.uiState.value.isPasswordVisible)
    }

    @Test
    fun `featureLoginModule resolves LoginViewModel with isReauth parameter`() {
        val authRepository = mockk<AuthRepository>(relaxed = true) {
            coEvery { authState } returns MutableStateFlow(AuthState.Unauthenticated)
        }
        val normalizeUseCase = NormalizeServerUrlUseCase()
        val loginUseCase = LoginUseCase(normalizeUseCase, authRepository)

        val app = koinApplication {
            modules(
                module {
                    single { authRepository }
                    single { normalizeUseCase }
                    single { loginUseCase }
                },
                featureLoginModule,
            )
        }
        val viewModel = app.koin.get<LoginViewModel> { parametersOf(LoginRoute(isReauth = true)) }
        assertTrue(viewModel.uiState.value.isReauth)
        coVerify(atLeast = 1) { authRepository.authState }
        app.close()
    }

    @Test
    fun `selecting Calibre-Web enables KOSync and saves via OpdsRepository without requiring credentials`() = runTest {
        val authRepository = FakeAuthRepository()
        val opdsRepository = mockk<OpdsRepository>(relaxed = true)
        coEvery {
            opdsRepository.addOrUpdateCatalog(
                name = any(),
                catalogUrl = any(),
                username = any(),
                password = any(),
                editingCatalogId = any(),
                serverType = any(),
                kosyncEnabled = any(),
                kosyncUrlOverride = any(),
            )
        } returns Result.success(
            OpdsCatalogProfile(
                id = "cwa-1",
                name = "My CWA",
                catalogUrl = "https://cwa.example.com/opds",
                serverType = OpdsServerType.CALIBRE_WEB_AUTOMATED,
                kosyncEnabled = true,
            ),
        )

        val viewModel = createViewModel(
            isAddingServer = false,
            authRepository = authRepository,
            opdsRepository = opdsRepository,
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }

        viewModel.onServerTypeSelected(ServerType.CALIBRE_WEB)
        assertTrue(viewModel.uiState.value.kosyncEnabled)

        viewModel.onServerNameChanged("My CWA")
        viewModel.onServerUrlChanged("cwa.example.com/opds")
        viewModel.submitLogin()

        coVerify(exactly = 1) {
            opdsRepository.addOrUpdateCatalog(
                name = "My CWA",
                catalogUrl = "https://cwa.example.com/opds",
                username = null,
                password = null,
                editingCatalogId = null,
                serverType = OpdsServerType.CALIBRE_WEB_AUTOMATED,
                kosyncEnabled = true,
                kosyncUrlOverride = null,
            )
        }
        assertEquals(1, authRepository.enterLocalOnlyCount)
    }

    @Test
    fun `selecting Generic OPDS disables KOSync`() = runTest {
        val viewModel = createViewModel(isAddingServer = true)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }

        viewModel.onServerTypeSelected(ServerType.GENERIC_OPDS)
        assertEquals(ServerType.GENERIC_OPDS, viewModel.uiState.value.serverType)
        assertEquals(false, viewModel.uiState.value.kosyncEnabled)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    private val testDispatcher: TestDispatcher = UnconfinedTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(testDispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}
