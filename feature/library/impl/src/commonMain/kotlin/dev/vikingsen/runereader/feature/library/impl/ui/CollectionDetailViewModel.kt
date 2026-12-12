package dev.vikingsen.runereader.feature.library.impl.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.Series
import dev.vikingsen.runereader.domain.network.NetworkMonitor
import dev.vikingsen.runereader.domain.repository.LibraryRepository
import dev.vikingsen.runereader.domain.repository.OfflineRepository
import dev.vikingsen.runereader.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class CollectionDetailUiState(
    val title: String = "",
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val series: List<Series> = emptyList(),
    val isOnline: Boolean = true,
    val hasError: Boolean = false,
)

sealed interface CollectionDetailEvent {
    data object ActionFailed : CollectionDetailEvent
}

class CollectionDetailViewModel(
    val serverId: String,
    private val collectionId: Int,
    private val title: String,
    private val libraryRepository: LibraryRepository,
    private val offlineRepository: OfflineRepository,
    private val settingsRepository: SettingsRepository,
    private val networkMonitor: NetworkMonitor,
) : ViewModel() {

    private val isLoadingFlow = MutableStateFlow(true)
    private val isRefreshingFlow = MutableStateFlow(false)
    private val hasErrorFlow = MutableStateFlow(false)

    private val _events = MutableSharedFlow<CollectionDetailEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<CollectionDetailEvent> = _events.asSharedFlow()

    val downloadNotificationPromptShown: StateFlow<Boolean?> = settingsRepository.observePreferences()
        .map<_, Boolean?> { it.downloadNotificationPromptShown }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    private val seriesDownloadStatusFlow = offlineRepository.observePinnedChapters().map { list ->
        list.filter { it.serverId == serverId }
            .groupBy { it.seriesId }.mapValues { (_, chapters) ->
            val statuses = chapters.map { it.status }
            when {
                statuses.any { it == DownloadStatus.DOWNLOADING } -> DownloadStatus.DOWNLOADING
                statuses.any { it == DownloadStatus.QUEUED } -> DownloadStatus.QUEUED
                statuses.any { it == DownloadStatus.DOWNLOADED } -> DownloadStatus.DOWNLOADED
                statuses.any { it == DownloadStatus.FAILED } -> DownloadStatus.FAILED
                else -> DownloadStatus.NOT_DOWNLOADED
            }
        }
    }

    val uiState: StateFlow<CollectionDetailUiState> = combine(
        libraryRepository.observeSeriesInCollection(serverId, collectionId),
        seriesDownloadStatusFlow,
        isLoadingFlow,
        isRefreshingFlow,
        combine(hasErrorFlow, networkMonitor.isOnline) { err, online -> err to online },
    ) { seriesList, statusMap, isLoading, isRefreshing, (hasError, isOnline) ->
        val merged = seriesList.map { series ->
            val status = statusMap[series.id] ?: series.downloadStatus
            if (status == series.downloadStatus) series else series.copy(downloadStatus = status)
        }
        CollectionDetailUiState(
            title = title,
            isLoading = isLoading && merged.isEmpty(),
            isRefreshing = isRefreshing,
            series = merged,
            isOnline = isOnline,
            hasError = hasError && merged.isEmpty(),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CollectionDetailUiState(title = title),
    )

    init {
        load(isRefresh = false)
    }

    fun refresh() {
        load(isRefresh = true)
    }

    fun toggleWantToRead(series: Series) {
        viewModelScope.launch {
            libraryRepository.setWantToRead(serverId, series.id, !series.isWantToRead)
                .onSuccess { load(isRefresh = true) }
                .onFailure { _events.emit(CollectionDetailEvent.ActionFailed) }
        }
    }

    fun markSeriesRead(seriesId: Int, read: Boolean) {
        viewModelScope.launch {
            libraryRepository.markSeriesRead(serverId, seriesId, read)
                .onSuccess { load(isRefresh = true) }
                .onFailure { _events.emit(CollectionDetailEvent.ActionFailed) }
        }
    }

    fun downloadSeries(seriesId: Int) {
        viewModelScope.launch {
            offlineRepository.pinSeries(serverId, seriesId)
                .onFailure { _events.emit(CollectionDetailEvent.ActionFailed) }
        }
    }

    fun markDownloadNotificationPromptShown() {
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(downloadNotificationPromptShown = true) }
        }
    }

    fun removeSeriesDownload(seriesId: Int) {
        viewModelScope.launch {
            offlineRepository.removeSeriesDownload(serverId, seriesId)
        }
    }

    fun resetSeriesProgress(seriesId: Int) {
        viewModelScope.launch {
            libraryRepository.resetProgress(serverId = serverId, seriesId = seriesId)
                .onSuccess { load(isRefresh = true) }
                .onFailure { _events.emit(CollectionDetailEvent.ActionFailed) }
        }
    }

    private fun load(isRefresh: Boolean) {
        viewModelScope.launch {
            if (isRefresh) {
                isRefreshingFlow.value = true
            } else {
                isLoadingFlow.value = true
            }
            hasErrorFlow.value = false
            try {
                libraryRepository.getSeriesInCollection(serverId, collectionId)
                    .onSuccess {
                        hasErrorFlow.value = false
                    }
                    .onFailure {
                        hasErrorFlow.value = true
                    }
            } finally {
                isLoadingFlow.value = false
                isRefreshingFlow.value = false
            }
        }
    }
}
