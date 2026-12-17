package dev.vikingsen.runereader.feature.settings.impl

import androidx.compose.runtime.Immutable
import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.DictionaryCatalogEntry
import dev.vikingsen.runereader.core.model.DictionaryDownloadProgress
import dev.vikingsen.runereader.core.model.InstalledDictionary
import dev.vikingsen.runereader.core.model.OfflineStorageStats
import dev.vikingsen.runereader.core.model.OpdsCatalogProfile
import dev.vikingsen.runereader.core.model.PinnedChapterSummary
import dev.vikingsen.runereader.core.model.ServerProfile
import dev.vikingsen.runereader.core.model.SourceDownloadItem

@Immutable
data class SettingsUiState(
    val authState: AuthState = AuthState.Loading,
    val preferences: AppPreferences = AppPreferences(),
    val storageStats: OfflineStorageStats = OfflineStorageStats(
        pinnedBytes = 0L,
        prefetchBytes = 0L,
        pinnedChapterCount = 0,
        prefetchCacheLimitMb = AppPreferences().prefetchCacheLimitMb,
    ),
    val pinnedChapters: List<PinnedChapterSummary> = emptyList(),
    val activeOpdsDownloads: List<SourceDownloadItem> = emptyList(),
    val installedDictionaries: List<InstalledDictionary> = emptyList(),
    val dictionaryCatalog: List<DictionaryCatalogEntry> = emptyList(),
    val dictionaryDownloadProgress: Map<String, DictionaryDownloadProgress> = emptyMap(),
    val dictionaryDownloadErrors: Map<String, String> = emptyMap(),
    val showDictionaryCatalogDialog: Boolean = false,
    val removeTargetDictionary: InstalledDictionary? = null,
    val isSyncing: Boolean = false,
    val isClearingCache: Boolean = false,
    val disconnectTargetServerId: String? = null,
    val renameTargetProfile: ServerProfile? = null,
    val showOpdsCatalogDialog: Boolean = false,
    val editingOpdsCatalog: OpdsCatalogProfile? = null,
    val isSavingOpdsCatalog: Boolean = false,
    val opdsCatalogDialogError: String? = null,
    val removeTargetOpdsCatalog: OpdsCatalogProfile? = null,
    val statusMessage: SettingsStatusMessage? = null,
) {
    val showDisconnectConfirmDialog: Boolean
        get() = disconnectTargetServerId != null
}

sealed interface SettingsStatusMessage {
    data class SyncSuccess(val flushedCount: Int) : SettingsStatusMessage
    data object SyncUpToDate : SettingsStatusMessage
    data object SyncFailed : SettingsStatusMessage
    data object PrefetchCacheCleared : SettingsStatusMessage
    data object PinnedDownloadRemoved : SettingsStatusMessage
    data object DownloadCancelled : SettingsStatusMessage
    data object Disconnected : SettingsStatusMessage
    data class DictionaryInstalled(val name: String) : SettingsStatusMessage
    data class DictionaryInstallFailed(val reason: String) : SettingsStatusMessage
    data object DictionaryRemoved : SettingsStatusMessage
}

sealed interface SettingsNavigationEvent {
    data class OpenLogin(
        val isReauth: Boolean,
        val reauthServerId: String? = null,
        val isAddingServer: Boolean = false,
    ) : SettingsNavigationEvent
}
