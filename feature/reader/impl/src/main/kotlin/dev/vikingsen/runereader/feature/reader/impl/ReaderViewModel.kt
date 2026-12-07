package dev.vikingsen.runereader.feature.reader.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.FitMode
import dev.vikingsen.runereader.core.model.PageSource
import dev.vikingsen.runereader.core.model.ReaderBackground
import dev.vikingsen.runereader.core.model.ReaderChapterInfo
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.model.ReaderScreenTimeout
import dev.vikingsen.runereader.core.model.ReaderSpread
import dev.vikingsen.runereader.core.model.ReadingProgress
import dev.vikingsen.runereader.core.model.SeriesReaderOverride
import dev.vikingsen.runereader.domain.repository.OfflineRepository
import dev.vikingsen.runereader.domain.repository.ReaderRepository
import dev.vikingsen.runereader.domain.repository.SettingsRepository
import dev.vikingsen.runereader.domain.usecase.ComputeReaderSpreadsUseCase
import dev.vikingsen.runereader.feature.reader.api.ChapterStartPosition
import dev.vikingsen.runereader.feature.reader.api.ReaderRoute
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock

internal class ReaderViewModel(
    private val route: ReaderRoute,
    private val readerRepository: ReaderRepository,
    private val offlineRepository: OfflineRepository,
    private val settingsRepository: SettingsRepository,
    private val computeReaderSpreadsUseCase: ComputeReaderSpreadsUseCase,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : ViewModel() {

    private data class InternalState(
        val isLoading: Boolean = true,
        val errorMessage: String? = null,
        val chapterInfo: ReaderChapterInfo? = null,
        val currentPage: Int = 0,
        val basePreferences: AppPreferences = AppPreferences(),
        val settings: ReaderSessionSettings = ReaderSessionSettings(),
        val seriesOverride: SeriesReaderOverride? = null,
        val isContainerWide: Boolean = false,
        val isHudVisible: Boolean = false,
        val isSettingsSheetVisible: Boolean = false,
        val showChapterTransitionBanner: Boolean = false,
        val hasUserEditedOverride: Boolean = false,
        val hasUserEditedSessionPrefs: Boolean = false,
    )

    private val internalState = MutableStateFlow(InternalState())
    private val resolvedPages = MutableStateFlow<Map<Int, PageSource>>(emptyMap())
    private val inFlightPages = mutableSetOf<Int>()
    private val overrideWriteMutex = Mutex()
    private var lastOverrideWriteJob: Job? = null
    private var loadJob: Job? = null
    private var isTransitioningChapter = false

    private val effectChannel = Channel<ReaderEffect>(Channel.BUFFERED)
    val effects: Flow<ReaderEffect> = effectChannel.receiveAsFlow()

    val uiState: StateFlow<ReaderUiState> = combine(
        internalState,
        resolvedPages,
    ) { state, pages ->
        state.toUiState(pages)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ReaderUiState.Loading,
    )

    init {
        loadChapter()
    }

    fun retry() {
        loadChapter()
    }

    fun onContainerSizeChanged(widthPx: Int, heightPx: Int) {
        val isWide = widthPx > 0 && heightPx > 0 && widthPx > heightPx
        internalState.update { state ->
            if (state.isContainerWide == isWide) {
                state
            } else {
                state.copy(isContainerWide = isWide)
            }
        }
    }

    fun toggleHud() {
        internalState.update { it.copy(isHudVisible = !it.isHudVisible) }
    }

    fun setHudVisible(visible: Boolean) {
        internalState.update { it.copy(isHudVisible = visible) }
    }

    fun setSettingsSheetVisible(visible: Boolean) {
        internalState.update { it.copy(isSettingsSheetVisible = visible) }
    }

    fun dismissChapterTransitionBanner() {
        internalState.update {
            if (it.showChapterTransitionBanner) it.copy(showChapterTransitionBanner = false) else it
        }
    }

    fun cycleReadingMode() {
        val current = internalState.value.settings.readerMode
        val next = when (current) {
            ReaderMode.LTR -> ReaderMode.RTL
            ReaderMode.RTL -> ReaderMode.VERTICAL
            ReaderMode.VERTICAL -> ReaderMode.LTR
        }
        setReaderMode(next)
    }

    fun setReaderMode(mode: ReaderMode) {
        updateSeriesOverride { it.copy(readerMode = mode) }
    }

    fun setDoublePageMode(mode: DoublePageMode) {
        updateSeriesOverride { it.copy(doublePageMode = mode) }
    }

    fun setCoverOffsetEnabled(enabled: Boolean) {
        updateSeriesOverride { it.copy(coverOffsetEnabled = enabled) }
    }

    fun setFitMode(mode: FitMode) {
        updateSeriesOverride { it.copy(fitMode = mode) }
    }

    fun resetSeriesOverrides() {
        var targetToClear: Pair<Int?, Long?>? = null
        internalState.update { state ->
            val target = resolveOverrideTarget(state.chapterInfo)
            if (target.first != null || target.second != null) {
                targetToClear = target
            }
            state.copy(
                seriesOverride = null,
                hasUserEditedOverride = true,
                settings = resolveSessionSettings(
                    prefs = state.basePreferences,
                    detectedReaderMode = state.chapterInfo?.detectedReaderMode,
                    override = null,
                    existingSettings = state.settings,
                    preserveSessionPrefs = true,
                ),
            )
        }
        targetToClear?.let { (seriesId, localComicId) ->
            enqueueOverrideWrite {
                readerRepository.clearSeriesReaderOverride(
                    seriesId = seriesId,
                    localComicId = localComicId,
                )
            }
        }
    }

    fun setBackground(background: ReaderBackground) {
        internalState.update { state ->
            state.copy(
                settings = state.settings.copy(background = background),
                hasUserEditedSessionPrefs = true,
            )
        }
    }

    fun setScreenTimeout(timeout: ReaderScreenTimeout) {
        internalState.update { state ->
            state.copy(
                settings = state.settings.copy(screenTimeout = timeout),
                hasUserEditedSessionPrefs = true,
            )
        }
    }

    fun setVolumeKeysEnabled(enabled: Boolean) {
        internalState.update { state ->
            state.copy(
                settings = state.settings.copy(volumeKeysEnabled = enabled),
                hasUserEditedSessionPrefs = true,
            )
        }
    }

    fun setShowPageCounterWhenHudHidden(enabled: Boolean) {
        internalState.update { state ->
            state.copy(
                settings = state.settings.copy(showPageCounterWhenHudHidden = enabled),
                hasUserEditedSessionPrefs = true,
            )
        }
    }

    fun onSpreadSelected(spreadIndex: Int) {
        val state = internalState.value
        val info = state.chapterInfo ?: return
        val spreads = computeSpreads(info, state.settings, state.isContainerWide)
        if (spreadIndex !in spreads.indices) return
        val targetSpread = spreads[spreadIndex]
        val currentSpreadIndex = computeReaderSpreadsUseCase.spreadIndexForPage(spreads, state.currentPage)
        if (spreadIndex == currentSpreadIndex) return

        val targetPage = targetSpread.primaryPageIndex
        internalState.update {
            it.copy(currentPage = targetPage)
        }
        onActivePageChanged(info, targetPage, targetSpread)
    }

    fun goToPage(pageIndex: Int) {
        val state = internalState.value
        val info = state.chapterInfo ?: return
        if (info.pageCount <= 0) return
        val clamped = pageIndex.coerceIn(0, info.pageCount - 1)
        val spreads = computeSpreads(info, state.settings, state.isContainerWide)
        val spreadIdx = computeReaderSpreadsUseCase.spreadIndexForPage(spreads, clamped)
        val spread = spreads.getOrNull(spreadIdx)

        internalState.update {
            it.copy(currentPage = clamped)
        }
        onActivePageChanged(info, clamped, spread)
    }

    fun onVerticalVisiblePageChanged(pageIndex: Int) {
        val state = internalState.value
        val info = state.chapterInfo ?: return
        if (info.pageCount <= 0) return
        val clamped = pageIndex.coerceIn(0, info.pageCount - 1)
        if (clamped == state.currentPage) return

        internalState.update {
            it.copy(currentPage = clamped)
        }
        onActivePageChanged(info, clamped, ReaderSpread.Single(clamped))
    }

    fun nextPage() {
        val state = internalState.value
        val info = state.chapterInfo ?: return
        val spreads = computeSpreads(info, state.settings, state.isContainerWide)
        if (spreads.isEmpty()) return

        val currentSpreadIdx = computeReaderSpreadsUseCase.spreadIndexForPage(spreads, state.currentPage)
        if (currentSpreadIdx < spreads.lastIndex) {
            onSpreadSelected(currentSpreadIdx + 1)
        } else if (info.nextChapterId != null) {
            autoAdvanceToNextChapter()
        }
    }

    fun previousPage() {
        val state = internalState.value
        val info = state.chapterInfo ?: return
        val spreads = computeSpreads(info, state.settings, state.isContainerWide)
        if (spreads.isEmpty()) return

        val currentSpreadIdx = computeReaderSpreadsUseCase.spreadIndexForPage(spreads, state.currentPage)
        if (currentSpreadIdx > 0) {
            onSpreadSelected(currentSpreadIdx - 1)
        } else if (info.prevChapterId != null) {
            autoAdvanceToPreviousChapter()
        }
    }

    fun autoAdvanceToNextChapter() {
        openNextChapter(
            startPosition = ChapterStartPosition.FIRST_PAGE,
            showTransitionBanner = true,
            markCompleted = true,
        )
    }

    fun autoAdvanceToPreviousChapter() {
        openPreviousChapter(
            startPosition = ChapterStartPosition.LAST_PAGE,
            showTransitionBanner = true,
        )
    }

    fun openNextChapter(
        startPosition: ChapterStartPosition = ChapterStartPosition.RESUME,
        showTransitionBanner: Boolean = false,
        markCompleted: Boolean = false,
    ) {
        val state = internalState.value
        val info = state.chapterInfo ?: return
        val nextId = info.nextChapterId ?: return
        if (isTransitioningChapter) return
        isTransitioningChapter = true
        viewModelScope.launch {
            lastOverrideWriteJob?.join()
            saveProgressInternal(state, immediate = true, forceCompleted = markCompleted)
            effectChannel.send(
                ReaderEffect.OpenChapter(
                    chapterId = nextId,
                    seriesId = info.seriesId,
                    volumeId = info.volumeId,
                    libraryId = info.libraryId,
                    startPosition = startPosition,
                    showTransitionBanner = showTransitionBanner,
                ),
            )
        }
    }

    fun openPreviousChapter(
        startPosition: ChapterStartPosition = ChapterStartPosition.RESUME,
        showTransitionBanner: Boolean = false,
    ) {
        val state = internalState.value
        val info = state.chapterInfo ?: return
        val prevId = info.prevChapterId ?: return
        if (isTransitioningChapter) return
        isTransitioningChapter = true
        viewModelScope.launch {
            lastOverrideWriteJob?.join()
            saveProgressInternal(state, immediate = true)
            effectChannel.send(
                ReaderEffect.OpenChapter(
                    chapterId = prevId,
                    seriesId = info.seriesId,
                    volumeId = info.volumeId,
                    libraryId = info.libraryId,
                    startPosition = startPosition,
                    showTransitionBanner = showTransitionBanner,
                ),
            )
        }
    }

    fun navigateBack() {
        val state = internalState.value
        viewModelScope.launch {
            lastOverrideWriteJob?.join()
            saveProgressInternal(state, immediate = true)
            effectChannel.send(ReaderEffect.NavigateBack)
        }
    }

    fun onReaderStop() {
        if (isTransitioningChapter) return
        val state = internalState.value
        viewModelScope.launch {
            lastOverrideWriteJob?.join()
            saveProgressInternal(state, immediate = true)
        }
    }

    fun ensurePageResolved(pageIndex: Int) {
        val info = internalState.value.chapterInfo ?: return
        if (pageIndex !in 0 until info.pageCount) return
        val existing = resolvedPages.value[pageIndex]
        if (existing != null && existing !is PageSource.KavitaStream) return
        if (!inFlightPages.add(pageIndex)) return

        viewModelScope.launch {
            try {
                val source = readerRepository.resolvePage(info, pageIndex)
                if (source != existing) {
                    resolvedPages.update { current -> current + (pageIndex to source) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Handled gracefully by UI error placeholder on individual page
            } finally {
                inFlightPages.remove(pageIndex)
            }
        }
    }

    private fun loadChapter() {
        loadJob?.cancel()
        inFlightPages.clear()
        resolvedPages.value = emptyMap()
        isTransitioningChapter = false
        internalState.update {
            it.copy(
                isLoading = true,
                errorMessage = null,
                chapterInfo = null,
                showChapterTransitionBanner = false,
            )
        }

        loadJob = viewModelScope.launch {
            val prefs = runCatching { settingsRepository.observePreferences().first() }
                .getOrDefault(AppPreferences())

            internalState.update { state ->
                val resolved = resolveSessionSettings(
                    prefs = prefs,
                    detectedReaderMode = state.chapterInfo?.detectedReaderMode,
                    override = if (state.hasUserEditedOverride) state.seriesOverride else null,
                    existingSettings = state.settings,
                    preserveSessionPrefs = state.hasUserEditedSessionPrefs,
                )
                state.copy(
                    basePreferences = prefs,
                    settings = resolved,
                )
            }

            val result = when (route) {
                is ReaderRoute.KavitaChapter -> readerRepository.loadKavitaChapter(
                    chapterId = route.chapterId,
                    seriesId = route.seriesId,
                    volumeId = route.volumeId,
                    libraryId = route.libraryId,
                )
                is ReaderRoute.LocalComic -> readerRepository.loadLocalComic(
                    localComicId = route.localComicId,
                )
            }

            result.fold(
                onSuccess = { info ->
                    if (!info.format.isComicReadable || info.pageCount <= 0) {
                        internalState.update {
                            it.copy(
                                isLoading = false,
                                chapterInfo = info,
                                errorMessage = null,
                            )
                        }
                        return@fold
                    }

                    val kavitaRoute = route as? ReaderRoute.KavitaChapter
                    val startPosition = kavitaRoute?.startPosition ?: ChapterStartPosition.RESUME
                    val startPage = when (startPosition) {
                        ChapterStartPosition.FIRST_PAGE -> 0
                        ChapterStartPosition.LAST_PAGE -> info.pageCount - 1
                        ChapterStartPosition.RESUME -> {
                            val savedProgress = runCatching {
                                readerRepository.observeProgress(
                                    chapterId = if (info.isLocal) null else info.chapterId,
                                    localComicId = info.localComicId,
                                ).firstOrNull()
                            }.getOrNull()
                            (savedProgress?.pageNum ?: 0).coerceIn(0, info.pageCount - 1)
                        }
                    }
                    val persistedOverride = if (internalState.value.hasUserEditedOverride) {
                        internalState.value.seriesOverride
                    } else {
                        runCatching {
                            readerRepository.getSeriesReaderOverride(
                                seriesId = if (info.isLocal) null else info.seriesId.takeIf { it > 0 },
                                localComicId = info.localComicId,
                            )
                        }.getOrNull()
                    }
                    internalState.update { state ->
                        val activeOverride = if (state.hasUserEditedOverride) {
                            state.seriesOverride
                        } else {
                            persistedOverride
                        }
                        val resolvedSettings = resolveSessionSettings(
                            prefs = state.basePreferences,
                            detectedReaderMode = info.detectedReaderMode,
                            override = activeOverride,
                            existingSettings = state.settings,
                            preserveSessionPrefs = state.hasUserEditedSessionPrefs,
                        )
                        state.copy(
                            isLoading = false,
                            chapterInfo = info,
                            currentPage = startPage,
                            seriesOverride = activeOverride,
                            settings = resolvedSettings,
                            errorMessage = null,
                            showChapterTransitionBanner = kavitaRoute?.showTransitionBanner == true,
                        )
                    }
                    val currentState = internalState.value
                    val spreads = computeSpreads(info, currentState.settings, currentState.isContainerWide)
                    val startSpread = spreads.getOrNull(
                        computeReaderSpreadsUseCase.spreadIndexForPage(spreads, startPage),
                    )
                    resolveAround(info, startPage, startSpread)
                    offlineRepository.startPrefetch(info, startPage)
                },
                onFailure = { throwable ->
                    internalState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = throwable.message,
                        )
                    }
                },
            )
        }
    }

    private fun onActivePageChanged(
        info: ReaderChapterInfo,
        pageIndex: Int,
        spread: ReaderSpread?,
    ) {
        resolveAround(info, pageIndex, spread)
        offlineRepository.startPrefetch(info, pageIndex)
        val state = internalState.value
        viewModelScope.launch {
            saveProgressInternal(state, immediate = false, overrideSpread = spread)
        }
    }

    private fun resolveAround(
        info: ReaderChapterInfo,
        centerPage: Int,
        spread: ReaderSpread?,
    ) {
        val pagesToResolve = buildSet {
            if (spread is ReaderSpread.Double) {
                add(spread.leadingPageIndex)
                add(spread.trailingPageIndex)
            }
            val start = (centerPage - PRE_RESOLVE_BEHIND).coerceAtLeast(0)
            val end = (centerPage + PRE_RESOLVE_AHEAD).coerceAtMost(info.pageCount - 1)
            for (idx in start..end) {
                add(idx)
            }
        }
        pagesToResolve.forEach(::ensurePageResolved)
    }

    private suspend fun saveProgressInternal(
        state: InternalState,
        immediate: Boolean,
        overrideSpread: ReaderSpread? = null,
        forceCompleted: Boolean = false,
    ) {
        val info = state.chapterInfo ?: return
        if (!info.format.isComicReadable || info.pageCount <= 0) return

        val spreads = computeSpreads(info, state.settings, state.isContainerWide)
        val spread = overrideSpread ?: spreads.getOrNull(
            computeReaderSpreadsUseCase.spreadIndexForPage(spreads, state.currentPage),
        )
        val isCompleted = forceCompleted ||
            state.currentPage >= info.pageCount - 1 ||
            (spread is ReaderSpread.Double && spread.trailingPageIndex >= info.pageCount - 1)
        val savedPageNum = if (forceCompleted) {
            maxOf(state.currentPage, info.pageCount - 1)
        } else {
            state.currentPage
        }

        val progress = ReadingProgress(
            id = if (info.isLocal) {
                "local_${info.localComicId}"
            } else {
                "kavita_${info.chapterId}"
            },
            chapterId = if (info.isLocal) null else info.chapterId,
            localComicId = info.localComicId,
            seriesId = info.seriesId.takeIf { it > 0 },
            volumeId = info.volumeId.takeIf { it > 0 },
            libraryId = info.libraryId.takeIf { it > 0 },
            pageNum = savedPageNum,
            totalPages = info.pageCount,
            updatedAtEpochMs = clock(),
            isDirty = !info.isLocal,
            isCompleted = isCompleted,
        )
        readerRepository.saveProgress(progress, immediate = immediate || isCompleted)
    }

    private fun InternalState.toUiState(pages: Map<Int, PageSource>): ReaderUiState {
        if (isLoading) return ReaderUiState.Loading
        val info = chapterInfo ?: return ReaderUiState.Error(errorMessage)
        if (!info.format.isComicReadable) {
            return ReaderUiState.UnsupportedFormat(
                seriesName = info.seriesName,
                chapterTitle = info.chapterTitle,
                format = info.format,
            )
        }
        if (info.pageCount <= 0) {
            return ReaderUiState.Empty(
                seriesName = info.seriesName,
                chapterTitle = info.chapterTitle,
            )
        }

        val doubleActive = computeDoublePageActive(
            readerMode = settings.readerMode,
            doublePageMode = settings.doublePageMode,
            isContainerWide = isContainerWide,
        )
        val spreads = computeSpreads(info, settings, isContainerWide)
        val clampedPage = currentPage.coerceIn(0, info.pageCount - 1)
        val spreadIndex = computeReaderSpreadsUseCase.spreadIndexForPage(spreads, clampedPage)

        return ReaderUiState.Reading(
            chapterInfo = info,
            spreads = spreads,
            currentPage = clampedPage,
            currentSpreadIndex = spreadIndex,
            settings = settings,
            hasSeriesOverrides = seriesOverride?.hasAnyOverride == true,
            isDoublePageActive = doubleActive,
            isHudVisible = isHudVisible,
            isSettingsSheetVisible = isSettingsSheetVisible,
            resolvedPages = pages,
            showChapterTransitionBanner = showChapterTransitionBanner,
        )
    }

    private fun updateSeriesOverride(
        transform: (SeriesReaderOverride) -> SeriesReaderOverride,
    ) {
        var toPersist: SeriesReaderOverride? = null
        internalState.update { state ->
            val (seriesId, localComicId) = resolveOverrideTarget(state.chapterInfo)
            val overrideId = when {
                seriesId != null -> "kavita_series_$seriesId"
                localComicId != null -> "local_$localComicId"
                else -> ""
            }
            val base = state.seriesOverride ?: SeriesReaderOverride(
                id = overrideId,
                seriesId = seriesId,
                localComicId = localComicId,
            )
            val updated = transform(base).copy(
                id = overrideId,
                seriesId = seriesId,
                localComicId = localComicId,
                updatedAtEpochMs = clock(),
            )
            if (seriesId != null || localComicId != null) {
                toPersist = updated
            }
            state.copy(
                seriesOverride = updated,
                hasUserEditedOverride = true,
                settings = resolveSessionSettings(
                    prefs = state.basePreferences,
                    detectedReaderMode = state.chapterInfo?.detectedReaderMode,
                    override = updated,
                    existingSettings = state.settings,
                    preserveSessionPrefs = true,
                ),
            )
        }
        toPersist?.let { overrideToSave ->
            enqueueOverrideWrite {
                readerRepository.saveSeriesReaderOverride(overrideToSave)
            }
        }
    }

    private fun resolveOverrideTarget(info: ReaderChapterInfo?): Pair<Int?, Long?> = when {
        info != null && info.isLocal -> null to info.localComicId
        info != null && info.seriesId > 0 -> info.seriesId to null
        route is ReaderRoute.LocalComic -> null to route.localComicId
        route is ReaderRoute.KavitaChapter && route.seriesId > 0 -> route.seriesId to null
        else -> null to null
    }

    private fun enqueueOverrideWrite(block: suspend () -> Unit) {
        val previous = lastOverrideWriteJob
        lastOverrideWriteJob = viewModelScope.launch {
            previous?.join()
            overrideWriteMutex.withLock {
                try {
                    block()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    // Best-effort persistence; session state remains applied
                }
            }
        }
    }

    private fun resolveSessionSettings(
        prefs: AppPreferences,
        detectedReaderMode: ReaderMode?,
        override: SeriesReaderOverride?,
        existingSettings: ReaderSessionSettings,
        preserveSessionPrefs: Boolean,
    ): ReaderSessionSettings = ReaderSessionSettings(
        readerMode = override?.readerMode ?: detectedReaderMode ?: prefs.defaultReaderMode,
        fitMode = override?.fitMode ?: prefs.defaultFitMode,
        doublePageMode = override?.doublePageMode ?: prefs.defaultDoublePageMode,
        coverOffsetEnabled = override?.coverOffsetEnabled ?: prefs.coverOffsetEnabled,
        background = if (preserveSessionPrefs) existingSettings.background else prefs.readerBackground,
        screenTimeout = if (preserveSessionPrefs) existingSettings.screenTimeout else prefs.readerScreenTimeout,
        volumeKeysEnabled = if (preserveSessionPrefs) existingSettings.volumeKeysEnabled else prefs.volumeKeysEnabled,
        showPageCounterWhenHudHidden = if (preserveSessionPrefs) {
            existingSettings.showPageCounterWhenHudHidden
        } else {
            prefs.showPageCounterWhenHudHidden
        },
    )

    private fun computeSpreads(
        info: ReaderChapterInfo,
        settings: ReaderSessionSettings,
        isContainerWide: Boolean,
    ): List<ReaderSpread> = computeReaderSpreadsUseCase(
        pageCount = info.pageCount,
        dimensions = info.pageDimensions,
        readerMode = settings.readerMode,
        doublePageActive = computeDoublePageActive(
            readerMode = settings.readerMode,
            doublePageMode = settings.doublePageMode,
            isContainerWide = isContainerWide,
        ),
        coverOffsetEnabled = settings.coverOffsetEnabled,
        doublePairs = info.doublePairs,
    )

    private fun computeDoublePageActive(
        readerMode: ReaderMode,
        doublePageMode: DoublePageMode,
        isContainerWide: Boolean,
    ): Boolean {
        if (readerMode == ReaderMode.VERTICAL) return false
        return when (doublePageMode) {
            DoublePageMode.AUTO -> isContainerWide
            DoublePageMode.ALWAYS -> true
            DoublePageMode.OFF -> false
        }
    }

    companion object {
        private const val PRE_RESOLVE_BEHIND = 2
        private const val PRE_RESOLVE_AHEAD = 5
    }
}
