package dev.vikingsen.runereader.feature.home.impl

import androidx.compose.runtime.Immutable
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.Collection
import dev.vikingsen.runereader.core.model.LocalComic
import dev.vikingsen.runereader.core.model.ReadingList
import dev.vikingsen.runereader.core.model.Series

@Immutable
data class HomeUiState(
    val authState: AuthState = AuthState.Loading,
    val isOnline: Boolean = true,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val hasError: Boolean = false,
    val onDeck: List<Series> = emptyList(),
    val recentlyUpdated: List<Series> = emptyList(),
    val recentlyAdded: List<Series> = emptyList(),
    val wantToRead: List<Series> = emptyList(),
    val readingLists: List<ReadingList> = emptyList(),
    val collections: List<Collection> = emptyList(),
    val localComics: List<LocalComic> = emptyList(),
    val downloadedSeriesIds: Set<Int> = emptySet(),
    val quickLaunchingSeriesId: Int? = null,
) {
    val isLocalOnly: Boolean
        get() = authState is AuthState.LocalOnly

    val isConnectedMode: Boolean
        get() = authState is AuthState.Authenticated

    val isSessionExpired: Boolean
        get() = (authState as? AuthState.Authenticated)?.sessionExpired == true

    val hasAnyKavitaSection: Boolean
        get() = onDeck.isNotEmpty() ||
            recentlyUpdated.isNotEmpty() ||
            recentlyAdded.isNotEmpty() ||
            wantToRead.isNotEmpty() ||
            readingLists.isNotEmpty() ||
            collections.isNotEmpty()

    val hasAnyContent: Boolean
        get() = hasAnyKavitaSection || localComics.isNotEmpty()
}

sealed interface HomeEvent {
    data class OpenChapter(
        val chapterId: Int,
        val seriesId: Int,
        val volumeId: Int,
        val libraryId: Int,
    ) : HomeEvent

    data object QuickLaunchFailed : HomeEvent
}
