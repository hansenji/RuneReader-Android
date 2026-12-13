package dev.vikingsen.runereader.feature.home.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.Collection
import dev.vikingsen.runereader.core.model.ContentSource
import dev.vikingsen.runereader.core.model.ContentSourceIds
import dev.vikingsen.runereader.core.model.ContinueReadingItem
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.LocalComic
import dev.vikingsen.runereader.core.model.ReadingList
import dev.vikingsen.runereader.core.model.Series
import dev.vikingsen.runereader.domain.network.NetworkMonitor
import dev.vikingsen.runereader.domain.repository.AuthRepository
import dev.vikingsen.runereader.domain.repository.LibraryRepository
import dev.vikingsen.runereader.domain.repository.LocalComicRepository
import dev.vikingsen.runereader.domain.repository.OfflineRepository
import dev.vikingsen.runereader.domain.repository.SettingsRepository
import dev.vikingsen.runereader.domain.repository.SourceRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val authRepository: AuthRepository,
    private val libraryRepository: LibraryRepository,
    private val localComicRepository: LocalComicRepository,
    private val offlineRepository: OfflineRepository,
    private val networkMonitor: NetworkMonitor,
    private val settingsRepository: SettingsRepository? = null,
    private val sourceRepository: SourceRepository? = null,
) : ViewModel() {

    private val syncState = MutableStateFlow(HomeSyncState())
    private val quickLaunchingSeriesKeyFlow = MutableStateFlow<Pair<String, Int>?>(null)
    private val localSourceFilterFlow = MutableStateFlow<String?>(null)
    private var activeLoadJob: Job? = null

    private val _events = MutableSharedFlow<HomeEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<HomeEvent> = _events.asSharedFlow()

    private val sourcesFlow: Flow<List<ContentSource>> = sourceRepository?.observeSources()
        ?: authRepository.authState.map { authState ->
            val profiles = (authState as? AuthState.Authenticated)?.profiles.orEmpty()
            profiles.map { ContentSource.Kavita(it) } + ContentSource.Local
        }.distinctUntilChanged()

    private val selectedSourceFilterFlow: Flow<String?> = combine(
        sourcesFlow,
        settingsRepository?.observePreferences()?.map { it.homeServerFilterId } ?: localSourceFilterFlow,
    ) { sources, savedFilter ->
        resolveSourceFilter(savedFilter, sources)
    }.distinctUntilChanged()

    private val selectedKavitaServerIdFlow: Flow<String?> = selectedSourceFilterFlow
        .map { sourceId -> sourceId?.let(ContentSourceIds::parseKavitaServerId) }
        .distinctUntilChanged()

    private val shelvesFlow: Flow<HomeShelvesSnapshot> = selectedKavitaServerIdFlow.flatMapLatest { filterId ->
        combine(
            combine(
                libraryRepository.observeOnDeck(filterId),
                libraryRepository.observeRecentlyUpdated(filterId),
                libraryRepository.observeRecentlyAdded(filterId),
            ) { onDeck, recentlyUpdated, recentlyAdded ->
                Triple(onDeck, recentlyUpdated, recentlyAdded)
            },
            combine(
                libraryRepository.observeWantToRead(filterId),
                libraryRepository.observeReadingLists(filterId),
                libraryRepository.observeCollections(filterId),
            ) { wantToRead, readingLists, collections ->
                Triple(wantToRead, readingLists, collections)
            },
        ) { (onDeck, recentlyUpdated, recentlyAdded), (wantToRead, readingLists, collections) ->
            HomeShelvesSnapshot(
                onDeck = onDeck,
                recentlyUpdated = recentlyUpdated,
                recentlyAdded = recentlyAdded,
                wantToRead = wantToRead,
                readingLists = readingLists,
                collections = collections,
            )
        }
    }

    private val baseStateFlow: Flow<HomeBaseState> = combine(
        combine(
            authRepository.authState,
            networkMonitor.isOnline,
            localComicRepository.observeLocalComics(),
            offlineRepository.observePinnedChapters(),
        ) { authState, isOnline, localComics, pinnedChapters ->
            HomeRawInputs(
                authState = authState,
                isOnline = isOnline,
                localComics = localComics,
                downloadedSeriesKeys = pinnedChapters
                    .asSequence()
                    .filter { it.status == DownloadStatus.DOWNLOADED }
                    .map { it.serverId to it.seriesId }
                    .toSet(),
            )
        },
        sourcesFlow,
        selectedSourceFilterFlow,
    ) { raw, sources, filterId ->
        HomeBaseState(
            authState = raw.authState,
            isOnline = raw.isOnline,
            localComics = raw.localComics,
            downloadedSeriesKeys = raw.downloadedSeriesKeys,
            sources = sources,
            selectedSourceFilterId = filterId,
        )
    }

    val uiState: StateFlow<HomeUiState> = combine(
        baseStateFlow,
        shelvesFlow,
        syncState,
        quickLaunchingSeriesKeyFlow,
    ) { base, shelves, sync, launchingKey ->
        val selectedSourceId = base.selectedSourceFilterId
        val selectedKavitaServerId = selectedSourceId?.let(ContentSourceIds::parseKavitaServerId)
        val selectedOpdsCatalogId = selectedSourceId?.let(ContentSourceIds::parseOpdsCatalogId)
        val showKavita = base.authState is AuthState.Authenticated &&
            (selectedSourceId == null || selectedKavitaServerId != null)
        val visibleShelves = if (showKavita) shelves else HomeShelvesSnapshot()

        val activeOpdsIds = base.sources.filterIsInstance<ContentSource.Opds>().map { it.catalogId }.toSet()
        val filteredLocalComics = when {
            selectedSourceId == null -> base.localComics
            selectedKavitaServerId != null -> emptyList()
            selectedOpdsCatalogId != null -> base.localComics.filter { it.sourceOpdsCatalogId == selectedOpdsCatalogId }
            selectedSourceId == ContentSourceIds.LOCAL -> base.localComics.filter {
                it.sourceOpdsCatalogId == null || it.sourceOpdsCatalogId !in activeOpdsIds
            }
            else -> base.localComics
        }

        val profiles = (base.authState as? AuthState.Authenticated)?.profiles.orEmpty()
        val sourceLabels = base.sources.associate { source ->
            source.id to when (source) {
                is ContentSource.Local -> "Local"
                else -> source.displayName
            }
        }
        val showSourceBadges = selectedSourceId == null && (
            profiles.size > 1 ||
                (base.sources.any { it !is ContentSource.Local } && filteredLocalComics.isNotEmpty())
            )

        val kavitaContinueItems = visibleShelves.onDeck.map { series ->
            ContinueReadingItem.KavitaSeries(
                series = series,
                isDownloaded = (series.serverId to series.id) in base.downloadedSeriesKeys,
                sourceLabel = if (showSourceBadges) sourceLabels[ContentSourceIds.kavita(series.serverId)] else null,
            )
        }
        val localContinueItems = filteredLocalComics
            .asSequence()
            .filter { comic ->
                comic.currentPage > 0 && (comic.pageCount <= 1 || comic.currentPage < comic.pageCount - 1)
            }
            .sortedByDescending { it.lastOpenedAtEpochMs }
            .map { comic ->
                val bookSourceId = comic.sourceOpdsCatalogId
                    ?.takeIf { it in activeOpdsIds }
                    ?.let(ContentSourceIds::opds)
                    ?: ContentSourceIds.LOCAL
                ContinueReadingItem.LocalBook(
                    comic = comic,
                    sourceLabel = if (showSourceBadges) sourceLabels[bookSourceId] else null,
                )
            }
            .toList()

        HomeUiState(
            authState = base.authState,
            isOnline = base.isOnline,
            isLoading = sync.isLoading && !visibleShelves.hasAnyKavitaContent,
            isRefreshing = sync.isRefreshing,
            hasError = sync.hasError,
            serverProfiles = profiles,
            sources = base.sources,
            selectedSourceFilterId = selectedSourceId,
            selectedServerFilterId = selectedKavitaServerId,
            continueReading = kavitaContinueItems + localContinueItems,
            onDeck = visibleShelves.onDeck,
            recentlyUpdated = visibleShelves.recentlyUpdated,
            recentlyAdded = visibleShelves.recentlyAdded,
            wantToRead = visibleShelves.wantToRead,
            readingLists = visibleShelves.readingLists,
            collections = visibleShelves.collections,
            localComics = filteredLocalComics,
            downloadedSeriesKeys = base.downloadedSeriesKeys,
            quickLaunchingSeriesKey = launchingKey,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(
            authState = authRepository.authState.value,
            isOnline = networkMonitor.isOnline.value,
        ),
    )

    init {
        viewModelScope.launch {
            authRepository.authState
                .map { it.toSessionKey() }
                .distinctUntilChanged()
                .collectLatest { sessionKey ->
                    when (sessionKey) {
                        is SessionKey.Connected -> {
                            launchLoad(isRefresh = false, serverIds = sessionKey.activeServerIds)
                        }
                        SessionKey.SessionExpired -> Unit
                        SessionKey.NonConnected -> {
                            activeLoadJob?.cancel()
                            syncState.value = HomeSyncState()
                        }
                    }
                }
        }

        viewModelScope.launch {
            networkMonitor.isOnline
                .drop(1)
                .collect { isOnline ->
                    val currentAuth = authRepository.authState.value
                    val currentSync = syncState.value
                    if (isOnline &&
                        currentAuth is AuthState.Authenticated &&
                        currentSync.hasError &&
                        !currentSync.isRefreshing
                    ) {
                        val validIds = currentAuth.profiles
                            .filterNot { currentAuth.isExpired(it.id) }
                            .map { it.id }
                        if (validIds.isNotEmpty()) {
                            launchLoad(isRefresh = false, serverIds = validIds)
                        }
                    }
                }
        }
    }

    fun selectServerFilter(serverId: String?) {
        selectSourceFilter(serverId?.let(ContentSourceIds::kavita))
    }

    fun selectSourceFilter(sourceId: String?) {
        localSourceFilterFlow.value = sourceId
        settingsRepository?.let { repo ->
            viewModelScope.launch {
                repo.updatePreferences { it.copy(homeServerFilterId = sourceId) }
            }
        }
    }

    private fun resolveSourceFilter(savedFilter: String?, sources: List<ContentSource>): String? {
        if (savedFilter.isNullOrBlank()) return null
        if (sources.any { it.id == savedFilter }) return savedFilter
        // Backwards compatibility with legacy raw Kavita serverId values persisted before source unification
        val legacyKavitaId = ContentSourceIds.kavita(savedFilter)
        if (sources.any { it.id == legacyKavitaId }) return legacyKavitaId
        return null
    }

    fun refresh() {
        val currentAuth = authRepository.authState.value
        if (currentAuth !is AuthState.Authenticated) return
        val filterId = uiState.value.selectedServerFilterId
        val targetIds = currentAuth.profiles
            .filter { filterId == null || it.id == filterId }
            .filterNot { currentAuth.isExpired(it.id) }
            .map { it.id }
        if (targetIds.isEmpty()) return
        launchLoad(isRefresh = true, serverIds = targetIds)
    }

    fun quickLaunchSeries(serverId: String, seriesId: Int) {
        if (quickLaunchingSeriesKeyFlow.value != null) return
        viewModelScope.launch {
            quickLaunchingSeriesKeyFlow.value = serverId to seriesId
            try {
                libraryRepository.resolveQuickLaunchTarget(serverId, seriesId)
                    .onSuccess { target ->
                        if (target != null) {
                            _events.emit(
                                HomeEvent.OpenChapter(
                                    serverId = target.serverId,
                                    chapterId = target.chapterId,
                                    seriesId = target.seriesId,
                                    volumeId = target.volumeId,
                                    libraryId = target.libraryId,
                                ),
                            )
                        } else {
                            _events.emit(HomeEvent.QuickLaunchFailed)
                        }
                    }
                    .onFailure {
                        _events.emit(HomeEvent.QuickLaunchFailed)
                    }
            } finally {
                quickLaunchingSeriesKeyFlow.value = null
            }
        }
    }

    private fun launchLoad(isRefresh: Boolean, serverIds: List<String>) {
        activeLoadJob?.cancel()
        activeLoadJob = viewModelScope.launch {
            loadConnectedHome(isRefresh = isRefresh, serverIds = serverIds)
        }
    }

    private suspend fun loadConnectedHome(isRefresh: Boolean, serverIds: List<String>) {
        if (serverIds.isEmpty()) return
        syncState.value = HomeSyncState(
            isLoading = !isRefresh,
            isRefreshing = isRefresh,
            hasError = false,
        )

        coroutineScope {
            val allResults = serverIds.map { serverId ->
                async {
                    val onDeckDeferred = async { libraryRepository.getOnDeck(serverId) }
                    val recentlyUpdatedDeferred = async { libraryRepository.getRecentlyUpdated(serverId) }
                    val recentlyAddedDeferred = async { libraryRepository.getRecentlyAdded(serverId) }
                    val wantToReadDeferred = async { libraryRepository.getWantToRead(serverId) }
                    val readingListsDeferred = async { libraryRepository.getReadingLists(serverId) }
                    val collectionsDeferred = async { libraryRepository.getCollections(serverId) }

                    listOf(
                        onDeckDeferred.await(),
                        recentlyUpdatedDeferred.await(),
                        recentlyAddedDeferred.await(),
                        wantToReadDeferred.await(),
                        readingListsDeferred.await(),
                        collectionsDeferred.await(),
                    )
                }
            }.awaitAll().flatten()

            syncState.value = HomeSyncState(
                isLoading = false,
                isRefreshing = false,
                hasError = allResults.isNotEmpty() && allResults.all { it.isFailure },
            )
        }
    }

    private fun AuthState.toSessionKey(): SessionKey = when (this) {
        is AuthState.Authenticated -> {
            val connectedIds = profiles
                .filterNot { isExpired(it.id) }
                .map { it.id }
            if (connectedIds.isEmpty()) {
                SessionKey.SessionExpired
            } else {
                SessionKey.Connected(activeServerIds = connectedIds)
            }
        }
        AuthState.Loading,
        AuthState.LocalOnly,
        AuthState.Unauthenticated,
        -> SessionKey.NonConnected
    }

    private sealed interface SessionKey {
        data object NonConnected : SessionKey
        data object SessionExpired : SessionKey
        data class Connected(val activeServerIds: List<String>) : SessionKey
    }

    private data class HomeRawInputs(
        val authState: AuthState,
        val isOnline: Boolean,
        val localComics: List<LocalComic>,
        val downloadedSeriesKeys: Set<Pair<String, Int>>,
    )

    private data class HomeBaseState(
        val authState: AuthState,
        val isOnline: Boolean,
        val localComics: List<LocalComic>,
        val downloadedSeriesKeys: Set<Pair<String, Int>>,
        val sources: List<ContentSource>,
        val selectedSourceFilterId: String?,
    )

    private data class HomeShelvesSnapshot(
        val onDeck: List<Series> = emptyList(),
        val recentlyUpdated: List<Series> = emptyList(),
        val recentlyAdded: List<Series> = emptyList(),
        val wantToRead: List<Series> = emptyList(),
        val readingLists: List<ReadingList> = emptyList(),
        val collections: List<Collection> = emptyList(),
    ) {
        val hasAnyKavitaContent: Boolean
            get() = onDeck.isNotEmpty() ||
                recentlyUpdated.isNotEmpty() ||
                recentlyAdded.isNotEmpty() ||
                wantToRead.isNotEmpty() ||
                readingLists.isNotEmpty() ||
                collections.isNotEmpty()
    }

    private data class HomeSyncState(
        val isLoading: Boolean = false,
        val isRefreshing: Boolean = false,
        val hasError: Boolean = false,
    )
}
