package dev.vikingsen.runereader.feature.home.impl

import androidx.compose.runtime.Immutable
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.Collection
import dev.vikingsen.runereader.core.model.ContentSource
import dev.vikingsen.runereader.core.model.ContentSourceIds
import dev.vikingsen.runereader.core.model.ContinueReadingItem
import dev.vikingsen.runereader.core.model.LocalComic
import dev.vikingsen.runereader.core.model.ReadingList
import dev.vikingsen.runereader.core.model.Series
import dev.vikingsen.runereader.core.model.ServerProfile

@Immutable
data class HomeUiState(
    val authState: AuthState = AuthState.Loading,
    val isOnline: Boolean = true,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val hasError: Boolean = false,
    val serverProfiles: List<ServerProfile> = emptyList(),
    val sources: List<ContentSource> = emptyList(),
    val selectedSourceFilterId: String? = null,
    val selectedServerFilterId: String? = selectedSourceFilterId?.let(ContentSourceIds::parseKavitaServerId),
    val continueReading: List<ContinueReadingItem> = emptyList(),
    val onDeck: List<Series> = emptyList(),
    val recentlyUpdated: List<Series> = emptyList(),
    val recentlyAdded: List<Series> = emptyList(),
    val wantToRead: List<Series> = emptyList(),
    val readingLists: List<ReadingList> = emptyList(),
    val collections: List<Collection> = emptyList(),
    val localComics: List<LocalComic> = emptyList(),
    val downloadedSeriesKeys: Set<Pair<String, Int>> = emptySet(),
    val quickLaunchingSeriesKey: Pair<String, Int>? = null,
) {
    val isLocalOnly: Boolean
        get() = authState is AuthState.LocalOnly

    val isConnectedMode: Boolean
        get() = authState is AuthState.Authenticated

    val isSessionExpired: Boolean
        get() = (authState as? AuthState.Authenticated)?.let { auth ->
            val filter = selectedServerFilterId
            if (filter != null) auth.isExpired(filter) else auth.expiredServerIds.isNotEmpty()
        } == true

    val showServerBadges: Boolean
        get() = selectedSourceFilterId == null && serverProfiles.size > 1

    val showSourceBadges: Boolean
        get() = selectedSourceFilterId == null && (
            serverProfiles.size > 1 ||
                (sources.any { it !is ContentSource.Local } && localComics.isNotEmpty())
            )

    val serverNamesById: Map<String, String>
        get() = serverProfiles.associate { it.id to it.name }

    val sourceNamesById: Map<String, String>
        get() = sources.associate { source ->
            source.id to when (source) {
                is ContentSource.Local -> "Local"
                else -> source.displayName
            }
        }

    val hasAnyKavitaSection: Boolean
        get() = onDeck.isNotEmpty() ||
            recentlyUpdated.isNotEmpty() ||
            recentlyAdded.isNotEmpty() ||
            wantToRead.isNotEmpty() ||
            readingLists.isNotEmpty() ||
            collections.isNotEmpty()

    val hasAnyContent: Boolean
        get() = hasAnyKavitaSection || continueReading.isNotEmpty() || localComics.isNotEmpty()
}

sealed interface HomeEvent {
    data class OpenChapter(
        val serverId: String,
        val chapterId: Int,
        val seriesId: Int,
        val volumeId: Int,
        val libraryId: Int,
    ) : HomeEvent

    data object QuickLaunchFailed : HomeEvent
}
