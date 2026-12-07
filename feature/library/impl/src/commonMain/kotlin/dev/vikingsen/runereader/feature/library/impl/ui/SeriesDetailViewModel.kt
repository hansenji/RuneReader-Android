package dev.vikingsen.runereader.feature.library.impl.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.vikingsen.runereader.core.model.Chapter
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.PinnedChapterSummary
import dev.vikingsen.runereader.domain.model.SeriesDetail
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

enum class SeriesDetailTab {
    VOLUMES,
    CHAPTERS,
    SPECIALS,
}

@Immutable
data class SeriesDetailUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val detail: SeriesDetail? = null,
    val primaryChapter: Chapter? = null,
    val isOnline: Boolean = true,
    val hasError: Boolean = false,
    val selectedTab: SeriesDetailTab = SeriesDetailTab.VOLUMES,
    val isSynopsisExpanded: Boolean = false,
)

sealed interface SeriesDetailEvent {
    data object ActionFailed : SeriesDetailEvent
}

class SeriesDetailViewModel(
    private val seriesId: Int,
    private val libraryRepository: LibraryRepository,
    private val offlineRepository: OfflineRepository,
    private val settingsRepository: SettingsRepository,
    private val networkMonitor: NetworkMonitor,
) : ViewModel() {

    private val rawDetailFlow = MutableStateFlow<SeriesDetail?>(null)
    private val isLoadingFlow = MutableStateFlow(true)
    private val isRefreshingFlow = MutableStateFlow(false)
    private val hasErrorFlow = MutableStateFlow(false)
    private val selectedTabFlow = MutableStateFlow<SeriesDetailTab?>(null)
    private val synopsisExpandedFlow = MutableStateFlow(false)

    private val _events = MutableSharedFlow<SeriesDetailEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<SeriesDetailEvent> = _events.asSharedFlow()

    val downloadNotificationPromptShown: StateFlow<Boolean?> = settingsRepository.observePreferences()
        .map<_, Boolean?> { it.downloadNotificationPromptShown }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    private val statusBundleFlow = combine(
        isLoadingFlow,
        isRefreshingFlow,
        hasErrorFlow,
        selectedTabFlow,
        synopsisExpandedFlow,
    ) { isLoading, isRefreshing, hasError, selectedTab, isSynopsisExpanded ->
        DetailControlState(
            isLoading = isLoading,
            isRefreshing = isRefreshing,
            hasError = hasError,
            selectedTab = selectedTab,
            isSynopsisExpanded = isSynopsisExpanded,
        )
    }

    val uiState: StateFlow<SeriesDetailUiState> = combine(
        rawDetailFlow,
        offlineRepository.observeDownloadStates(),
        offlineRepository.observePinnedChapters(),
        networkMonitor.isOnline,
        statusBundleFlow,
    ) { rawDetail, downloadStates, pinnedChapters, isOnline, controls ->
        val pinnedByChapter = pinnedChapters.associateBy { it.chapterId }
        val mergedDetail = rawDetail?.let { mergeDownloads(it, downloadStates, pinnedByChapter) }
        val resolvedTab = controls.selectedTab ?: mergedDetail?.let { defaultTabFor(it) } ?: SeriesDetailTab.VOLUMES
        SeriesDetailUiState(
            isLoading = controls.isLoading,
            isRefreshing = controls.isRefreshing,
            detail = mergedDetail,
            primaryChapter = mergedDetail?.let { resolvePrimaryChapter(it) },
            isOnline = isOnline,
            hasError = controls.hasError && mergedDetail == null,
            selectedTab = resolvedTab,
            isSynopsisExpanded = controls.isSynopsisExpanded,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SeriesDetailUiState(),
    )

    init {
        loadDetail(isRefresh = false)
    }

    fun refresh() {
        loadDetail(isRefresh = true)
    }

    fun selectTab(tab: SeriesDetailTab) {
        selectedTabFlow.value = tab
    }

    fun toggleSynopsisExpanded() {
        synopsisExpandedFlow.value = !synopsisExpandedFlow.value
    }

    fun toggleWantToRead() {
        val current = rawDetailFlow.value?.series ?: return
        val newValue = !current.isWantToRead
        viewModelScope.launch {
            libraryRepository.setWantToRead(seriesId, newValue)
                .onSuccess {
                    rawDetailFlow.value = rawDetailFlow.value?.let { detail ->
                        detail.copy(series = detail.series.copy(isWantToRead = newValue))
                    }
                }
                .onFailure { _events.emit(SeriesDetailEvent.ActionFailed) }
        }
    }

    fun downloadSeries() {
        viewModelScope.launch {
            offlineRepository.pinSeries(seriesId)
                .onFailure { _events.emit(SeriesDetailEvent.ActionFailed) }
        }
    }

    fun removeSeriesDownload() {
        viewModelScope.launch {
            offlineRepository.removeSeriesDownload(seriesId)
        }
    }

    fun downloadVolume(volumeId: Int) {
        viewModelScope.launch {
            offlineRepository.pinVolume(volumeId = volumeId, seriesId = seriesId)
                .onFailure { _events.emit(SeriesDetailEvent.ActionFailed) }
        }
    }

    fun removeVolumeDownload(volumeId: Int) {
        viewModelScope.launch {
            offlineRepository.removeVolumeDownload(volumeId)
        }
    }

    fun downloadChapter(chapterId: Int, volumeId: Int) {
        viewModelScope.launch {
            offlineRepository.pinChapter(
                chapterId = chapterId,
                seriesId = seriesId,
                volumeId = volumeId,
            ).onFailure { _events.emit(SeriesDetailEvent.ActionFailed) }
        }
    }

    fun removeChapterDownload(chapterId: Int) {
        viewModelScope.launch {
            offlineRepository.removeChapterDownload(chapterId)
        }
    }

    fun cancelChapterDownload(chapterId: Int) {
        viewModelScope.launch {
            offlineRepository.cancelDownload(chapterId)
        }
    }

    fun markDownloadNotificationPromptShown() {
        viewModelScope.launch {
            settingsRepository.updatePreferences { it.copy(downloadNotificationPromptShown = true) }
        }
    }

    fun markSeriesRead(read: Boolean) {
        viewModelScope.launch {
            libraryRepository.markSeriesRead(seriesId, read)
                .onSuccess { loadDetail(isRefresh = true) }
                .onFailure { _events.emit(SeriesDetailEvent.ActionFailed) }
        }
    }

    fun markVolumeRead(volumeId: Int, read: Boolean) {
        viewModelScope.launch {
            libraryRepository.markVolumeRead(seriesId, volumeId, read)
                .onSuccess { loadDetail(isRefresh = true) }
                .onFailure { _events.emit(SeriesDetailEvent.ActionFailed) }
        }
    }

    fun markChapterRead(volumeId: Int, chapterId: Int, read: Boolean) {
        viewModelScope.launch {
            libraryRepository.markChapterRead(seriesId, volumeId, chapterId, read)
                .onSuccess { loadDetail(isRefresh = true) }
                .onFailure { _events.emit(SeriesDetailEvent.ActionFailed) }
        }
    }

    fun resetProgress(volumeId: Int? = null, chapterId: Int? = null) {
        viewModelScope.launch {
            libraryRepository.resetProgress(seriesId, volumeId, chapterId)
                .onSuccess { loadDetail(isRefresh = true) }
                .onFailure { _events.emit(SeriesDetailEvent.ActionFailed) }
        }
    }

    private fun loadDetail(isRefresh: Boolean) {
        viewModelScope.launch {
            if (isRefresh) {
                isRefreshingFlow.value = true
            } else {
                isLoadingFlow.value = true
            }
            hasErrorFlow.value = false
            try {
                libraryRepository.getSeriesDetail(seriesId)
                    .onSuccess { detail ->
                        rawDetailFlow.value = detail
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

    private fun mergeDownloads(
        detail: SeriesDetail,
        downloadStates: Map<Int, DownloadStatus>,
        pinnedByChapter: Map<Int, PinnedChapterSummary>,
    ): SeriesDetail {
        fun Chapter.withDownloadState(): Chapter {
            val status = downloadStates[id] ?: DownloadStatus.NOT_DOWNLOADED
            val dlPages = pinnedByChapter[id]?.downloadedPages ?: downloadedPages
            return copy(downloadStatus = status, downloadedPages = dlPages)
        }

        val updatedVolumes = detail.volumes.map { volume ->
            val updatedChapters = volume.chapters.map { it.withDownloadState() }
            volume.copy(
                chapters = updatedChapters,
                downloadStatus = aggregateStatuses(updatedChapters.map { it.downloadStatus }),
            )
        }
        val updatedChapters = detail.chapters.map { it.withDownloadState() }
        val updatedSpecials = detail.specials.map { it.withDownloadState() }
        val updatedStoryline = detail.storylineChapters.map { it.withDownloadState() }

        val allChapters = (updatedVolumes.flatMap { it.chapters } +
            updatedChapters + updatedSpecials + updatedStoryline).distinctBy { it.id }
        val seriesStatus = aggregateStatuses(allChapters.map { it.downloadStatus })

        return detail.copy(
            series = detail.series.copy(downloadStatus = seriesStatus),
            volumes = updatedVolumes,
            chapters = updatedChapters,
            specials = updatedSpecials,
            storylineChapters = updatedStoryline,
        )
    }

    private fun aggregateStatuses(statuses: List<DownloadStatus>): DownloadStatus {
        if (statuses.isEmpty()) return DownloadStatus.NOT_DOWNLOADED
        return when {
            statuses.any { it == DownloadStatus.DOWNLOADING } -> DownloadStatus.DOWNLOADING
            statuses.any { it == DownloadStatus.QUEUED } -> DownloadStatus.QUEUED
            statuses.all { it == DownloadStatus.DOWNLOADED } -> DownloadStatus.DOWNLOADED
            statuses.any { it == DownloadStatus.FAILED } -> DownloadStatus.FAILED
            else -> DownloadStatus.NOT_DOWNLOADED
        }
    }

    private fun defaultTabFor(detail: SeriesDetail): SeriesDetailTab = when {
        detail.volumes.isNotEmpty() -> SeriesDetailTab.VOLUMES
        detail.chapters.isNotEmpty() || detail.storylineChapters.isNotEmpty() -> SeriesDetailTab.CHAPTERS
        detail.specials.isNotEmpty() -> SeriesDetailTab.SPECIALS
        else -> SeriesDetailTab.VOLUMES
    }

    private fun resolvePrimaryChapter(detail: SeriesDetail): Chapter? {
        val ordered = buildList {
            detail.volumes.sortedBy { it.number }.forEach { vol ->
                addAll(vol.chapters.sortedBy { it.minNumber })
            }
            addAll(detail.chapters.sortedBy { it.minNumber })
            addAll(detail.storylineChapters.sortedBy { it.minNumber })
            addAll(detail.specials.sortedBy { it.minNumber })
        }.distinctBy { it.id }

        if (ordered.isEmpty()) return null
        return ordered.firstOrNull { it.pages > 0 && it.pagesRead in 1 until it.pages }
            ?: ordered.firstOrNull { it.pagesRead == 0 }
            ?: ordered.firstOrNull()
    }

    private data class DetailControlState(
        val isLoading: Boolean,
        val isRefreshing: Boolean,
        val hasError: Boolean,
        val selectedTab: SeriesDetailTab?,
        val isSynopsisExpanded: Boolean,
    )
}
