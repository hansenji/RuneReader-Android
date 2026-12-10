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
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HomeViewModel(
    private val authRepository: AuthRepository,
    private val libraryRepository: LibraryRepository,
    private val localComicRepository: LocalComicRepository,
    private val offlineRepository: OfflineRepository,
    private val networkMonitor: NetworkMonitor,
) : ViewModel() {

    private val syncState = MutableStateFlow(HomeSyncState())
    private val quickLaunchingSeriesIdFlow = MutableStateFlow<Int?>(null)
    private var activeLoadJob: Job? = null

    private val _events = MutableSharedFlow<HomeEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<HomeEvent> = _events.asSharedFlow()

    private val shelvesFlow: Flow<HomeShelvesSnapshot> = combine(
        combine(
            libraryRepository.observeOnDeck(),
            libraryRepository.observeRecentlyUpdated(),
            libraryRepository.observeRecentlyAdded(),
        ) { onDeck, recentlyUpdated, recentlyAdded ->
            Triple(onDeck, recentlyUpdated, recentlyAdded)
        },
        combine(
            libraryRepository.observeWantToRead(),
            libraryRepository.observeReadingLists(),
            libraryRepository.observeCollections(),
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

    val uiState: StateFlow<HomeUiState> = combine(
        combine(
            authRepository.authState,
            networkMonitor.isOnline,
            localComicRepository.observeLocalComics(),
            offlineRepository.observePinnedChapters(),
        ) { authState, isOnline, localComics, pinnedChapters ->
            HomeBaseState(
                authState = authState,
                isOnline = isOnline,
                localComics = localComics,
                downloadedSeriesIds = pinnedChapters
                    .asSequence()
                    .filter { it.status == DownloadStatus.DOWNLOADED }
                    .map { it.seriesId }
                    .toSet(),
            )
        },
        shelvesFlow,
        syncState,
        quickLaunchingSeriesIdFlow,
    ) { base, shelves, sync, launchingId ->
        val visibleShelves = if (base.authState is AuthState.Authenticated) {
            shelves
        } else {
            HomeShelvesSnapshot()
        }

        HomeUiState(
            authState = base.authState,
            isOnline = base.isOnline,
            isLoading = sync.isLoading && !visibleShelves.hasAnyKavitaContent,
            isRefreshing = sync.isRefreshing,
            hasError = sync.hasError,
            onDeck = visibleShelves.onDeck,
            recentlyUpdated = visibleShelves.recentlyUpdated,
            recentlyAdded = visibleShelves.recentlyAdded,
            wantToRead = visibleShelves.wantToRead,
            readingLists = visibleShelves.readingLists,
            collections = visibleShelves.collections,
            localComics = base.localComics,
            downloadedSeriesIds = base.downloadedSeriesIds,
            quickLaunchingSeriesId = launchingId,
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
                            launchLoad(isRefresh = false)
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
                        !currentAuth.sessionExpired &&
                        currentSync.hasError &&
                        !currentSync.isRefreshing
                    ) {
                        launchLoad(isRefresh = false)
                    }
                }
        }
    }

    fun refresh() {
        val currentAuth = authRepository.authState.value
        if (currentAuth !is AuthState.Authenticated || currentAuth.sessionExpired) {
            return
        }
        launchLoad(isRefresh = true)
    }

    fun quickLaunchSeries(seriesId: Int) {
        if (quickLaunchingSeriesIdFlow.value != null) return
        viewModelScope.launch {
            quickLaunchingSeriesIdFlow.value = seriesId
            try {
                libraryRepository.resolveQuickLaunchTarget(seriesId)
                    .onSuccess { target ->
                        if (target != null) {
                            _events.emit(
                                HomeEvent.OpenChapter(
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
                quickLaunchingSeriesIdFlow.value = null
            }
        }
    }

    private fun launchLoad(isRefresh: Boolean) {
        activeLoadJob?.cancel()
        activeLoadJob = viewModelScope.launch {
            loadConnectedHome(isRefresh = isRefresh)
        }
    }

    private suspend fun loadConnectedHome(isRefresh: Boolean) {
        syncState.value = HomeSyncState(
            isLoading = !isRefresh,
            isRefreshing = isRefresh,
            hasError = false,
        )

        coroutineScope {
            val onDeckDeferred = async { libraryRepository.getOnDeck() }
            val recentlyUpdatedDeferred = async { libraryRepository.getRecentlyUpdated() }
            val recentlyAddedDeferred = async { libraryRepository.getRecentlyAdded() }
            val wantToReadDeferred = async { libraryRepository.getWantToRead() }
            val readingListsDeferred = async { libraryRepository.getReadingLists() }
            val collectionsDeferred = async { libraryRepository.getCollections() }

            val results = listOf(
                onDeckDeferred.await(),
                recentlyUpdatedDeferred.await(),
                recentlyAddedDeferred.await(),
                wantToReadDeferred.await(),
                readingListsDeferred.await(),
                collectionsDeferred.await(),
            )

            syncState.value = HomeSyncState(
                isLoading = false,
                isRefreshing = false,
                hasError = results.all { it.isFailure },
            )
        }
    }

    private fun AuthState.toSessionKey(): SessionKey = when (this) {
        is AuthState.Authenticated -> if (sessionExpired) {
            SessionKey.SessionExpired
        } else {
            SessionKey.Connected(serverUrl = serverUrl, username = username)
        }
        AuthState.Loading,
        AuthState.LocalOnly,
        AuthState.Unauthenticated,
        -> SessionKey.NonConnected
    }

    private sealed interface SessionKey {
        data object NonConnected : SessionKey
        data object SessionExpired : SessionKey
        data class Connected(val serverUrl: String, val username: String) : SessionKey
    }

    private data class HomeBaseState(
        val authState: AuthState,
        val isOnline: Boolean,
        val localComics: List<dev.vikingsen.runereader.core.model.LocalComic>,
        val downloadedSeriesIds: Set<Int>,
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
