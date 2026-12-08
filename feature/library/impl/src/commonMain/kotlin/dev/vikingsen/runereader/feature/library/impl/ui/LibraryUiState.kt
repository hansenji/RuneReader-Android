package dev.vikingsen.runereader.feature.library.impl.ui

import androidx.compose.runtime.Immutable
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.Library
import dev.vikingsen.runereader.core.model.LocalComic
import dev.vikingsen.runereader.core.model.ReadStatusFilter
import dev.vikingsen.runereader.core.model.SeriesSortField

enum class LibrarySegment {
    KAVITA,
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
)

@Immutable
data class LibraryUiState(
    val authState: AuthState = AuthState.Loading,
    val selectedSegment: LibrarySegment = LibrarySegment.KAVITA,
    val libraries: List<Library> = emptyList(),
    val selectedLibraryId: Int? = null,
    val searchQuery: String = "",
    val sortField: SeriesSortField = SeriesSortField.SORT_NAME,
    val sortAscending: Boolean = true,
    val readFilter: ReadStatusFilter = ReadStatusFilter.ALL,
    val localComics: List<LocalComic> = emptyList(),
    val downloadedSeries: List<DownloadedSeriesGroup> = emptyList(),
    val isOnline: Boolean = true,
    val isRefreshing: Boolean = false,
    val isImporting: Boolean = false,
    val quickLaunchingSeriesId: Int? = null,
) {
    val showConnectServerPrompt: Boolean
        get() = authState is AuthState.LocalOnly || authState is AuthState.Unauthenticated

    val showSessionExpiredPrompt: Boolean
        get() = (authState as? AuthState.Authenticated)?.sessionExpired == true
}

sealed interface LibraryEvent {
    data class OpenChapter(
        val chapterId: Int,
        val seriesId: Int,
        val volumeId: Int,
        val libraryId: Int,
    ) : LibraryEvent
    data class ImportSuccess(val title: String) : LibraryEvent
    data object ImportFailed : LibraryEvent
    data object ActionFailed : LibraryEvent
}
