package dev.vikingsen.runereader.feature.settings.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.DictionaryCatalogEntry
import dev.vikingsen.runereader.core.model.DictionaryDownloadProgress
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.FitMode
import dev.vikingsen.runereader.core.model.GuidedViewMode
import dev.vikingsen.runereader.core.model.InstalledDictionary
import dev.vikingsen.runereader.core.model.OpdsCatalogProfile
import dev.vikingsen.runereader.core.model.OpdsServerType
import dev.vikingsen.runereader.core.model.PrefetchScope
import dev.vikingsen.runereader.core.model.ReaderBackground
import dev.vikingsen.runereader.core.model.ReaderColorFilter
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.model.ReaderScreenTimeout
import dev.vikingsen.runereader.core.model.ServerProfile
import dev.vikingsen.runereader.core.model.SourceDownloadItem
import dev.vikingsen.runereader.core.model.SourceDownloadKind
import dev.vikingsen.runereader.core.model.TapZoneLayout
import dev.vikingsen.runereader.domain.repository.AuthRepository
import dev.vikingsen.runereader.domain.repository.DictionaryRepository
import dev.vikingsen.runereader.domain.repository.OfflineRepository
import dev.vikingsen.runereader.domain.repository.OpdsRepository
import dev.vikingsen.runereader.domain.repository.ReaderRepository
import dev.vikingsen.runereader.domain.repository.SettingsRepository
import dev.vikingsen.runereader.domain.repository.SourceRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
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
    private val sourceRepository: SourceRepository? = null,
    private val dictionaryRepository: DictionaryRepository? = null,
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
        val dictionaryDownloadErrors: Map<String, String> = emptyMap(),
        val showDictionaryCatalogDialog: Boolean = false,
        val removeTargetDictionary: InstalledDictionary? = null,
        val statusMessage: SettingsStatusMessage? = null,
    )

    private val localUiState = MutableStateFlow(LocalUiState())

    private val _navigationEvents = Channel<SettingsNavigationEvent>(Channel.BUFFERED)
    val navigationEvents: Flow<SettingsNavigationEvent> = _navigationEvents.receiveAsFlow()

    private val activeOpdsDownloadsFlow: Flow<List<SourceDownloadItem>> = sourceRepository?.observeDownloads()
        ?.map { downloads ->
            downloads.filter { item ->
                item.kind == SourceDownloadKind.OPDS_ACQUISITION &&
                    (item.status == DownloadStatus.QUEUED ||
                        item.status == DownloadStatus.DOWNLOADING ||
                        item.status == DownloadStatus.FAILED)
            }
        }
        ?: flowOf(emptyList())

    private val installedDictionariesFlow: Flow<List<InstalledDictionary>> =
        dictionaryRepository?.observeInstalledDictionaries() ?: flowOf(emptyList())

    private val dictionaryDownloadProgressFlow: Flow<Map<String, DictionaryDownloadProgress>> =
        dictionaryRepository?.observeDownloadProgress() ?: flowOf(emptyMap())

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
            dictionaryCatalog = dictionaryRepository?.getCatalogEntries().orEmpty(),
            dictionaryDownloadErrors = local.dictionaryDownloadErrors,
            showDictionaryCatalogDialog = local.showDictionaryCatalogDialog,
            removeTargetDictionary = local.removeTargetDictionary,
            isSyncing = local.isSyncing,
            isClearingCache = local.isClearingCache,
            disconnectTargetServerId = local.disconnectTargetServerId,
            renameTargetProfile = local.renameTargetProfile,
            showOpdsCatalogDialog = local.showOpdsCatalogDialog,
            editingOpdsCatalog = local.editingOpdsCatalog,
            isSavingOpdsCatalog = local.isSavingOpdsCatalog,
            opdsCatalogDialogError = local.opdsCatalogDialogError,
            removeTargetOpdsCatalog = local.removeTargetOpdsCatalog,
            statusMessage = local.statusMessage,
        )
    }.combine(activeOpdsDownloadsFlow) { state, opdsDownloads ->
        state.copy(activeOpdsDownloads = opdsDownloads)
    }.combine(installedDictionariesFlow) { state, dictionaries ->
        state.copy(installedDictionaries = dictionaries)
    }.combine(dictionaryDownloadProgressFlow) { state, progress ->
        state.copy(dictionaryDownloadProgress = progress)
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

    fun onConfirmEditKavitaServer(serverId: String, newName: String, kosyncEnabled: Boolean) {
        viewModelScope.launch {
            localUiState.update { it.copy(renameTargetProfile = null) }
            authRepository.updateServerProfile(serverId, newName, kosyncEnabled)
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

    fun onGuidedViewModeSelected(mode: GuidedViewMode) {
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(defaultGuidedViewMode = mode) }
        }
    }

    fun onGuidedSpotlightChanged(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(guidedSpotlight = enabled) }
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

    fun onAutoCropMarginsChanged(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(autoCropMargins = enabled) }
        }
    }

    fun onCustomBrightnessEnabledChanged(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(customBrightnessEnabled = enabled) }
        }
    }

    fun onCustomBrightnessChanged(brightness: Float) {
        val clamped = brightness.coerceIn(-0.75f, 1.0f)
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(customBrightness = clamped) }
        }
    }

    fun onReaderColorFilterSelected(filter: ReaderColorFilter) {
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(readerColorFilter = filter) }
        }
    }

    fun onReaderContrastChanged(contrast: Float) {
        val clamped = (kotlin.math.round(contrast * 20f) / 20f).coerceIn(0.5f, 2.0f)
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(readerContrast = clamped) }
        }
    }

    fun onTapZoneLayoutSelected(layout: TapZoneLayout) {
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(tapZoneLayout = layout) }
        }
    }

    fun onInvertTapZonesChanged(invert: Boolean) {
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(invertTapZones = invert) }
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

    fun onSetShowDictionaryCatalogDialog(visible: Boolean) {
        localUiState.update { it.copy(showDictionaryCatalogDialog = visible, dictionaryDownloadErrors = emptyMap()) }
    }

    fun onDownloadDictionary(entry: DictionaryCatalogEntry) {
        val repo = dictionaryRepository ?: return
        localUiState.update { it.copy(dictionaryDownloadErrors = it.dictionaryDownloadErrors - entry.id) }
        viewModelScope.launch {
            val result = repo.downloadDictionary(entry)
            result.fold(
                onSuccess = { installed ->
                    localUiState.update {
                        it.copy(statusMessage = SettingsStatusMessage.DictionaryInstalled(installed.name))
                    }
                },
                onFailure = { err ->
                    val reason = err.message ?: "Download failed"
                    localUiState.update {
                        // The open catalog dialog covers the snackbar, so show the error in the dialog itself.
                        if (it.showDictionaryCatalogDialog) {
                            it.copy(dictionaryDownloadErrors = it.dictionaryDownloadErrors + (entry.id to reason))
                        } else {
                            it.copy(statusMessage = SettingsStatusMessage.DictionaryInstallFailed(reason))
                        }
                    }
                },
            )
        }
    }

    fun onCancelDictionaryDownload(catalogId: String) {
        dictionaryRepository?.cancelDownload(catalogId)
        localUiState.update { it.copy(statusMessage = SettingsStatusMessage.DownloadCancelled) }
    }

    fun onImportDictionaryArchive(uri: String) {
        val repo = dictionaryRepository ?: return
        viewModelScope.launch {
            val result = repo.importDictionaryArchive(uri)
            result.fold(
                onSuccess = { installed ->
                    localUiState.update {
                        it.copy(statusMessage = SettingsStatusMessage.DictionaryInstalled(installed.name))
                    }
                },
                onFailure = { err ->
                    localUiState.update {
                        it.copy(
                            statusMessage = SettingsStatusMessage.DictionaryInstallFailed(
                                err.message ?: "Invalid StarDict archive",
                            ),
                        )
                    }
                },
            )
        }
    }

    fun onSetDictionaryEnabled(id: String, enabled: Boolean) {
        val repo = dictionaryRepository ?: return
        viewModelScope.launch {
            repo.setDictionaryEnabled(id, enabled)
        }
    }

    fun onRequestDeleteDictionary(dictionary: InstalledDictionary) {
        localUiState.update { it.copy(removeTargetDictionary = dictionary) }
    }

    fun onDismissDeleteDictionaryDialog() {
        localUiState.update { it.copy(removeTargetDictionary = null) }
    }

    fun onConfirmDeleteDictionary() {
        val target = localUiState.value.removeTargetDictionary ?: return
        val repo = dictionaryRepository ?: return
        localUiState.update { it.copy(removeTargetDictionary = null) }
        viewModelScope.launch {
            repo.deleteDictionary(target.id)
            localUiState.update { it.copy(statusMessage = SettingsStatusMessage.DictionaryRemoved) }
        }
    }

    fun onDictionaryOnlineFallbackChanged(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(dictionaryOnlineFallbackEnabled = enabled) }
        }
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
        kosyncUrlOverride: String? = null,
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
                kosyncUrlOverride = kosyncUrlOverride?.trim()?.ifBlank { null },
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

    fun onCancelOpdsDownload(taskId: String) {
        viewModelScope.launch {
            sourceRepository?.cancelOpdsDownload(taskId)
            localUiState.update { it.copy(statusMessage = SettingsStatusMessage.DownloadCancelled) }
        }
    }

    fun onDismissOpdsDownload(taskId: String) {
        viewModelScope.launch {
            sourceRepository?.dismissOpdsDownload(taskId)
        }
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

    companion object {
        val PREFETCH_CACHE_LIMIT_OPTIONS_MB = listOf(256, 512, 1024, 2048)
    }
}
