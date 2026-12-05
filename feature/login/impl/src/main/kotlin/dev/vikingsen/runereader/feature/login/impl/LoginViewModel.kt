package dev.vikingsen.runereader.feature.login.impl

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.domain.repository.AuthRepository
import dev.vikingsen.runereader.domain.usecase.LoginUseCase
import dev.vikingsen.runereader.domain.usecase.NormalizeServerUrlUseCase
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

class LoginViewModel(
    private val isReauth: Boolean,
    private val authRepository: AuthRepository,
    private val loginUseCase: LoginUseCase,
    private val normalizeServerUrlUseCase: NormalizeServerUrlUseCase,
) : ViewModel() {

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
                        _uiState.update { current ->
                            val updatedServerUrl = if (!hasUserEditedServerUrl && current.serverUrl.isBlank()) {
                                authState.serverUrl
                            } else {
                                current.serverUrl
                            }
                            val updatedUsername = if (!hasUserEditedUsername && current.username.isBlank()) {
                                authState.username
                            } else {
                                current.username
                            }
                            current.copy(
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
            R.string.login_error_username_empty
        } else {
            null
        }
        val passwordError = if (current.password.isEmpty()) {
            R.string.login_error_password_empty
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
            )
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(isLoading = false, password = "") }
                    _events.send(LoginEvent.LoginSuccess(isReauth = isReauth))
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
        val prefilledUrl = if (isReauth && currentAuth is AuthState.Authenticated) {
            currentAuth.serverUrl
        } else {
            ""
        }
        val prefilledUsername = if (isReauth && currentAuth is AuthState.Authenticated) {
            currentAuth.username
        } else {
            ""
        }
        return LoginUiState(
            isReauth = isReauth,
            serverUrl = prefilledUrl,
            normalizedServerUrl = computeNormalizedPreview(prefilledUrl),
            username = prefilledUsername,
        )
    }

    private fun computeNormalizedPreview(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        val normalized = normalizeServerUrlUseCase(trimmed).getOrNull() ?: return null
        return normalized.takeIf { it != trimmed }
    }

    @StringRes
    private fun mapServerUrlError(rawUrl: String, error: Throwable): Int {
        if (rawUrl.isBlank()) return R.string.login_error_server_url_empty
        val message = error.message.orEmpty()
        return when {
            message.contains("blank", ignoreCase = true) -> R.string.login_error_server_url_empty
            message.contains("whitespace", ignoreCase = true) -> R.string.login_error_server_url_whitespace
            message.contains("scheme", ignoreCase = true) -> R.string.login_error_server_url_scheme
            message.contains("port", ignoreCase = true) -> R.string.login_error_server_url_port
            else -> R.string.login_error_server_url_invalid
        }
    }

    @StringRes
    private fun mapLoginError(throwable: Throwable): Int {
        val chain = generateSequence(throwable) { it.cause }.take(6).toList()
        for (cause in chain) {
            when {
                cause is UnknownHostException -> return R.string.login_error_host_unreachable
                cause is ConnectException -> return R.string.login_error_connection_refused
                cause is SocketTimeoutException -> return R.string.login_error_timeout
                cause is SSLException -> return R.string.login_error_ssl
                cause::class.simpleName?.contains("Timeout", ignoreCase = true) == true -> {
                    return R.string.login_error_timeout
                }
            }
        }
        if (chain.any { it is IOException }) {
            return R.string.login_error_network
        }

        val message = throwable.message.orEmpty()
        return when {
            message.startsWith("HTTP 401") || message.startsWith("HTTP 403") ->
                R.string.login_error_invalid_credentials
            message.startsWith("HTTP 404") ->
                R.string.login_error_server_not_found
            message.startsWith("HTTP 5") ->
                R.string.login_error_server_error
            throwable is IllegalArgumentException ->
                mapServerUrlError(_uiState.value.serverUrl, throwable)
            else -> R.string.login_error_generic
        }
    }
}
