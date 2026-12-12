package dev.vikingsen.runereader.feature.home.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.Collection
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.ReadingList
import dev.vikingsen.runereader.core.model.Series
import dev.vikingsen.runereader.domain.network.NetworkMonitor
import dev.vikingsen.runereader.domain.repository.AuthRepository
import dev.vikingsen.runereader.domain.repository.LibraryRepository
import dev.vikingsen.runereader.domain.repository.LocalComicRepository
import dev.vikingsen.runereader.domain.repository.OfflineRepository
import dev.vikingsen.runereader.domain.repository.SettingsRepository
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
) : ViewModel() {

    private val syncState = MutableStateFlow(HomeSyncState())
    private val quickLaunchingSeriesKeyFlow = MutableStateFlow<Pair<String, Int>?>(null)
    private val localServerFilterFlow = MutableStateFlow<String?>(null)
    private var activeLoadJob: Job? = null

    private val _events = MutableSharedFlow<HomeEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<HomeEvent> = _events.asSharedFlow()

    private val selectedServerFilterFlow: Flow<String?> = combine(
        authRepository.authState,
        settingsRepository?.observePreferences()?.map { it.homeServerFilterId } ?: localServerFilterFlow,
    ) { authState, savedFilter ->
        val profiles = (authState as? AuthState.Authenticated)?.profiles.orEmpty()
        if (savedFilter != null && profiles.any { it.id == savedFilter }) savedFilter else null
    }.distinctUntilChanged()

    private val shelvesFlow: Flow<HomeShelvesSnapshot> = selectedServerFilterFlow.flatMapLatest { filterId ->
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

    val uiState: StateFlow<HomeUiState> = combine(
        combine(
            authRepository.authState,
            networkMonitor.isOnline,
            localComicRepository.observeLocalComics(),
            offlineRepository.observePinnedChapters(),
            selectedServerFilterFlow,
        ) { authState, isOnline, localComics, pinnedChapters, filterId ->
            HomeBaseState(
                authState = authState,
                isOnline = isOnline,
                localComics = localComics,
                downloadedSeriesKeys = pinnedChapters
                    .asSequence()
                    .filter { it.status == DownloadStatus.DOWNLOADED }
                    .map { it.serverId to it.seriesId }
                    .toSet(),
                selectedServerFilterId = filterId,
            )
        },
        shelvesFlow,
        syncState,
        quickLaunchingSeriesKeyFlow,
    ) { base, shelves, sync, launchingKey ->
        val visibleShelves = if (base.authState is AuthState.Authenticated) {
            shelves
        } else {
            HomeShelvesSnapshot()
        }
        val profiles = (base.authState as? AuthState.Authenticated)?.profiles.orEmpty()

        HomeUiState(
            authState = base.authState,
            isOnline = base.isOnline,
            isLoading = sync.isLoading && !visibleShelves.hasAnyKavitaContent,
            isRefreshing = sync.isRefreshing,
            hasError = sync.hasError,
            serverProfiles = profiles,
            selectedServerFilterId = base.selectedServerFilterId,
            onDeck = visibleShelves.onDeck,
            recentlyUpdated = visibleShelves.recentlyUpdated,
            recentlyAdded = visibleShelves.recentlyAdded,
            wantToRead = visibleShelves.wantToRead,
            readingLists = visibleShelves.readingLists,
            collections = visibleShelves.collections,
            localComics = base.localComics,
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
        localServerFilterFlow.value = serverId
        settingsRepository?.let { repo ->
            viewModelScope.launch {
                repo.updatePreferences { it.copy(homeServerFilterId = serverId) }
            }
        }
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

    private data class HomeBaseState(
        val authState: AuthState,
        val isOnline: Boolean,
        val localComics: List<dev.vikingsen.runereader.core.model.LocalComic>,
        val downloadedSeriesKeys: Set<Pair<String, Int>>,
        val selectedServerFilterId: String?,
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
