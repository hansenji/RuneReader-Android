package dev.vikingsen.runereader.feature.settings.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.FitMode
import dev.vikingsen.runereader.core.model.KosyncConfig
import dev.vikingsen.runereader.core.model.KosyncDocumentMatchMode
import dev.vikingsen.runereader.core.model.KosyncServerType
import dev.vikingsen.runereader.core.model.OpdsCatalogProfile
import dev.vikingsen.runereader.core.model.OpdsServerType
import dev.vikingsen.runereader.core.model.PrefetchScope
import dev.vikingsen.runereader.core.model.ReaderBackground
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.model.ReaderScreenTimeout
import dev.vikingsen.runereader.core.model.ServerProfile
import dev.vikingsen.runereader.domain.repository.AuthRepository
import dev.vikingsen.runereader.domain.repository.KosyncRepository
import dev.vikingsen.runereader.domain.repository.OfflineRepository
import dev.vikingsen.runereader.domain.repository.OpdsRepository
import dev.vikingsen.runereader.domain.repository.ReaderRepository
import dev.vikingsen.runereader.domain.repository.SettingsRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val authRepository: AuthRepository,
    private val settingsRepository: SettingsRepository,
    private val offlineRepository: OfflineRepository,
    private val readerRepository: ReaderRepository,
    private val opdsRepository: OpdsRepository? = null,
    private val kosyncRepository: KosyncRepository? = null,
) : ViewModel() {

    private data class LocalUiState(
        val isSyncing: Boolean = false,
        val isClearingCache: Boolean = false,
        val disconnectTargetServerId: String? = null,
        val renameTargetProfile: ServerProfile? = null,
        val showOpdsCatalogDialog: Boolean = false,
        val editingOpdsCatalog: OpdsCatalogProfile? = null,
        val isSavingOpdsCatalog: Boolean = false,
        val opdsCatalogDialogError: String? = null,
        val removeTargetOpdsCatalog: OpdsCatalogProfile? = null,
        val showKosyncDialog: Boolean = false,
        val kosyncHasStoredPassword: Boolean = false,
        val isTestingKosync: Boolean = false,
        val isSavingKosync: Boolean = false,
        val kosyncDialogError: String? = null,
        val kosyncDialogInfo: String? = null,
        val statusMessage: SettingsStatusMessage? = null,
    )

    private val localUiState = MutableStateFlow(LocalUiState())

    private val _navigationEvents = Channel<SettingsNavigationEvent>(Channel.BUFFERED)
    val navigationEvents: Flow<SettingsNavigationEvent> = _navigationEvents.receiveAsFlow()

    val uiState: StateFlow<SettingsUiState> = combine(
        authRepository.authState,
        settingsRepository.observePreferences(),
        offlineRepository.observeStorageStats(),
        offlineRepository.observePinnedChapters(),
        localUiState,
    ) { authState, preferences, storageStats, pinnedChapters, local ->
        SettingsUiState(
            authState = authState,
            preferences = preferences,
            storageStats = storageStats,
            pinnedChapters = pinnedChapters,
            isSyncing = local.isSyncing,
            isClearingCache = local.isClearingCache,
            disconnectTargetServerId = local.disconnectTargetServerId,
            renameTargetProfile = local.renameTargetProfile,
            showOpdsCatalogDialog = local.showOpdsCatalogDialog,
            editingOpdsCatalog = local.editingOpdsCatalog,
            isSavingOpdsCatalog = local.isSavingOpdsCatalog,
            opdsCatalogDialogError = local.opdsCatalogDialogError,
            removeTargetOpdsCatalog = local.removeTargetOpdsCatalog,
            showKosyncDialog = local.showKosyncDialog,
            kosyncHasStoredPassword = local.kosyncHasStoredPassword,
            isTestingKosync = local.isTestingKosync,
            isSavingKosync = local.isSavingKosync,
            kosyncDialogError = local.kosyncDialogError,
            kosyncDialogInfo = local.kosyncDialogInfo,
            statusMessage = local.statusMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(),
    )

    fun onSyncProgressNow() {
        if (localUiState.value.isSyncing) return
        viewModelScope.launch {
            localUiState.update { it.copy(isSyncing = true) }
            val message = try {
                val result = readerRepository.flushDirtyProgress()
                result.fold(
                    onSuccess = { count ->
                        if (count > 0) {
                            SettingsStatusMessage.SyncSuccess(count)
                        } else {
                            SettingsStatusMessage.SyncUpToDate
                        }
                    },
                    onFailure = { SettingsStatusMessage.SyncFailed },
                )
            } finally {
                localUiState.update { it.copy(isSyncing = false) }
            }
            localUiState.update { it.copy(statusMessage = message) }
        }
    }

    fun onReauthenticateClick(serverId: String? = null) {
        _navigationEvents.trySend(
            SettingsNavigationEvent.OpenLogin(
                isReauth = true,
                reauthServerId = serverId,
                isAddingServer = false,
            ),
        )
    }

    fun onAddServerClick() {
        _navigationEvents.trySend(
            SettingsNavigationEvent.OpenLogin(
                isReauth = false,
                reauthServerId = null,
                isAddingServer = true,
            ),
        )
    }

    fun onSwitchServerClick() {
        onAddServerClick()
    }

    fun onConnectServerClick() {
        _navigationEvents.trySend(
            SettingsNavigationEvent.OpenLogin(
                isReauth = false,
                reauthServerId = null,
                isAddingServer = false,
            ),
        )
    }

    fun onSelectActiveServer(serverId: String) {
        viewModelScope.launch {
            authRepository.switchActiveServer(serverId)
        }
    }

    fun onRequestRenameServer(profile: ServerProfile) {
        localUiState.update { it.copy(renameTargetProfile = profile) }
    }

    fun onDismissRenameDialog() {
        localUiState.update { it.copy(renameTargetProfile = null) }
    }

    fun onConfirmRenameServer(serverId: String, newName: String) {
        viewModelScope.launch {
            localUiState.update { it.copy(renameTargetProfile = null) }
            authRepository.renameServerProfile(serverId, newName)
        }
    }

    fun onRequestDisconnect(serverId: String? = null) {
        val targetId = serverId ?: (authRepository.authState.value as? AuthState.Authenticated)?.activeServerId
        if (targetId != null) {
            localUiState.update { it.copy(disconnectTargetServerId = targetId) }
        }
    }

    fun onDismissDisconnectDialog() {
        localUiState.update { it.copy(disconnectTargetServerId = null) }
    }

    fun onConfirmDisconnect() {
        val targetId = localUiState.value.disconnectTargetServerId ?: return
        viewModelScope.launch {
            localUiState.update { it.copy(disconnectTargetServerId = null) }
            authRepository.removeServerProfile(targetId)
            localUiState.update { it.copy(statusMessage = SettingsStatusMessage.Disconnected) }
        }
    }

    fun onReaderModeSelected(mode: ReaderMode) {
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(defaultReaderMode = mode) }
        }
    }

    fun onFitModeSelected(fitMode: FitMode) {
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(defaultFitMode = fitMode) }
        }
    }

    fun onDoublePageModeSelected(mode: DoublePageMode) {
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(defaultDoublePageMode = mode) }
        }
    }

    fun onCoverOffsetChanged(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(coverOffsetEnabled = enabled) }
        }
    }

    fun onVolumeKeysChanged(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(volumeKeysEnabled = enabled) }
        }
    }

    fun onReaderBackgroundSelected(background: ReaderBackground) {
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(readerBackground = background) }
        }
    }

    fun onReaderScreenTimeoutSelected(timeout: ReaderScreenTimeout) {
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(readerScreenTimeout = timeout) }
        }
    }

    fun onShowPageCounterChanged(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(showPageCounterWhenHudHidden = enabled) }
        }
    }

    fun onPrefetchScopeSelected(scope: PrefetchScope) {
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(prefetchScope = scope) }
        }
    }

    fun onPrefetchWifiOnlyChanged(wifiOnly: Boolean) {
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(prefetchWifiOnly = wifiOnly) }
        }
    }

    fun onDownloadsWifiOnlyChanged(wifiOnly: Boolean) {
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(downloadsWifiOnly = wifiOnly) }
            offlineRepository.reschedulePendingDownloads()
        }
    }

    fun onPrefetchCacheLimitSelected(limitMb: Int) {
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(prefetchCacheLimitMb = limitMb) }
            offlineRepository.evictUnpinnedToLimit()
        }
    }

    fun onClearPrefetchCache() {
        if (localUiState.value.isClearingCache) return
        viewModelScope.launch {
            localUiState.update { it.copy(isClearingCache = true) }
            try {
                offlineRepository.clearUnpinnedPrefetchCache()
            } finally {
                localUiState.update {
                    it.copy(
                        isClearingCache = false,
                        statusMessage = SettingsStatusMessage.PrefetchCacheCleared,
                    )
                }
            }
        }
    }

    fun onRemovePinnedChapter(serverId: String, chapterId: Int) {
        viewModelScope.launch {
            offlineRepository.removeChapterDownload(serverId, chapterId)
            localUiState.update { it.copy(statusMessage = SettingsStatusMessage.PinnedDownloadRemoved) }
        }
    }

    fun onCancelChapterDownload(serverId: String, chapterId: Int) {
        viewModelScope.launch {
            offlineRepository.cancelDownload(serverId, chapterId)
            localUiState.update { it.copy(statusMessage = SettingsStatusMessage.DownloadCancelled) }
        }
    }

    fun onStatusMessageConsumed() {
        localUiState.update { it.copy(statusMessage = null) }
    }

    fun onOpenAddOpdsCatalog(editing: OpdsCatalogProfile? = null) {
        localUiState.update {
            it.copy(
                showOpdsCatalogDialog = true,
                editingOpdsCatalog = editing,
                opdsCatalogDialogError = null,
            )
        }
    }

    fun onDismissOpdsCatalogDialog() {
        localUiState.update {
            it.copy(
                showOpdsCatalogDialog = false,
                editingOpdsCatalog = null,
                opdsCatalogDialogError = null,
            )
        }
    }

    fun onSaveOpdsCatalog(
        name: String,
        catalogUrl: String,
        username: String,
        password: String,
        serverType: OpdsServerType = OpdsServerType.GENERIC,
        kosyncEnabled: Boolean = false,
    ) {
        val repo = opdsRepository ?: return
        if (localUiState.value.isSavingOpdsCatalog) return
        val editingId = localUiState.value.editingOpdsCatalog?.id
        viewModelScope.launch {
            localUiState.update { it.copy(isSavingOpdsCatalog = true, opdsCatalogDialogError = null) }
            repo.addOrUpdateCatalog(
                name = name,
                catalogUrl = catalogUrl,
                username = username.trim().ifBlank { null },
                password = password.ifEmpty { null },
                editingCatalogId = editingId,
                serverType = serverType,
                kosyncEnabled = kosyncEnabled && serverType != OpdsServerType.GENERIC,
            ).fold(
                onSuccess = {
                    localUiState.update {
                        it.copy(
                            isSavingOpdsCatalog = false,
                            showOpdsCatalogDialog = false,
                            editingOpdsCatalog = null,
                            opdsCatalogDialogError = null,
                        )
                    }
                },
                onFailure = { error ->
                    localUiState.update {
                        it.copy(
                            isSavingOpdsCatalog = false,
                            opdsCatalogDialogError = error.message ?: "Could not connect to OPDS catalog",
                        )
                    }
                },
            )
        }
    }

    fun onRequestRemoveOpdsCatalog(catalog: OpdsCatalogProfile) {
        localUiState.update { it.copy(removeTargetOpdsCatalog = catalog) }
    }

    fun onDismissRemoveOpdsCatalogDialog() {
        localUiState.update { it.copy(removeTargetOpdsCatalog = null) }
    }

    fun onConfirmRemoveOpdsCatalog() {
        val target = localUiState.value.removeTargetOpdsCatalog ?: return
        val repo = opdsRepository ?: return
        localUiState.update { it.copy(removeTargetOpdsCatalog = null) }
        viewModelScope.launch {
            repo.removeCatalog(target.id)
        }
    }

    fun onToggleKosyncEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updatePreferences { prefs ->
                prefs.copy(kosyncConfig = prefs.kosyncConfig.copy(enabled = enabled))
            }
        }
    }

    fun onOpenKosyncDialog() {
        viewModelScope.launch {
            val hasPassword = kosyncRepository?.hasStoredPassword() == true
            localUiState.update {
                it.copy(
                    showKosyncDialog = true,
                    kosyncHasStoredPassword = hasPassword,
                    kosyncDialogError = null,
                    kosyncDialogInfo = null,
                )
            }
        }
    }

    fun onDismissKosyncDialog() {
        localUiState.update {
            it.copy(
                showKosyncDialog = false,
                isTestingKosync = false,
                isSavingKosync = false,
                kosyncDialogError = null,
                kosyncDialogInfo = null,
            )
        }
    }

    fun onTestKosyncConnection(
        serverType: KosyncServerType,
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String,
        matchMode: KosyncDocumentMatchMode,
    ) {
        val repo = kosyncRepository ?: return
        if (localUiState.value.isTestingKosync || localUiState.value.isSavingKosync) return
        val existing = uiState.value.preferences.kosyncConfig
        val candidate = KosyncConfig(
            enabled = true,
            serverType = serverType,
            serverUrl = serverUrl,
            username = username,
            deviceName = deviceName,
            deviceId = existing.deviceId,
            matchMode = matchMode,
        )
        viewModelScope.launch {
            localUiState.update {
                it.copy(isTestingKosync = true, kosyncDialogError = null, kosyncDialogInfo = null)
            }
            repo.testConnection(
                config = candidate,
                passwordOverride = password.ifEmpty { null },
            ).fold(
                onSuccess = {
                    localUiState.update {
                        it.copy(
                            isTestingKosync = false,
                            kosyncDialogInfo = "Connection verified",
                            kosyncDialogError = null,
                        )
                    }
                },
                onFailure = { error ->
                    localUiState.update {
                        it.copy(
                            isTestingKosync = false,
                            kosyncDialogError = error.message ?: "Could not connect to KOSync server",
                            kosyncDialogInfo = null,
                        )
                    }
                },
            )
        }
    }

    fun onRegisterKosyncAccount(
        serverType: KosyncServerType,
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String,
        matchMode: KosyncDocumentMatchMode,
    ) {
        val repo = kosyncRepository ?: return
        if (localUiState.value.isTestingKosync || localUiState.value.isSavingKosync) return
        val existing = uiState.value.preferences.kosyncConfig
        val candidate = KosyncConfig(
            enabled = true,
            serverType = serverType,
            serverUrl = serverUrl,
            username = username,
            deviceName = deviceName,
            deviceId = existing.deviceId,
            matchMode = matchMode,
        )
        viewModelScope.launch {
            localUiState.update {
                it.copy(isTestingKosync = true, kosyncDialogError = null, kosyncDialogInfo = null)
            }
            repo.registerAccount(candidate, password).fold(
                onSuccess = {
                    localUiState.update {
                        it.copy(
                            isTestingKosync = false,
                            kosyncDialogInfo = "Account registered",
                            kosyncDialogError = null,
                        )
                    }
                },
                onFailure = { error ->
                    localUiState.update {
                        it.copy(
                            isTestingKosync = false,
                            kosyncDialogError = error.message ?: "Could not register KOSync account",
                            kosyncDialogInfo = null,
                        )
                    }
                },
            )
        }
    }

    fun onSaveKosyncConfig(
        serverType: KosyncServerType,
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String,
        matchMode: KosyncDocumentMatchMode,
    ) {
        val repo = kosyncRepository ?: return
        if (localUiState.value.isSavingKosync) return
        val existing = uiState.value.preferences.kosyncConfig
        val config = KosyncConfig(
            enabled = true,
            serverType = serverType,
            serverUrl = serverUrl,
            username = username,
            deviceName = deviceName,
            deviceId = existing.deviceId,
            matchMode = matchMode,
        )
        viewModelScope.launch {
            localUiState.update { it.copy(isSavingKosync = true, kosyncDialogError = null) }
            repo.saveConfig(
                config = config,
                password = password.ifEmpty { null },
            )
            localUiState.update {
                it.copy(
                    isSavingKosync = false,
                    showKosyncDialog = false,
                    kosyncDialogError = null,
                    kosyncDialogInfo = null,
                    statusMessage = SettingsStatusMessage.KosyncSaved,
                )
            }
        }
    }

    fun onClearKosyncConfig() {
        val repo = kosyncRepository ?: return
        viewModelScope.launch {
            repo.saveConfig(
                config = KosyncConfig(),
                password = null,
                clearPassword = true,
            )
            localUiState.update {
                it.copy(
                    kosyncHasStoredPassword = false,
                    statusMessage = SettingsStatusMessage.KosyncCleared,
                )
            }
        }
    }

    companion object {
        val PREFETCH_CACHE_LIMIT_OPTIONS_MB = listOf(256, 512, 1024, 2048)
    }
}
