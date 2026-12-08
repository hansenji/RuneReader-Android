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

    private val contentState = MutableStateFlow(HomeContentState())
    private val quickLaunchingSeriesIdFlow = MutableStateFlow<Int?>(null)
    private var activeLoadJob: Job? = null

    private val _events = MutableSharedFlow<HomeEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<HomeEvent> = _events.asSharedFlow()

    val uiState: StateFlow<HomeUiState> = combine(
        authRepository.authState,
        networkMonitor.isOnline,
        localComicRepository.observeLocalComics(),
        offlineRepository.observePinnedChapters(),
        contentState,
    ) { authState, isOnline, localComics, pinnedChapters, content ->
        val downloadedSeriesIds = pinnedChapters
            .asSequence()
            .filter { it.status == DownloadStatus.DOWNLOADED }
            .map { it.seriesId }
            .toSet()

        HomeUiState(
            authState = authState,
            isOnline = isOnline,
            isLoading = content.isLoading,
            isRefreshing = content.isRefreshing,
            hasError = content.hasError,
            onDeck = content.onDeck,
            recentlyUpdated = content.recentlyUpdated,
            recentlyAdded = content.recentlyAdded,
            wantToRead = content.wantToRead,
            readingLists = content.readingLists,
            collections = content.collections,
            localComics = localComics,
            downloadedSeriesIds = downloadedSeriesIds,
        )
    }.combine(quickLaunchingSeriesIdFlow) { state, launchingId ->
        state.copy(quickLaunchingSeriesId = launchingId)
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
                            contentState.value = HomeContentState()
                        }
                    }
                }
        }

        viewModelScope.launch {
            networkMonitor.isOnline
                .drop(1)
                .collect { isOnline ->
                    val currentAuth = authRepository.authState.value
                    val currentContent = contentState.value
                    if (isOnline &&
                        currentAuth is AuthState.Authenticated &&
                        !currentAuth.sessionExpired &&
                        currentContent.hasError &&
                        !currentContent.isRefreshing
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
                libraryRepository.getSeriesDetail(seriesId)
                    .onSuccess { detail ->
                        val chapter = detail.resolvePrimaryChapter()
                        if (chapter != null) {
                            _events.emit(
                                HomeEvent.OpenChapter(
                                    chapterId = chapter.id,
                                    seriesId = detail.series.id,
                                    volumeId = chapter.volumeId,
                                    libraryId = detail.series.libraryId,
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
        val previous = contentState.value
        contentState.value = previous.copy(
            isLoading = !isRefresh && !previous.hasAnyKavitaContent,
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

            val onDeckResult = onDeckDeferred.await()
            val recentlyUpdatedResult = recentlyUpdatedDeferred.await()
            val recentlyAddedResult = recentlyAddedDeferred.await()
            val wantToReadResult = wantToReadDeferred.await()
            val readingListsResult = readingListsDeferred.await()
            val collectionsResult = collectionsDeferred.await()

            val allFailed = listOf(
                onDeckResult,
                recentlyUpdatedResult,
                recentlyAddedResult,
                wantToReadResult,
                readingListsResult,
                collectionsResult,
            ).all { it.isFailure }

            contentState.value = HomeContentState(
                onDeck = onDeckResult.getOrElse { previous.onDeck },
                recentlyUpdated = recentlyUpdatedResult.getOrElse { previous.recentlyUpdated },
                recentlyAdded = recentlyAddedResult.getOrElse { previous.recentlyAdded },
                wantToRead = wantToReadResult.getOrElse { previous.wantToRead },
                readingLists = readingListsResult.getOrElse { previous.readingLists },
                collections = collectionsResult.getOrElse { previous.collections },
                isLoading = false,
                isRefreshing = false,
                hasError = allFailed,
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

    private data class HomeContentState(
        val onDeck: List<Series> = emptyList(),
        val recentlyUpdated: List<Series> = emptyList(),
        val recentlyAdded: List<Series> = emptyList(),
        val wantToRead: List<Series> = emptyList(),
        val readingLists: List<ReadingList> = emptyList(),
        val collections: List<Collection> = emptyList(),
        val isLoading: Boolean = false,
        val isRefreshing: Boolean = false,
        val hasError: Boolean = false,
    ) {
        val hasAnyKavitaContent: Boolean
            get() = onDeck.isNotEmpty() ||
                recentlyUpdated.isNotEmpty() ||
                recentlyAdded.isNotEmpty() ||
                wantToRead.isNotEmpty() ||
                readingLists.isNotEmpty() ||
                collections.isNotEmpty()
    }
}
