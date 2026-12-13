package dev.vikingsen.runereader.feature.settings.impl

import androidx.compose.runtime.Immutable
import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.OfflineStorageStats
import dev.vikingsen.runereader.core.model.OpdsCatalogProfile
import dev.vikingsen.runereader.core.model.PinnedChapterSummary
import dev.vikingsen.runereader.core.model.ServerProfile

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
    data object KosyncSaved : SettingsStatusMessage
    data object KosyncCleared : SettingsStatusMessage
}

sealed interface SettingsNavigationEvent {
    data class OpenLogin(
        val isReauth: Boolean,
        val reauthServerId: String? = null,
        val isAddingServer: Boolean = false,
    ) : SettingsNavigationEvent
}
