package dev.vikingsen.runereader.feature.library.impl.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.map
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.ContentSource
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.ReadStatusFilter
import dev.vikingsen.runereader.core.model.Series
import dev.vikingsen.runereader.core.model.SeriesSortField
import dev.vikingsen.runereader.core.model.SourceDownloadItem
import dev.vikingsen.runereader.core.model.SourceDownloadKind
import dev.vikingsen.runereader.domain.network.NetworkMonitor
import dev.vikingsen.runereader.domain.repository.AuthRepository
import dev.vikingsen.runereader.domain.repository.LibraryRepository
import dev.vikingsen.runereader.domain.repository.LocalComicRepository
import dev.vikingsen.runereader.domain.repository.OfflineRepository
import dev.vikingsen.runereader.domain.repository.SettingsRepository
import dev.vikingsen.runereader.domain.repository.SourceRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class LibraryViewModel(
    private val initialShowLocalTab: Boolean = false,
    private val authRepository: AuthRepository,
    private val libraryRepository: LibraryRepository,
    private val localComicRepository: LocalComicRepository,
    private val offlineRepository: OfflineRepository,
    private val settingsRepository: SettingsRepository,
    private val networkMonitor: NetworkMonitor,
    private val sourceRepository: SourceRepository? = null,
) : ViewModel() {

    private val userSelectedSegment = MutableStateFlow<LibrarySegment?>(
        if (initialShowLocalTab) LibrarySegment.LOCAL_DOWNLOADS else null,
    )
    private val searchQueryFlow = MutableStateFlow("")
    private val sortFieldFlow = MutableStateFlow(SeriesSortField.SORT_NAME)
    private val sortAscendingFlow = MutableStateFlow(true)
    private val readFilterFlow = MutableStateFlow(ReadStatusFilter.ALL)
    private val isRefreshingFlow = MutableStateFlow(false)
    private val isImportingFlow = MutableStateFlow(false)
    private val quickLaunchingSeriesIdFlow = MutableStateFlow<Int?>(null)

    private val _events = MutableSharedFlow<LibraryEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<LibraryEvent> = _events.asSharedFlow()

    private val activeServerIdFlow: Flow<String?> = authRepository.authState
        .map { (it as? AuthState.Authenticated)?.activeServerId }
        .distinctUntilChanged()

    private val librariesFlow: Flow<List<dev.vikingsen.runereader.core.model.Library>> =
        activeServerIdFlow.flatMapLatest { serverId ->
            if (serverId == null) flowOf(emptyList()) else libraryRepository.observeLibraries(serverId)
        }

    private val selectedLibraryIdFlow: Flow<Int?> = combine(
        activeServerIdFlow,
        settingsRepository.observePreferences(),
    ) { activeServerId, prefs ->
        if (activeServerId != null) {
            prefs.serverProfiles.firstOrNull { it.id == activeServerId }?.selectedLibraryId
        } else {
            null
        }
    }.distinctUntilChanged()

    val downloadNotificationPromptShown: StateFlow<Boolean?> = settingsRepository.observePreferences()
        .map<_, Boolean?> { it.downloadNotificationPromptShown }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    private val downloadedSeriesGroupsFlow: Flow<List<DownloadedSeriesGroup>> =
        offlineRepository.observePinnedChapters().map { chapters ->
            chapters.groupBy { it.serverId to it.seriesId }
                .map { (key, list) ->
                    DownloadedSeriesGroup(
                        seriesId = key.second,
                        seriesName = list.firstOrNull()?.seriesName.orEmpty(),
                        totalChapters = list.size,
                        downloadedChapters = list.count { it.status == DownloadStatus.DOWNLOADED },
                        totalBytes = list.sumOf { it.totalBytes },
                        status = aggregateChapterStatuses(list.map { it.status }),
                        serverId = key.first,
                    )
                }
                .sortedBy { it.seriesName.lowercase() }
        }

    private val seriesDownloadStatusMapFlow: Flow<Map<Pair<String, Int>, DownloadStatus>> =
        downloadedSeriesGroupsFlow.map { groups ->
            groups.associate { (it.serverId to it.seriesId) to it.status }
        }

    private val filterControlsFlow = combine(
        searchQueryFlow,
        sortFieldFlow,
        sortAscendingFlow,
        readFilterFlow,
    ) { query, sortField, ascending, readFilter ->
        FilterParams(
            query = query,
            sortField = sortField,
            ascending = ascending,
            readFilter = readFilter,
        )
    }

    private val localAndDownloadContentFlow = combine(
        localComicRepository.observeLocalComics(),
        downloadedSeriesGroupsFlow,
        filterControlsFlow,
    ) { localComics, downloadedGroups, filters ->
        val trimmed = filters.query.trim()
        val filteredLocal = localComics
            .asSequence()
            .filter { comic ->
                trimmed.isEmpty() || comic.title.contains(trimmed, ignoreCase = true)
            }
            .filter { comic ->
                val pagesRead = localComicPagesRead(comic)
                when (filters.readFilter) {
                    ReadStatusFilter.ALL -> true
                    ReadStatusFilter.UNREAD -> pagesRead == 0
                    ReadStatusFilter.IN_PROGRESS -> comic.pageCount > 0 && pagesRead in 1 until comic.pageCount
                    ReadStatusFilter.COMPLETED -> comic.pageCount > 0 && pagesRead >= comic.pageCount
                }
            }
            .toList()
            .let { list ->
                val comparator = when (filters.sortField) {
                    SeriesSortField.CREATED_DATE -> compareBy<dev.vikingsen.runereader.core.model.LocalComic> { it.createdAtEpochMs }
                    SeriesSortField.LAST_MODIFIED_DATE -> compareBy { it.lastOpenedAtEpochMs }
                    SeriesSortField.READ_PROGRESS -> compareBy { comic ->
                        if (comic.pageCount > 0) {
                            localComicPagesRead(comic).toFloat() / comic.pageCount.toFloat()
                        } else {
                            0f
                        }
                    }
                    else -> compareBy { it.title.lowercase() }
                }.thenBy { it.title.lowercase() }
                if (filters.ascending) {
                    list.sortedWith(comparator)
                } else {
                    list.sortedWith(comparator.reversed())
                }
            }

        val filteredDownloads = downloadedGroups
            .filter { group ->
                trimmed.isEmpty() || group.seriesName.contains(trimmed, ignoreCase = true)
            }
            .let { list ->
                if (filters.ascending) {
                    list.sortedBy { it.seriesName.lowercase() }
                } else {
                    list.sortedByDescending { it.seriesName.lowercase() }
                }
            }
        filteredLocal to filteredDownloads
    }

    private val sessionAndSelectionFlow = combine(
        authRepository.authState,
        userSelectedSegment,
        librariesFlow,
        selectedLibraryIdFlow,
        networkMonitor.isOnline,
    ) { authState, manualSegment, libraries, selectedLibraryId, isOnline ->
        SessionSelection(
            authState = authState,
            manualSegment = manualSegment,
            libraries = libraries,
            selectedLibraryId = selectedLibraryId,
            isOnline = isOnline,
        )
    }

    private val sourcesFlow: Flow<List<ContentSource>> = sourceRepository?.observeSources()
        ?: settingsRepository.observePreferences().map { prefs ->
            buildList {
                prefs.serverProfiles.forEach { add(ContentSource.Kavita(it)) }
                prefs.opdsCatalogs.forEach { add(ContentSource.Opds(it)) }
                add(ContentSource.Local)
            }
        }.distinctUntilChanged()

    private val activeOpdsCatalogIdFlow: Flow<String?> = settingsRepository.observePreferences()
        .map { it.activeOpdsCatalog?.id }
        .distinctUntilChanged()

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

    private val unifiedSourceStateFlow: Flow<Triple<List<ContentSource>, String?, List<SourceDownloadItem>>> = combine(
        sourcesFlow,
        activeOpdsCatalogIdFlow,
        activeOpdsDownloadsFlow,
    ) { sources, activeOpdsId, opdsDownloads ->
        Triple(sources, activeOpdsId, opdsDownloads)
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        sessionAndSelectionFlow,
        filterControlsFlow,
        localAndDownloadContentFlow,
        isRefreshingFlow,
        isImportingFlow,
    ) { session, filters, (localComics, downloadedSeries), isRefreshing, isImporting ->
        val effectiveSegment = resolveSegment(
            authState = session.authState,
            manualSegment = session.manualSegment,
        )
        val auth = session.authState as? AuthState.Authenticated
        LibraryUiState(
            authState = session.authState,
            serverProfiles = auth?.profiles.orEmpty(),
            activeServerId = auth?.activeServerId,
            selectedSegment = effectiveSegment,
            libraries = session.libraries,
            selectedLibraryId = session.selectedLibraryId,
            searchQuery = filters.query,
            sortField = filters.sortField,
            sortAscending = filters.ascending,
            readFilter = filters.readFilter,
            localComics = localComics,
            downloadedSeries = downloadedSeries,
            isOnline = session.isOnline,
            isRefreshing = isRefreshing,
            isImporting = isImporting,
        )
    }.combine(quickLaunchingSeriesIdFlow) { state, launchingId ->
        state.copy(quickLaunchingSeriesId = launchingId)
    }.combine(unifiedSourceStateFlow) { state, (sources, activeOpdsId, opdsDownloads) ->
        state.copy(
            sources = sources,
            activeOpdsCatalogId = activeOpdsId,
            activeOpdsDownloads = opdsDownloads,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LibraryUiState(
            selectedSegment = if (initialShowLocalTab) {
                LibrarySegment.LOCAL_DOWNLOADS
            } else {
                LibrarySegment.KAVITA
            },
        ),
    )

    private val debouncedQueryFlow: Flow<String> = searchQueryFlow
        .debounce { query -> if (query.isBlank()) 0L else SEARCH_DEBOUNCE_MS }
        .distinctUntilChanged()

    private val pagingRequestFlow: Flow<PagingRequest?> = combine(
        activeServerIdFlow,
        selectedLibraryIdFlow,
        debouncedQueryFlow,
        sortFieldFlow,
        sortAscendingFlow,
    ) { serverId, libraryId, query, sortField, ascending ->
        if (serverId == null) {
            null
        } else {
            PagingRequest(
                serverId = serverId,
                libraryId = libraryId,
                query = query.trim(),
                sortField = sortField,
                ascending = ascending,
                readFilter = ReadStatusFilter.ALL,
            )
        }
    }.combine(readFilterFlow) { req, readFilter ->
        req?.copy(readFilter = readFilter)
    }.distinctUntilChanged()

    private val basePagedSeries: Flow<PagingData<Series>> = pagingRequestFlow
        .flatMapLatest { request ->
            if (request == null) {
                flowOf(PagingData.empty())
            } else {
                libraryRepository.observePagedSeries(
                    serverId = request.serverId,
                    libraryId = request.libraryId,
                    query = request.query,
                    sortField = request.sortField,
                    ascending = request.ascending,
                    readFilter = request.readFilter,
                )
            }
        }
        .cachedIn(viewModelScope)

    val pagedSeries: Flow<PagingData<Series>> = combine(
        basePagedSeries,
        seriesDownloadStatusMapFlow,
    ) { pagingData, statusMap ->
        if (statusMap.isEmpty()) {
            pagingData
        } else {
            pagingData.map { series ->
                val status = statusMap[series.serverId to series.id] ?: series.downloadStatus
                if (status == series.downloadStatus) series else series.copy(downloadStatus = status)
            }
        }
    }

    init {
        viewModelScope.launch {
            activeServerIdFlow.collect { serverId ->
                if (serverId != null) {
                    libraryRepository.refreshLibraries(serverId)
                }
            }
        }
    }

    fun switchServer(serverId: String) {
        userSelectedSegment.value = LibrarySegment.KAVITA
        viewModelScope.launch {
            authRepository.switchActiveServer(serverId)
        }
    }

    fun selectLibrary(libraryId: Int?) {
        userSelectedSegment.value = LibrarySegment.KAVITA
        val activeId = (authRepository.authState.value as? AuthState.Authenticated)?.activeServerId ?: return
        viewModelScope.launch {
            settingsRepository.updatePreferences { prefs ->
                prefs.copy(
                    serverProfiles = prefs.serverProfiles.map { profile ->
                        if (profile.id == activeId) profile.copy(selectedLibraryId = libraryId) else profile
                    },
                )
            }
        }
    }

    fun selectLocalDownloadsSegment() {
        userSelectedSegment.value = LibrarySegment.LOCAL_DOWNLOADS
    }

    fun selectOpdsSegment() {
        userSelectedSegment.value = LibrarySegment.OPDS
    }

    fun selectSource(source: ContentSource) {
        when (source) {
            is ContentSource.Kavita -> switchServer(source.serverId)
            is ContentSource.Opds -> selectOpdsSegment()
            is ContentSource.Local -> selectLocalDownloadsSegment()
        }
    }

    fun cancelOpdsDownload(taskId: String) {
        viewModelScope.launch {
            sourceRepository?.cancelOpdsDownload(taskId)
        }
    }

    fun dismissOpdsDownload(taskId: String) {
        viewModelScope.launch {
            sourceRepository?.dismissOpdsDownload(taskId)
        }
    }

    fun updateSearchQuery(query: String) {
        searchQueryFlow.value = query
    }

    fun updateSortField(sortField: SeriesSortField) {
        sortFieldFlow.value = sortField
    }

    fun toggleSortAscending() {
        sortAscendingFlow.value = !sortAscendingFlow.value
    }

    fun updateReadFilter(filter: ReadStatusFilter) {
        readFilterFlow.value = filter
    }

    fun refreshLibraries() {
        if (isRefreshingFlow.value) return
        val serverId = (authRepository.authState.value as? AuthState.Authenticated)?.activeServerId ?: return
        viewModelScope.launch {
            isRefreshingFlow.value = true
            try {
                libraryRepository.refreshLibraries(serverId)
            } finally {
                isRefreshingFlow.value = false
            }
        }
    }

    fun importLocalComic(uri: String) {
        if (uri.isBlank() || isImportingFlow.value) return
        viewModelScope.launch {
            isImportingFlow.value = true
            try {
                localComicRepository.importFromUri(uri, isActionView = false)
                    .onSuccess { comic ->
                        _events.emit(LibraryEvent.ImportSuccess(comic.title))
                    }
                    .onFailure {
                        _events.emit(LibraryEvent.ImportFailed)
                    }
            } finally {
                isImportingFlow.value = false
            }
        }
    }

    fun deleteLocalComic(id: Long) {
        viewModelScope.launch {
            localComicRepository.deleteLocalComic(id)
        }
    }

    fun toggleWantToRead(series: Series) {
        viewModelScope.launch {
            libraryRepository.setWantToRead(series.serverId, series.id, !series.isWantToRead)
                .onFailure { _events.emit(LibraryEvent.ActionFailed) }
        }
    }

    fun markSeriesRead(serverId: String, seriesId: Int, read: Boolean) {
        viewModelScope.launch {
            libraryRepository.markSeriesRead(serverId, seriesId, read)
                .onFailure { _events.emit(LibraryEvent.ActionFailed) }
        }
    }

    fun downloadSeries(serverId: String, seriesId: Int) {
        viewModelScope.launch {
            offlineRepository.pinSeries(serverId, seriesId)
                .onFailure { _events.emit(LibraryEvent.ActionFailed) }
        }
    }

    fun markDownloadNotificationPromptShown() {
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(downloadNotificationPromptShown = true) }
        }
    }

    fun removeSeriesDownload(serverId: String, seriesId: Int) {
        viewModelScope.launch {
            offlineRepository.removeSeriesDownload(serverId, seriesId)
        }
    }

    fun resetSeriesProgress(serverId: String, seriesId: Int) {
        viewModelScope.launch {
            libraryRepository.resetProgress(serverId = serverId, seriesId = seriesId)
                .onFailure { _events.emit(LibraryEvent.ActionFailed) }
        }
    }

    fun quickLaunchSeries(serverId: String, seriesId: Int) {
        if (quickLaunchingSeriesIdFlow.value != null) return
        viewModelScope.launch {
            quickLaunchingSeriesIdFlow.value = seriesId
            try {
                libraryRepository.resolveQuickLaunchTarget(serverId, seriesId)
                    .onSuccess { target ->
                        if (target != null) {
                            _events.emit(
                                LibraryEvent.OpenChapter(
                                    serverId = target.serverId,
                                    chapterId = target.chapterId,
                                    seriesId = target.seriesId,
                                    volumeId = target.volumeId,
                                    libraryId = target.libraryId,
                                ),
                            )
                        } else {
                            _events.emit(LibraryEvent.ActionFailed)
                        }
                    }
                    .onFailure {
                        _events.emit(LibraryEvent.ActionFailed)
                    }
            } finally {
                quickLaunchingSeriesIdFlow.value = null
            }
        }
    }

    private fun resolveSegment(
        authState: AuthState,
        manualSegment: LibrarySegment?,
    ): LibrarySegment = when {
        manualSegment == LibrarySegment.OPDS -> LibrarySegment.OPDS
        authState is AuthState.LocalOnly || authState is AuthState.Unauthenticated -> {
            LibrarySegment.LOCAL_DOWNLOADS
        }
        manualSegment != null -> manualSegment
        else -> LibrarySegment.KAVITA
    }

    private fun localComicPagesRead(comic: dev.vikingsen.runereader.core.model.LocalComic): Int =
        if (comic.currentPage > 0) {
            (comic.currentPage + 1).coerceAtMost(comic.pageCount)
        } else {
            0
        }

    private fun aggregateChapterStatuses(statuses: List<DownloadStatus>): DownloadStatus {
        if (statuses.isEmpty()) return DownloadStatus.NOT_DOWNLOADED
        return when {
            statuses.any { it == DownloadStatus.DOWNLOADING } -> DownloadStatus.DOWNLOADING
            statuses.any { it == DownloadStatus.QUEUED } -> DownloadStatus.QUEUED
            statuses.all { it == DownloadStatus.DOWNLOADED } -> DownloadStatus.DOWNLOADED
            statuses.any { it == DownloadStatus.DOWNLOADED } -> DownloadStatus.DOWNLOADED
            statuses.any { it == DownloadStatus.FAILED } -> DownloadStatus.FAILED
            else -> DownloadStatus.NOT_DOWNLOADED
        }
    }

    private data class FilterParams(
        val query: String,
        val sortField: SeriesSortField,
        val ascending: Boolean,
        val readFilter: ReadStatusFilter,
    )

    private data class SessionSelection(
        val authState: AuthState,
        val manualSegment: LibrarySegment?,
        val libraries: List<dev.vikingsen.runereader.core.model.Library>,
        val selectedLibraryId: Int?,
        val isOnline: Boolean,
    )

    private data class PagingRequest(
        val serverId: String,
        val libraryId: Int?,
        val query: String,
        val sortField: SeriesSortField,
        val ascending: Boolean,
        val readFilter: ReadStatusFilter,
    )

    companion object {
        private const val SEARCH_DEBOUNCE_MS = 250L
    }
}
