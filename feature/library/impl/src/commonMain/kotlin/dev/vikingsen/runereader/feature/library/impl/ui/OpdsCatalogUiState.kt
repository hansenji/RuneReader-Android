package dev.vikingsen.runereader.feature.library.impl.ui

import androidx.compose.runtime.Immutable
import dev.vikingsen.runereader.core.model.OpdsCatalogProfile
import dev.vikingsen.runereader.core.model.OpdsEntry
import dev.vikingsen.runereader.core.model.OpdsFeed

@Immutable
data class OpdsFeedHistoryItem(
    val url: String,
    val title: String,
    val feed: OpdsFeed,
)

@Immutable
data class OpdsCatalogUiState(
    val catalogs: List<OpdsCatalogProfile> = emptyList(),
    val activeCatalogId: String? = null,
    val feedStack: List<OpdsFeedHistoryItem> = emptyList(),
    val isLoadingFeed: Boolean = false,
    val isLoadingMore: Boolean = false,
    val errorMessage: String? = null,
    val searchQuery: String = "",
    val selectedEntry: OpdsEntry? = null,
    val downloadingAcquisitionHref: String? = null,
    val downloadProgress: Float? = null,
    val downloadError: OpdsDownloadError? = null,
    val showAddCatalogDialog: Boolean = false,
    val editingCatalog: OpdsCatalogProfile? = null,
    val isSavingCatalog: Boolean = false,
    val catalogDialogError: String? = null,
) {
    val activeCatalog: OpdsCatalogProfile?
        get() = catalogs.firstOrNull { it.id == activeCatalogId } ?: catalogs.firstOrNull()

    val currentFeed: OpdsFeed?
        get() = feedStack.lastOrNull()?.feed

    val canNavigateBack: Boolean
        get() = feedStack.size > 1

    val rootSearchLink
        get() = currentFeed?.searchLink ?: feedStack.firstOrNull()?.feed?.searchLink
}

/** A failed download, shown in the entry sheet under the format it belongs to. */
@Immutable
data class OpdsDownloadError(
    val acquisitionHref: String,
    val message: String,
)

sealed interface OpdsCatalogEvent {
    data class OpenDownloadedBook(val localComicId: Long, val title: String) : OpdsCatalogEvent
    data class ShowMessage(val message: String) : OpdsCatalogEvent
}
