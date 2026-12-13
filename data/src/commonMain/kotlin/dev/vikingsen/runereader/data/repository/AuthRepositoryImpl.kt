package dev.vikingsen.runereader.data.repository

import dev.vikingsen.runereader.core.database.RuneReaderDatabase
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID
import dev.vikingsen.runereader.core.model.ServerProfile
import dev.vikingsen.runereader.core.model.defaultServerProfileName
import dev.vikingsen.runereader.core.network.AuthEvent
import dev.vikingsen.runereader.core.network.AuthEventBus
import dev.vikingsen.runereader.core.network.KavitaRemoteDataSource
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.core.preferences.SecureTokens
import dev.vikingsen.runereader.core.preferences.TokenStorage
import dev.vikingsen.runereader.data.offline.AppStorageProvider
import dev.vikingsen.runereader.data.offline.OfflineStorageHelper
import dev.vikingsen.runereader.data.sync.ProgressSyncEngine
import dev.vikingsen.runereader.domain.repository.AuthRepository
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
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
    private val remoteDataSource: KavitaRemoteDataSource,
    private val preferencesManager: PreferencesManager,
    private val tokenStorage: TokenStorage,
    private val authEventBus: AuthEventBus,
    private val database: RuneReaderDatabase,
    private val progressSyncEngine: ProgressSyncEngine,
    private val storageProvider: AppStorageProvider,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val onClearKavitaDownloads: suspend (serverId: String?) -> Unit = {},
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : AuthRepository {

    private val _authState = MutableStateFlow<AuthState>(AuthState.Loading)
    override val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _sessionExpiredEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    override val sessionExpiredEvents: Flow<String> = _sessionExpiredEvents.asSharedFlow()

    init {
        scope.launch {
            initializeAuthState()
        }
        scope.launch {
            authEventBus.events.collect { event ->
                if (event is AuthEvent.SessionExpired) {
                    val current = _authState.value
                    if (current is AuthState.Authenticated && current.profileFor(event.serverId) != null) {
                        _authState.value = current.copy(
                            expiredServerIds = current.expiredServerIds + event.serverId,
                        )
                    }
                    _sessionExpiredEvents.emit(event.serverId)
                }
            }
        }
    }

    suspend fun refreshAuthState() {
        initializeAuthState()
    }

    private suspend fun initializeAuthState() {
        var prefs = preferencesManager.getPreferences()
        // One-time legacy migration from single-server preferences + flat offline_pages/<chapterId>
        if (prefs.serverProfiles.isEmpty() && !prefs.serverUrl.isNullOrBlank() && !prefs.username.isNullOrBlank()) {
            val migratedProfile = ServerProfile(
                id = DEFAULT_LEGACY_SERVER_ID,
                name = defaultServerProfileName(prefs.serverUrl!!),
                serverUrl = prefs.serverUrl!!.trim().trimEnd('/'),
                username = prefs.username!!,
                selectedLibraryId = prefs.selectedLibraryId,
                createdAtEpochMs = clock(),
            )
            preferencesManager.updatePreferences { current ->
                current.copy(
                    serverProfiles = listOf(migratedProfile),
                    activeServerId = DEFAULT_LEGACY_SERVER_ID,
                    serverUrl = null,
                    username = null,
                    selectedLibraryId = null,
                )
            }
            migrateLegacyOfflinePagesDir()
            prefs = preferencesManager.getPreferences()
        }

        val tokensByServer = tokenStorage.getAllTokens()
        _authState.value = buildAuthState(prefs.serverProfiles, prefs.activeServerId, prefs.isLocalOnlyMode, tokensByServer)
    }

    private fun buildAuthState(
        profiles: List<ServerProfile>,
        activeServerId: String?,
        isLocalOnlyMode: Boolean,
        tokensByServer: Map<String, SecureTokens>,
    ): AuthState {
        if (isLocalOnlyMode) return AuthState.LocalOnly
        if (profiles.isEmpty()) return AuthState.Unauthenticated

        // Keep profiles that have either an active accessToken or a preserved apiKey (session expired)
        val validProfiles = profiles.filter { profile ->
            val tokens = tokensByServer[profile.id]
            !tokens?.accessToken.isNullOrBlank() || !tokens?.apiKey.isNullOrBlank()
        }
        if (validProfiles.isEmpty()) return AuthState.Unauthenticated

        val expiredIds = validProfiles
            .filter { profile -> tokensByServer[profile.id]?.accessToken.isNullOrBlank() }
            .map { it.id }
            .toSet()

        val resolvedActiveId = validProfiles.firstOrNull { it.id == activeServerId }?.id
            ?: validProfiles.first().id

        return AuthState.Authenticated(
            profiles = validProfiles,
            activeServerId = resolvedActiveId,
            expiredServerIds = expiredIds,
        )
    }

    private fun migrateLegacyOfflinePagesDir() {
        runCatching {
            val fs = storageProvider.fileSystem
            val root = storageProvider.filesDir / OfflineStorageHelper.OFFLINE_PAGES_DIR
            if (!fs.exists(root)) return
            val targetRoot = root / DEFAULT_LEGACY_SERVER_ID
            val children = fs.list(root)
            for (child in children) {
                // Legacy chapter directories were named with integer chapter IDs
                if (child.name.toIntOrNull() != null) {
                    fs.createDirectories(targetRoot)
                    val dest = targetRoot / child.name
                    if (!fs.exists(dest)) {
                        fs.atomicMove(child, dest)
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalUuidApi::class)
    override suspend fun login(
        serverUrl: String,
        username: String,
        password: String,
        displayName: String?,
        kosyncEnabled: Boolean,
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

            val prefs = preferencesManager.getPreferences()
            val existingProfile = prefs.serverProfiles.firstOrNull { profile ->
                profile.serverUrl.trim().trimEnd('/').equals(effectiveUrl, ignoreCase = true) &&
                    profile.username.equals(userDto.username, ignoreCase = true)
            }

            val profileId = existingProfile?.id ?: Uuid.random().toString()
            val resolvedName = displayName?.trim()?.takeIf { it.isNotEmpty() }
                ?: existingProfile?.name
                ?: defaultServerProfileName(effectiveUrl)

            val updatedProfile = existingProfile?.copy(
                name = resolvedName,
                serverUrl = effectiveUrl,
                username = userDto.username,
                kosyncEnabled = kosyncEnabled,
            ) ?: ServerProfile(
                id = profileId,
                name = resolvedName,
                serverUrl = effectiveUrl,
                username = userDto.username,
                selectedLibraryId = null,
                createdAtEpochMs = clock(),
                kosyncEnabled = kosyncEnabled,
            )

            tokenStorage.saveTokens(
                profileId,
                SecureTokens(
                    accessToken = userDto.token,
                    refreshToken = userDto.refreshToken,
                    apiKey = userDto.apiKey,
                ),
            )

            val updatedProfiles = if (existingProfile != null) {
                prefs.serverProfiles.map { if (it.id == profileId) updatedProfile else it }
            } else {
                prefs.serverProfiles + updatedProfile
            }

            preferencesManager.updatePreferences { current ->
                current.copy(
                    serverProfiles = updatedProfiles,
                    activeServerId = profileId,
                    isLocalOnlyMode = false,
                    serverUrl = null,
                    username = null,
                    selectedLibraryId = null,
                )
            }

            val tokensByServer = tokenStorage.getAllTokens()
            _authState.value = buildAuthState(
                profiles = updatedProfiles,
                activeServerId = profileId,
                isLocalOnlyMode = false,
                tokensByServer = tokensByServer,
            )

            if (existingProfile != null) {
                runCatching { progressSyncEngine.flushDirtyProgress(profileId) }
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override suspend fun switchActiveServer(serverId: String) {
        val prefs = preferencesManager.getPreferences()
        if (prefs.serverProfiles.none { it.id == serverId }) return
        preferencesManager.updatePreferences { current ->
            current.copy(
                activeServerId = serverId,
                isLocalOnlyMode = false,
            )
        }
        val tokensByServer = tokenStorage.getAllTokens()
        _authState.value = buildAuthState(
            profiles = prefs.serverProfiles,
            activeServerId = serverId,
            isLocalOnlyMode = false,
            tokensByServer = tokensByServer,
        )
    }

    override suspend fun renameServerProfile(serverId: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        val prefs = preferencesManager.getPreferences()
        val updatedProfiles = prefs.serverProfiles.map { profile ->
            if (profile.id == serverId) profile.copy(name = trimmed) else profile
        }
        preferencesManager.updatePreferences { current ->
            current.copy(serverProfiles = updatedProfiles)
        }
        val tokensByServer = tokenStorage.getAllTokens()
        _authState.value = buildAuthState(
            profiles = updatedProfiles,
            activeServerId = prefs.activeServerId,
            isLocalOnlyMode = prefs.isLocalOnlyMode,
            tokensByServer = tokensByServer,
        )
    }

    override suspend fun updateServerProfile(
        serverId: String,
        name: String,
        kosyncEnabled: Boolean,
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val prefs = preferencesManager.getPreferences()
        val updatedProfiles = prefs.serverProfiles.map { profile ->
            if (profile.id == serverId) {
                profile.copy(name = trimmed, kosyncEnabled = kosyncEnabled)
            } else {
                profile
            }
        }
        preferencesManager.updatePreferences { current ->
            current.copy(serverProfiles = updatedProfiles)
        }
        val tokensByServer = tokenStorage.getAllTokens()
        _authState.value = buildAuthState(
            profiles = updatedProfiles,
            activeServerId = prefs.activeServerId,
            isLocalOnlyMode = prefs.isLocalOnlyMode,
            tokensByServer = tokensByServer,
        )
    }

    override suspend fun removeServerProfile(serverId: String) {
        runCatching { onClearKavitaDownloads(serverId) }
        database.clearServerData(serverId)
        runCatching {
            storageProvider.fileSystem.deleteRecursively(
                storageProvider.filesDir / OfflineStorageHelper.OFFLINE_PAGES_DIR / serverId,
            )
        }
        tokenStorage.removeServerTokens(serverId)

        val prefs = preferencesManager.getPreferences()
        val remainingProfiles = prefs.serverProfiles.filterNot { it.id == serverId }
        val nextActiveId = when {
            prefs.activeServerId != serverId -> prefs.activeServerId
            else -> remainingProfiles.firstOrNull()?.id
        }
        val nextHomeFilter = if (prefs.homeServerFilterId == serverId) null else prefs.homeServerFilterId

        preferencesManager.updatePreferences { current ->
            current.copy(
                serverProfiles = remainingProfiles,
                activeServerId = nextActiveId,
                homeServerFilterId = nextHomeFilter,
                isLocalOnlyMode = if (remainingProfiles.isEmpty()) false else current.isLocalOnlyMode,
            )
        }

        val tokensByServer = tokenStorage.getAllTokens()
        _authState.value = buildAuthState(
            profiles = remainingProfiles,
            activeServerId = nextActiveId,
            isLocalOnlyMode = if (remainingProfiles.isEmpty()) false else prefs.isLocalOnlyMode,
            tokensByServer = tokensByServer,
        )
    }

    override suspend fun enterLocalOnlyMode() {
        preferencesManager.updatePreferences {
            it.copy(isLocalOnlyMode = true)
        }
        _authState.value = AuthState.LocalOnly
    }

    override suspend fun logout(clearLocalServerSessionOnly: Boolean) {
        if (clearLocalServerSessionOnly) {
            tokenStorage.clearAll()
            preferencesManager.updatePreferences {
                it.copy(isLocalOnlyMode = false)
            }
            _authState.value = AuthState.Unauthenticated
            return
        }
        val prefs = preferencesManager.getPreferences()
        val activeId = prefs.activeServerProfile?.id
        if (activeId != null && prefs.serverProfiles.size > 1) {
            removeServerProfile(activeId)
        } else {
            tokenStorage.clearAll()
            runCatching { onClearKavitaDownloads(null) }
            database.clearKavitaUserData()
            runCatching {
                storageProvider.fileSystem.deleteRecursively(
                    storageProvider.filesDir / OfflineStorageHelper.OFFLINE_PAGES_DIR,
                )
            }
            preferencesManager.updatePreferences {
                it.copy(
                    serverProfiles = emptyList(),
                    activeServerId = null,
                    homeServerFilterId = null,
                    serverUrl = null,
                    username = null,
                    isLocalOnlyMode = false,
                    selectedLibraryId = null,
                )
            }
            _authState.value = AuthState.Unauthenticated
        }
    }
}
