package dev.vikingsen.runereader.feature.login.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.domain.repository.AuthRepository
import dev.vikingsen.runereader.domain.usecase.LoginUseCase
import dev.vikingsen.runereader.domain.usecase.NormalizeServerUrlUseCase
import dev.vikingsen.runereader.feature.login.api.LoginRoute
import dev.vikingsen.runereader.feature.login.impl.resources.Res
import dev.vikingsen.runereader.feature.login.impl.resources.login_error_connection_refused
import dev.vikingsen.runereader.feature.login.impl.resources.login_error_generic
import dev.vikingsen.runereader.feature.login.impl.resources.login_error_host_unreachable
import dev.vikingsen.runereader.feature.login.impl.resources.login_error_invalid_credentials
import dev.vikingsen.runereader.feature.login.impl.resources.login_error_network
import dev.vikingsen.runereader.feature.login.impl.resources.login_error_password_empty
import dev.vikingsen.runereader.feature.login.impl.resources.login_error_server_error
import dev.vikingsen.runereader.feature.login.impl.resources.login_error_server_not_found
import dev.vikingsen.runereader.feature.login.impl.resources.login_error_server_url_empty
import dev.vikingsen.runereader.feature.login.impl.resources.login_error_server_url_invalid
import dev.vikingsen.runereader.feature.login.impl.resources.login_error_server_url_port
import dev.vikingsen.runereader.feature.login.impl.resources.login_error_server_url_scheme
import dev.vikingsen.runereader.feature.login.impl.resources.login_error_server_url_whitespace
import dev.vikingsen.runereader.feature.login.impl.resources.login_error_ssl
import dev.vikingsen.runereader.feature.login.impl.resources.login_error_timeout
import dev.vikingsen.runereader.feature.login.impl.resources.login_error_username_empty
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource

class LoginViewModel(
    private val route: LoginRoute,
    private val authRepository: AuthRepository,
    private val loginUseCase: LoginUseCase,
    private val normalizeServerUrlUseCase: NormalizeServerUrlUseCase,
) : ViewModel() {

    private val isReauth: Boolean get() = route.isReauth
    private val isAddingServer: Boolean get() = route.isAddingServer

    private var hasUserEditedServerName = false
    private var hasUserEditedServerUrl = false
    private var hasUserEditedUsername = false

    private val initialUiState = createInitialUiState()
    private val _uiState = MutableStateFlow(initialUiState)

    val uiState: StateFlow<LoginUiState> = _uiState
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = initialUiState,
        )

    private val _events = Channel<LoginEvent>(Channel.BUFFERED)
    val events: Flow<LoginEvent> = _events.receiveAsFlow()

    init {
        if (isReauth) {
            viewModelScope.launch {
                authRepository.authState.collect { authState ->
                    if (authState is AuthState.Authenticated) {
                        val targetProfile = route.reauthServerId?.let { authState.profileFor(it) }
                            ?: authState.activeProfile
                        _uiState.update { current ->
                            val updatedServerName = if (!hasUserEditedServerName && current.serverName.isBlank()) {
                                targetProfile.name
                            } else {
                                current.serverName
                            }
                            val updatedServerUrl = if (!hasUserEditedServerUrl && current.serverUrl.isBlank()) {
                                targetProfile.serverUrl
                            } else {
                                current.serverUrl
                            }
                            val updatedUsername = if (!hasUserEditedUsername && current.username.isBlank()) {
                                targetProfile.username
                            } else {
                                current.username
                            }
                            current.copy(
                                serverName = updatedServerName,
                                serverUrl = updatedServerUrl,
                                normalizedServerUrl = computeNormalizedPreview(updatedServerUrl),
                                username = updatedUsername,
                            )
                        }
                    }
                }
            }
        }
    }

    fun onServerNameChanged(value: String) {
        hasUserEditedServerName = true
        _uiState.update { current ->
            current.copy(
                serverName = value,
                generalErrorRes = null,
            )
        }
    }

    fun onServerUrlChanged(value: String) {
        hasUserEditedServerUrl = true
        _uiState.update { current ->
            current.copy(
                serverUrl = value,
                normalizedServerUrl = computeNormalizedPreview(value),
                serverUrlErrorRes = null,
                generalErrorRes = null,
            )
        }
    }

    fun onUsernameChanged(value: String) {
        hasUserEditedUsername = true
        _uiState.update { current ->
            current.copy(
                username = value,
                usernameErrorRes = null,
                generalErrorRes = null,
            )
        }
    }

    fun onPasswordChanged(value: String) {
        _uiState.update { current ->
            current.copy(
                password = value,
                passwordErrorRes = null,
                generalErrorRes = null,
            )
        }
    }

    fun togglePasswordVisibility() {
        _uiState.update { current ->
            current.copy(isPasswordVisible = !current.isPasswordVisible)
        }
    }

    fun submitLogin() {
        val current = _uiState.value
        if (current.isLoading) return

        val serverUrlResult = normalizeServerUrlUseCase(current.serverUrl)
        val serverUrlError = serverUrlResult.exceptionOrNull()?.let { error ->
            mapServerUrlError(current.serverUrl, error)
        }
        val usernameError = if (current.username.isBlank()) {
            Res.string.login_error_username_empty
        } else {
            null
        }
        val passwordError = if (current.password.isEmpty()) {
            Res.string.login_error_password_empty
        } else {
            null
        }

        if (serverUrlError != null || usernameError != null || passwordError != null) {
            _uiState.update {
                it.copy(
                    serverUrlErrorRes = serverUrlError,
                    usernameErrorRes = usernameError,
                    passwordErrorRes = passwordError,
                    generalErrorRes = null,
                )
            }
            return
        }

        val normalizedUrl = serverUrlResult.getOrThrow()
        _uiState.update {
            it.copy(
                normalizedServerUrl = if (normalizedUrl != current.serverUrl.trim()) normalizedUrl else null,
                serverUrlErrorRes = null,
                usernameErrorRes = null,
                passwordErrorRes = null,
                generalErrorRes = null,
                isLoading = true,
            )
        }

        viewModelScope.launch {
            val result = loginUseCase(
                serverUrl = normalizedUrl,
                username = current.username,
                password = current.password,
                displayName = current.serverName,
            )
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(isLoading = false, password = "") }
                    _events.send(LoginEvent.LoginSuccess(shouldPop = isReauth || isAddingServer))
                },
                onFailure = { throwable ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            generalErrorRes = mapLoginError(throwable),
                        )
                    }
                },
            )
        }
    }

    fun enterLocalOnlyMode() {
        if (_uiState.value.isLoading) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, generalErrorRes = null) }
            authRepository.enterLocalOnlyMode()
            _uiState.update { it.copy(isLoading = false) }
            _events.send(LoginEvent.LocalOnlySelected)
        }
    }

    private fun createInitialUiState(): LoginUiState {
        val currentAuth = authRepository.authState.value
        val targetProfile = if (isReauth && currentAuth is AuthState.Authenticated) {
            route.reauthServerId?.let { currentAuth.profileFor(it) } ?: currentAuth.activeProfile
        } else {
            null
        }
        val prefilledUrl = targetProfile?.serverUrl.orEmpty()
        return LoginUiState(
            isReauth = isReauth,
            isAddingServer = isAddingServer,
            serverName = targetProfile?.name.orEmpty(),
            serverUrl = prefilledUrl,
            normalizedServerUrl = computeNormalizedPreview(prefilledUrl),
            username = targetProfile?.username.orEmpty(),
        )
    }

    private fun computeNormalizedPreview(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        val normalized = normalizeServerUrlUseCase(trimmed).getOrNull() ?: return null
        return normalized.takeIf { it != trimmed }
    }

    private fun mapServerUrlError(rawUrl: String, error: Throwable): StringResource {
        if (rawUrl.isBlank()) return Res.string.login_error_server_url_empty
        val message = error.message.orEmpty()
        return when {
            message.contains("blank", ignoreCase = true) -> Res.string.login_error_server_url_empty
            message.contains("whitespace", ignoreCase = true) -> Res.string.login_error_server_url_whitespace
            message.contains("scheme", ignoreCase = true) -> Res.string.login_error_server_url_scheme
            message.contains("port", ignoreCase = true) -> Res.string.login_error_server_url_port
            else -> Res.string.login_error_server_url_invalid
        }
    }

    private fun mapLoginError(throwable: Throwable): StringResource {
        val chain = generateSequence(throwable) { it.cause }.take(6).toList()
        for (cause in chain) {
            val name = cause::class.simpleName.orEmpty()
            when {
                name == "UnknownHostException" -> return Res.string.login_error_host_unreachable
                name == "ConnectException" -> return Res.string.login_error_connection_refused
                name == "SocketTimeoutException" -> return Res.string.login_error_timeout
                name == "SSLException" || name.startsWith("SSL") -> return Res.string.login_error_ssl
                name.contains("Timeout", ignoreCase = true) -> return Res.string.login_error_timeout
            }
        }
        if (chain.any {
                val name = it::class.simpleName.orEmpty()
                name.endsWith("IOException") || name == "EOFException" || name.contains("Socket", ignoreCase = true)
            }
        ) {
            return Res.string.login_error_network
        }

        val message = throwable.message.orEmpty()
        return when {
            message.startsWith("HTTP 401") || message.startsWith("HTTP 403") ->
                Res.string.login_error_invalid_credentials
            message.startsWith("HTTP 404") ->
                Res.string.login_error_server_not_found
            message.startsWith("HTTP 5") ->
                Res.string.login_error_server_error
            throwable is IllegalArgumentException ->
                mapServerUrlError(_uiState.value.serverUrl, throwable)
            else -> Res.string.login_error_generic
        }
    }
}
