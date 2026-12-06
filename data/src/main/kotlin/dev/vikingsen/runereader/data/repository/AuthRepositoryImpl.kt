package dev.vikingsen.runereader.data.repository

import android.content.Context
import dev.vikingsen.runereader.core.database.RuneReaderDatabase
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.network.AuthEvent
import dev.vikingsen.runereader.core.network.AuthEventBus
import dev.vikingsen.runereader.core.network.KavitaRemoteDataSource
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.core.preferences.SecureTokens
import dev.vikingsen.runereader.core.preferences.TokenStorage
import dev.vikingsen.runereader.data.offline.AndroidAppStorageProvider
import dev.vikingsen.runereader.data.offline.AppStorageProvider
import dev.vikingsen.runereader.data.offline.OfflineStorageHelper
import dev.vikingsen.runereader.data.sync.ProgressSyncEngine
import dev.vikingsen.runereader.domain.repository.AuthRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AuthRepositoryImpl(
    private val context: Context,
    private val remoteDataSource: KavitaRemoteDataSource,
    private val preferencesManager: PreferencesManager,
    private val tokenStorage: TokenStorage,
    private val authEventBus: AuthEventBus,
    private val database: RuneReaderDatabase,
    private val progressSyncEngine: ProgressSyncEngine,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val storageProvider: AppStorageProvider = AndroidAppStorageProvider(context),
    private val onClearKavitaDownloads: suspend () -> Unit = {},
) : AuthRepository {

    private val _authState = MutableStateFlow<AuthState>(AuthState.Loading)
    override val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _sessionExpiredEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    override val sessionExpiredEvents: Flow<Unit> = _sessionExpiredEvents.asSharedFlow()

    init {
        scope.launch {
            initializeAuthState()
        }
        scope.launch {
            authEventBus.events.collect { event ->
                if (event is AuthEvent.SessionExpired) {
                    val current = _authState.value
                    if (current is AuthState.Authenticated) {
                        _authState.value = current.copy(sessionExpired = true)
                    }
                    _sessionExpiredEvents.emit(Unit)
                }
            }
        }
    }

    suspend fun refreshAuthState() {
        initializeAuthState()
    }

    private suspend fun initializeAuthState() {
        val prefs = preferencesManager.getPreferences()
        val tokens = tokenStorage.getTokens()
        _authState.value = when {
            prefs.isLocalOnlyMode -> AuthState.LocalOnly
            !prefs.serverUrl.isNullOrBlank() && !prefs.username.isNullOrBlank() -> {
                val hasAccessToken = !tokens.accessToken.isNullOrBlank()
                val hasPreservedApiKey = !tokens.apiKey.isNullOrBlank()
                when {
                    hasAccessToken -> AuthState.Authenticated(
                        serverUrl = prefs.serverUrl!!,
                        username = prefs.username!!,
                        sessionExpired = false,
                    )
                    hasPreservedApiKey -> AuthState.Authenticated(
                        serverUrl = prefs.serverUrl!!,
                        username = prefs.username!!,
                        sessionExpired = true,
                    )
                    else -> AuthState.Unauthenticated
                }
            }
            else -> AuthState.Unauthenticated
        }
    }

    override suspend fun login(
        serverUrl: String,
        username: String,
        password: String,
    ): Result<Unit> {
        val cleanUrl = serverUrl.trim().trimEnd('/')
        return try {
            val userDto = remoteDataSource.login(
                baseUrl = cleanUrl,
                username = username,
                password = password,
            )
            val effectiveUrl = userDto.resolvedBaseUrl
                ?.trim()
                ?.trimEnd('/')
                ?.takeIf { it.isNotBlank() }
                ?: cleanUrl

            val previousPrefs = preferencesManager.getPreferences()
            val prevServerUrl = previousPrefs.serverUrl?.trim()?.trimEnd('/')
            val prevUsername = previousPrefs.username

            val hadPreviousUser = !prevServerUrl.isNullOrBlank() && !prevUsername.isNullOrBlank()
            val isSameUser = hadPreviousUser &&
                prevServerUrl.equals(effectiveUrl, ignoreCase = true) &&
                prevUsername.equals(userDto.username, ignoreCase = true)

            if (hadPreviousUser && !isSameUser) {
                runCatching { onClearKavitaDownloads() }
                database.clearKavitaUserData()
                runCatching {
                    storageProvider.fileSystem.deleteRecursively(
                        storageProvider.filesDir / OfflineStorageHelper.OFFLINE_PAGES_DIR,
                    )
                }
                preferencesManager.updatePreferences { it.copy(selectedLibraryId = null) }
            }

            tokenStorage.saveTokens(
                SecureTokens(
                    accessToken = userDto.token,
                    refreshToken = userDto.refreshToken,
                    apiKey = userDto.apiKey,
                ),
            )
            preferencesManager.setSessionMetadata(
                serverUrl = effectiveUrl,
                username = userDto.username,
                isLocalOnly = false,
            )
            _authState.value = AuthState.Authenticated(
                serverUrl = effectiveUrl,
                username = userDto.username,
                sessionExpired = false,
            )

            if (isSameUser) {
                runCatching { progressSyncEngine.flushDirtyProgress() }
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override suspend fun enterLocalOnlyMode() {
        val prefs = preferencesManager.getPreferences()
        preferencesManager.updatePreferences {
            it.copy(isLocalOnlyMode = true)
        }
        if (prefs.serverUrl == null) {
            tokenStorage.clearAuthTokens()
        }
        _authState.value = AuthState.LocalOnly
    }

    override suspend fun logout(clearLocalServerSessionOnly: Boolean) {
        tokenStorage.clearAll()
        if (clearLocalServerSessionOnly) {
            preferencesManager.updatePreferences {
                it.copy(isLocalOnlyMode = false)
            }
        } else {
            runCatching { onClearKavitaDownloads() }
            database.clearKavitaUserData()
            runCatching {
                storageProvider.fileSystem.deleteRecursively(
                    storageProvider.filesDir / OfflineStorageHelper.OFFLINE_PAGES_DIR,
                )
            }
            preferencesManager.updatePreferences {
                it.copy(
                    serverUrl = null,
                    username = null,
                    isLocalOnlyMode = false,
                    selectedLibraryId = null,
                )
            }
        }
        _authState.value = AuthState.Unauthenticated
    }
}
