package dev.vikingsen.runereader.feature.library.impl.ui

import androidx.compose.runtime.Immutable
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.ContentSource
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.Library
import dev.vikingsen.runereader.core.model.LocalComic
import dev.vikingsen.runereader.core.model.ReadStatusFilter
import dev.vikingsen.runereader.core.model.SeriesSortField
import dev.vikingsen.runereader.core.model.ServerProfile
import dev.vikingsen.runereader.core.model.SourceDownloadItem

enum class LibrarySegment {
    KAVITA,
    OPDS,
    LOCAL_DOWNLOADS,
}

@Immutable
data class DownloadedSeriesGroup(
    val seriesId: Int,
    val seriesName: String,
    val totalChapters: Int,
    val downloadedChapters: Int,
    val totalBytes: Long,
    val status: DownloadStatus,
    val serverId: String = DEFAULT_LEGACY_SERVER_ID,
)

@Immutable
data class LibraryUiState(
    val authState: AuthState = AuthState.Loading,
    val serverProfiles: List<ServerProfile> = emptyList(),
    val activeServerId: String? = null,
    val sources: List<ContentSource> = emptyList(),
    val activeOpdsCatalogId: String? = null,
    val selectedSegment: LibrarySegment = LibrarySegment.KAVITA,
    val libraries: List<Library> = emptyList(),
    val selectedLibraryId: Int? = null,
    val searchQuery: String = "",
    val sortField: SeriesSortField = SeriesSortField.SORT_NAME,
    val sortAscending: Boolean = true,
    val readFilter: ReadStatusFilter = ReadStatusFilter.ALL,
    val localComics: List<LocalComic> = emptyList(),
    val downloadedSeries: List<DownloadedSeriesGroup> = emptyList(),
    val activeOpdsDownloads: List<SourceDownloadItem> = emptyList(),
    val isOnline: Boolean = true,
    val isRefreshing: Boolean = false,
    val isImporting: Boolean = false,
    val quickLaunchingSeriesId: Int? = null,
) {
    val activeServerName: String?
        get() = serverProfiles.firstOrNull { it.id == activeServerId }?.name

    val activeSource: ContentSource?
        get() = when (selectedSegment) {
            LibrarySegment.KAVITA -> sources.filterIsInstance<ContentSource.Kavita>()
                .firstOrNull { it.serverId == activeServerId }
                ?: sources.filterIsInstance<ContentSource.Kavita>().firstOrNull()
            LibrarySegment.OPDS -> sources.filterIsInstance<ContentSource.Opds>()
                .firstOrNull { it.catalogId == activeOpdsCatalogId }
                ?: sources.filterIsInstance<ContentSource.Opds>().firstOrNull()
            LibrarySegment.LOCAL_DOWNLOADS -> ContentSource.Local
        }

    val showConnectServerPrompt: Boolean
        get() = authState is AuthState.LocalOnly || authState is AuthState.Unauthenticated

    val showSessionExpiredPrompt: Boolean
        get() = (authState as? AuthState.Authenticated)?.sessionExpired == true
}

sealed interface LibraryEvent {
    data class OpenChapter(
        val serverId: String,
        val chapterId: Int,
        val seriesId: Int,
        val volumeId: Int,
        val libraryId: Int,
    ) : LibraryEvent
    data class ImportSuccess(val title: String) : LibraryEvent
    data object ImportFailed : LibraryEvent
    data object ActionFailed : LibraryEvent
}
