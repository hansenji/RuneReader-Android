package dev.vikingsen.runereader.feature.library.impl.ui

import androidx.lifecycle.ViewModel
import dev.vikingsen.runereader.feature.library.impl.resources.Res
import dev.vikingsen.runereader.feature.library.impl.resources.opds_search_title
import org.jetbrains.compose.resources.getString
import androidx.lifecycle.viewModelScope
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.OpdsAcquisition
import dev.vikingsen.runereader.core.model.OpdsCatalogProfile
import dev.vikingsen.runereader.core.model.OpdsEntry
import dev.vikingsen.runereader.core.model.OpdsFeed
import dev.vikingsen.runereader.core.model.OpdsServerType
import dev.vikingsen.runereader.core.model.SourceDownloadKind
import dev.vikingsen.runereader.domain.repository.OpdsRepository
import dev.vikingsen.runereader.domain.repository.SourceRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class OpdsCatalogViewModel(
    private val opdsRepository: OpdsRepository,
    private val sourceRepository: SourceRepository? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(OpdsCatalogUiState())
    val uiState: StateFlow<OpdsCatalogUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<OpdsCatalogEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<OpdsCatalogEvent> = _events.asSharedFlow()

    private var feedLoadJob: Job? = null
    private var loadedCatalogId: String? = null
    private var autoOpenTaskId: String? = null

    init {
        viewModelScope.launch {
            combine(
                opdsRepository.observeCatalogs(),
                opdsRepository.observeActiveCatalogId(),
            ) { catalogs, activeId ->
                catalogs to (activeId ?: catalogs.firstOrNull()?.id)
            }.collect { (catalogs, effectiveActiveId) ->
                val activeProfile = catalogs.firstOrNull { it.id == effectiveActiveId }
                _uiState.update { state ->
                    state.copy(
                        catalogs = catalogs,
                        activeCatalogId = effectiveActiveId,
                        feedStack = if (activeProfile == null) emptyList() else state.feedStack,
                        errorMessage = if (activeProfile == null) null else state.errorMessage,
                    )
                }
                if (activeProfile != null && activeProfile.id != loadedCatalogId) {
                    loadedCatalogId = activeProfile.id
                    loadRootFeed(activeProfile)
                } else if (activeProfile == null) {
                    loadedCatalogId = null
                }
            }
        }

        sourceRepository?.let { repo ->
            viewModelScope.launch {
                repo.observeDownloads().collect { downloads ->
                    val opdsDownloads = downloads.filter { it.kind == SourceDownloadKind.OPDS_ACQUISITION }
                    val trackedId = autoOpenTaskId
                    val tracked = trackedId?.let { id -> opdsDownloads.firstOrNull { it.id == id } }
                    val activeDownload = tracked
                        ?.takeIf { it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING }
                        ?: opdsDownloads.firstOrNull {
                            it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
                        }

                    _uiState.update { state ->
                        state.copy(
                            downloadingAcquisitionHref = activeDownload?.acquisitionHref,
                            downloadProgress = activeDownload?.progressFraction,
                        )
                    }

                    if (tracked != null) {
                        when (tracked.status) {
                            DownloadStatus.DOWNLOADED -> {
                                autoOpenTaskId = null
                                val comicId = tracked.localComicId
                                _uiState.update { it.copy(selectedEntry = null) }
                                if (comicId != null) {
                                    _events.tryEmit(OpdsCatalogEvent.OpenDownloadedBook(comicId, tracked.title))
                                }
                            }
                            DownloadStatus.FAILED -> {
                                autoOpenTaskId = null
                                reportDownloadFailure(
                                    acquisitionHref = tracked.acquisitionHref,
                                    message = tracked.errorMessage ?: "Failed to download ${tracked.title}",
                                )
                            }
                            else -> Unit
                        }
                    }
                }
            }
        }
    }

    fun selectCatalog(catalogId: String) {
        viewModelScope.launch {
            opdsRepository.setActiveCatalog(catalogId)
        }
    }

    fun refreshCurrentFeed() {
        val state = _uiState.value
        val catalog = state.activeCatalog ?: return
        val currentUrl = state.currentFeed?.url ?: catalog.catalogUrl
        val isRoot = state.feedStack.size <= 1
        loadFeed(
            catalogId = catalog.id,
            url = currentUrl,
            replaceTop = !isRoot,
            resetStack = isRoot,
        )
    }

    fun openNavigationEntry(entry: OpdsEntry) {
        val href = entry.navigationHref ?: return
        val catalogId = _uiState.value.activeCatalog?.id ?: return
        loadFeed(
            catalogId = catalogId,
            url = href,
            fallbackTitle = entry.title,
            replaceTop = false,
            resetStack = false,
        )
    }

    fun openFacet(href: String, title: String) {
        val catalogId = _uiState.value.activeCatalog?.id ?: return
        loadFeed(
            catalogId = catalogId,
            url = href,
            fallbackTitle = title,
            replaceTop = true,
            resetStack = false,
        )
    }

    fun navigateBack() {
        _uiState.update { state ->
            if (state.feedStack.size > 1) {
                state.copy(
                    feedStack = state.feedStack.dropLast(1),
                    errorMessage = null,
                )
            } else {
                state
            }
        }
    }

    fun navigateToRoot() {
        val state = _uiState.value
        if (state.feedStack.size > 1) {
            _uiState.update { it.copy(feedStack = listOf(state.feedStack.first()), errorMessage = null) }
        } else {
            state.activeCatalog?.let { loadRootFeed(it) }
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun submitSearch() {
        val state = _uiState.value
        val catalogId = state.activeCatalog?.id ?: return
        val searchLink = state.rootSearchLink ?: return
        val query = state.searchQuery.trim()
        if (query.isEmpty()) return

        feedLoadJob?.cancel()
        feedLoadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingFeed = true, errorMessage = null) }
            opdsRepository.searchFeed(
                catalogId = catalogId,
                searchLink = searchLink,
                query = query,
            ).fold(
                onSuccess = { feed ->
                    val item = OpdsFeedHistoryItem(
                        url = feed.url,
                        title = getString(Res.string.opds_search_title, query),
                        feed = feed,
                    )
                    _uiState.update { current ->
                        current.copy(
                            feedStack = current.feedStack + item,
                            isLoadingFeed = false,
                            errorMessage = null,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update { current ->
                        current.copy(
                            isLoadingFeed = false,
                            errorMessage = error.message ?: "Search failed",
                        )
                    }
                },
            )
        }
    }

    fun loadNextPage() {
        val state = _uiState.value
        if (state.isLoadingMore || state.isLoadingFeed) return
        val catalogId = state.activeCatalog?.id ?: return
        val currentItem = state.feedStack.lastOrNull() ?: return
        val nextUrl = currentItem.feed.nextPageUrl ?: return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            opdsRepository.fetchFeed(catalogId = catalogId, url = nextUrl).fold(
                onSuccess = { nextFeed ->
                    _uiState.update { current ->
                        val top = current.feedStack.lastOrNull() ?: return@update current.copy(isLoadingMore = false)
                        val existingIds = top.feed.entries.map { it.id }.toHashSet()
                        val mergedEntries = top.feed.entries + nextFeed.entries.filterNot { it.id in existingIds }
                        val mergedFeed = top.feed.copy(
                            entries = mergedEntries,
                            nextPageUrl = nextFeed.nextPageUrl,
                        )
                        current.copy(
                            feedStack = current.feedStack.dropLast(1) + top.copy(feed = mergedFeed),
                            isLoadingMore = false,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update { it.copy(isLoadingMore = false) }
                    _events.tryEmit(OpdsCatalogEvent.ShowMessage(error.message ?: "Failed to load more items"))
                },
            )
        }
    }

    fun selectEntry(entry: OpdsEntry?) {
        _uiState.update { it.copy(selectedEntry = entry, downloadError = null) }
    }

    fun downloadAndOpen(entry: OpdsEntry, acquisition: OpdsAcquisition) {
        val catalogId = _uiState.value.activeCatalog?.id ?: return
        _uiState.update { it.copy(downloadError = null) }
        val unifiedRepo = sourceRepository
        if (unifiedRepo != null) {
            viewModelScope.launch {
                unifiedRepo.enqueueOpdsDownload(
                    catalogId = catalogId,
                    entry = entry,
                    acquisition = acquisition,
                ).fold(
                    onSuccess = { taskId ->
                        autoOpenTaskId = taskId
                    },
                    onFailure = { error ->
                        reportDownloadFailure(acquisition.href, error.message ?: "Failed to download ${entry.title}")
                    },
                )
            }
            return
        }

        if (_uiState.value.downloadingAcquisitionHref != null) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    downloadingAcquisitionHref = acquisition.href,
                    downloadProgress = null,
                )
            }
            opdsRepository.downloadAndImport(
                catalogId = catalogId,
                entry = entry,
                acquisition = acquisition,
                onProgress = { progress ->
                    _uiState.update { it.copy(downloadProgress = progress) }
                },
            ).fold(
                onSuccess = { localComic ->
                    _uiState.update {
                        it.copy(
                            downloadingAcquisitionHref = null,
                            downloadProgress = null,
                            selectedEntry = null,
                        )
                    }
                    _events.tryEmit(OpdsCatalogEvent.OpenDownloadedBook(localComic.id, localComic.title))
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            downloadingAcquisitionHref = null,
                            downloadProgress = null,
                        )
                    }
                    reportDownloadFailure(acquisition.href, error.message ?: "Failed to download ${entry.title}")
                },
            )
        }
    }

    /** The open entry sheet covers the snackbar, so failures for its entry are shown in the sheet itself. */
    private fun reportDownloadFailure(acquisitionHref: String?, message: String) {
        val openAcquisitions = _uiState.value.selectedEntry?.acquisitions.orEmpty()
        if (acquisitionHref != null && openAcquisitions.any { it.href == acquisitionHref }) {
            _uiState.update { it.copy(downloadError = OpdsDownloadError(acquisitionHref, message)) }
        } else {
            _events.tryEmit(OpdsCatalogEvent.ShowMessage(message))
        }
    }

    fun openAddCatalogDialog(editing: OpdsCatalogProfile? = null) {
        _uiState.update {
            it.copy(
                showAddCatalogDialog = true,
                editingCatalog = editing,
                catalogDialogError = null,
            )
        }
    }

    fun dismissAddCatalogDialog() {
        _uiState.update {
            it.copy(
                showAddCatalogDialog = false,
                editingCatalog = null,
                catalogDialogError = null,
            )
        }
    }

    fun saveCatalog(
        name: String,
        catalogUrl: String,
        username: String,
        password: String,
        serverType: OpdsServerType = OpdsServerType.GENERIC,
        kosyncEnabled: Boolean = false,
    ) {
        if (_uiState.value.isSavingCatalog) return
        val editingId = _uiState.value.editingCatalog?.id
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingCatalog = true, catalogDialogError = null) }
            opdsRepository.addOrUpdateCatalog(
                name = name,
                catalogUrl = catalogUrl,
                username = username.trim().ifBlank { null },
                password = password.ifEmpty { null },
                editingCatalogId = editingId,
                serverType = serverType,
                kosyncEnabled = kosyncEnabled && serverType != OpdsServerType.GENERIC,
            ).fold(
                onSuccess = { saved ->
                    loadedCatalogId = saved.id
                    _uiState.update {
                        it.copy(
                            isSavingCatalog = false,
                            showAddCatalogDialog = false,
                            editingCatalog = null,
                            catalogDialogError = null,
                        )
                    }
                    loadRootFeed(saved)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSavingCatalog = false,
                            catalogDialogError = error.message ?: "Could not connect to OPDS catalog",
                        )
                    }
                },
            )
        }
    }

    private fun loadRootFeed(profile: OpdsCatalogProfile) {
        loadFeed(
            catalogId = profile.id,
            url = profile.catalogUrl,
            fallbackTitle = profile.name,
            replaceTop = false,
            resetStack = true,
        )
    }

    private fun loadFeed(
        catalogId: String,
        url: String,
        fallbackTitle: String? = null,
        replaceTop: Boolean,
        resetStack: Boolean,
    ) {
        feedLoadJob?.cancel()
        feedLoadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingFeed = true,
                    errorMessage = null,
                    feedStack = if (resetStack) emptyList() else it.feedStack,
                )
            }
            opdsRepository.fetchFeed(catalogId = catalogId, url = url).fold(
                onSuccess = { feed ->
                    val item = OpdsFeedHistoryItem(
                        url = feed.url,
                        title = feed.title.takeIf { it.isNotBlank() && it != "OPDS Catalog" }
                            ?: fallbackTitle
                            ?: feed.title,
                        feed = feed,
                    )
                    _uiState.update { current ->
                        val nextStack = when {
                            resetStack -> listOf(item)
                            replaceTop && current.feedStack.isNotEmpty() -> current.feedStack.dropLast(1) + item
                            else -> current.feedStack + item
                        }
                        current.copy(
                            feedStack = nextStack,
                            isLoadingFeed = false,
                            errorMessage = null,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update { current ->
                        current.copy(
                            isLoadingFeed = false,
                            errorMessage = error.message ?: "Failed to load OPDS feed",
                        )
                    }
                },
            )
        }
    }
}
