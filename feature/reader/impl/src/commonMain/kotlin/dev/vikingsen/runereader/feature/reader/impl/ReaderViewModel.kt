package dev.vikingsen.runereader.feature.reader.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.vikingsen.runereader.core.epub.EpubBlock
import dev.vikingsen.runereader.core.epub.EpubBook
import dev.vikingsen.runereader.core.epub.EpubChapterContent
import dev.vikingsen.runereader.core.epub.EpubDocumentParser
import dev.vikingsen.runereader.core.epub.EpubLocator
import dev.vikingsen.runereader.core.epub.EpubLocatorCodec
import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.EpubFontFamily
import dev.vikingsen.runereader.core.model.EpubLayoutMode
import dev.vikingsen.runereader.core.model.EpubTextAlign
import dev.vikingsen.runereader.core.model.EpubTheme
import dev.vikingsen.runereader.core.model.FitMode
import dev.vikingsen.runereader.core.model.GuidedViewMode
import dev.vikingsen.runereader.core.model.PageSource
import dev.vikingsen.runereader.core.model.ReaderBackground
import dev.vikingsen.runereader.core.model.ReaderChapterInfo
import dev.vikingsen.runereader.core.model.ReaderColorFilter
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.model.ReaderScreenTimeout
import dev.vikingsen.runereader.core.model.ReaderSpread
import dev.vikingsen.runereader.core.model.ReadingProgress
import dev.vikingsen.runereader.core.model.SeriesReaderOverride
import dev.vikingsen.runereader.core.model.TapZoneLayout
import dev.vikingsen.runereader.domain.repository.DictionaryRepository
import dev.vikingsen.runereader.domain.repository.KosyncRepository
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
    private val epubParser: EpubDocumentParser,
    private val kosyncRepository: KosyncRepository? = null,
    private val dictionaryRepository: DictionaryRepository? = null,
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
        // EPUB-specific state
        val epubBook: EpubBook? = null,
        val epubSpineIndex: Int = 0,
        val epubChapterContent: EpubChapterContent? = null,
        val isEpubChapterLoading: Boolean = false,
        val epubLocator: EpubLocator = EpubLocator(0, 0, 0),
        val epubCurrentBlock: EpubBlock? = null,
        val epubAtEndOfChapter: Boolean = false,
        val epubStartAtEnd: Boolean = false,
        val epubNavigationEventId: Long = 0L,
        val isEpubTocVisible: Boolean = false,
        val epubLightboxImage: EpubBlock.ImageBlock? = null,
        val epubFootnote: EpubFootnoteState? = null,
        val epubDictionaryLookup: EpubDictionaryLookupState? = null,
        val epubTransitionBanner: String? = null,
        val epubChapterErrorMessage: String? = null,
        val kosyncPrompt: KosyncSyncPrompt? = null,
    )

    private val internalState = MutableStateFlow(InternalState())
    private val resolvedPages = MutableStateFlow<Map<Int, PageSource>>(emptyMap())
    private val inFlightPages = mutableSetOf<Int>()
    private val overrideWriteMutex = Mutex()
    private var lastOverrideWriteJob: Job? = null
    private var loadJob: Job? = null
    private var epubChapterLoadJob: Job? = null
    private var epubDictionaryJob: Job? = null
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
            if (it.showChapterTransitionBanner || it.epubTransitionBanner != null) {
                it.copy(
                    showChapterTransitionBanner = false,
                    epubTransitionBanner = null,
                )
            } else {
                it
            }
        }
    }

    fun acceptKosyncPrompt() {
        val prompt = internalState.value.kosyncPrompt ?: return
        internalState.update { it.copy(kosyncPrompt = null) }
        if (prompt.isEpub) {
            selectEpubSpine(spineIndex = prompt.targetIndex, showTransitionBanner = false)
        } else {
            goToPage(prompt.targetIndex)
        }
    }

    fun dismissKosyncPrompt() {
        internalState.update { it.copy(kosyncPrompt = null) }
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

    fun setGuidedViewMode(mode: GuidedViewMode) {
        updateSeriesOverride { it.copy(guidedViewMode = mode) }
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
            val targetServerId = (route as? ReaderRoute.KavitaChapter)?.serverId
            enqueueOverrideWrite {
                readerRepository.clearSeriesReaderOverride(
                    serverId = targetServerId,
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

    // ---- Visual Reading Enhancement Global Updaters ----

    fun setAutoCropMargins(enabled: Boolean) {
        updateVisualPreference(
            updateSession = { it.copy(autoCropMargins = enabled) },
            updatePrefs = { it.copy(autoCropMargins = enabled) },
        )
    }

    fun setCustomBrightnessEnabled(enabled: Boolean) {
        updateVisualPreference(
            updateSession = { it.copy(customBrightnessEnabled = enabled) },
            updatePrefs = { it.copy(customBrightnessEnabled = enabled) },
        )
    }

    fun setCustomBrightness(brightness: Float) {
        val clamped = brightness.coerceIn(MIN_CUSTOM_BRIGHTNESS, MAX_CUSTOM_BRIGHTNESS)
        updateVisualPreference(
            updateSession = { it.copy(customBrightness = clamped) },
            updatePrefs = { it.copy(customBrightness = clamped) },
        )
    }

    fun setReaderColorFilter(filter: ReaderColorFilter) {
        updateVisualPreference(
            updateSession = { it.copy(colorFilter = filter) },
            updatePrefs = { it.copy(readerColorFilter = filter) },
        )
    }

    fun setReaderContrast(contrast: Float) {
        val clamped = (kotlin.math.round(contrast * 20f) / 20f)
            .coerceIn(MIN_READER_CONTRAST, MAX_READER_CONTRAST)
        updateVisualPreference(
            updateSession = { it.copy(contrast = clamped) },
            updatePrefs = { it.copy(readerContrast = clamped) },
        )
    }

    fun setTapZoneLayout(layout: TapZoneLayout) {
        updateVisualPreference(
            updateSession = { it.copy(tapZoneLayout = layout) },
            updatePrefs = { it.copy(tapZoneLayout = layout) },
        )
    }

    fun setInvertTapZones(invert: Boolean) {
        updateVisualPreference(
            updateSession = { it.copy(invertTapZones = invert) },
            updatePrefs = { it.copy(invertTapZones = invert) },
        )
    }

    fun setGuidedSpotlight(enabled: Boolean) {
        updateVisualPreference(
            updateSession = { it.copy(guidedSpotlight = enabled) },
            updatePrefs = { it.copy(guidedSpotlight = enabled) },
        )
    }

    private fun updateVisualPreference(
        updateSession: (ReaderSessionSettings) -> ReaderSessionSettings,
        updatePrefs: (AppPreferences) -> AppPreferences,
    ) {
        internalState.update { state ->
            state.copy(
                settings = updateSession(state.settings),
                basePreferences = updatePrefs(state.basePreferences),
                hasUserEditedSessionPrefs = true,
            )
        }
        viewModelScope.launch {
            runCatching { settingsRepository.updatePreferences(updatePrefs) }
        }
    }

    // ---- EPUB Global Preference Updaters ----

    fun setEpubFontFamily(fontFamily: EpubFontFamily) {
        updateEpubPreference { it.copy(epubFontFamily = fontFamily) }
    }

    fun setEpubFontSizeSp(fontSizeSp: Int) {
        val clamped = fontSizeSp.coerceIn(12, 32)
        updateEpubPreference { it.copy(epubFontSizeSp = clamped) }
    }

    fun setEpubLineHeight(multiplier: Float) {
        val clamped = (kotlin.math.round(multiplier * 10f) / 10f).coerceIn(1.2f, 2.0f)
        updateEpubPreference { it.copy(epubLineHeightMultiplier = clamped) }
    }

    fun setEpubHorizontalMarginDp(marginDp: Int) {
        val clamped = marginDp.coerceIn(8, 48)
        updateEpubPreference { it.copy(epubHorizontalMarginDp = clamped) }
    }

    fun setEpubTextAlign(textAlign: EpubTextAlign) {
        updateEpubPreference { it.copy(epubTextAlign = textAlign) }
    }

    fun setEpubTheme(theme: EpubTheme) {
        updateEpubPreference { it.copy(epubTheme = theme) }
    }

    fun setEpubLayoutMode(layoutMode: EpubLayoutMode) {
        updateEpubPreference { it.copy(epubLayoutMode = layoutMode) }
    }

    fun setEpubSpreadMode(spreadMode: DoublePageMode) {
        updateEpubPreference { it.copy(epubSpreadMode = spreadMode) }
    }

    private fun updateEpubPreference(transform: (AppPreferences) -> AppPreferences) {
        internalState.update { state ->
            state.copy(basePreferences = transform(state.basePreferences))
        }
        viewModelScope.launch {
            runCatching { settingsRepository.updatePreferences(transform) }
        }
    }

    // ---- EPUB Navigation & Interaction Actions ----

    fun setEpubTocVisible(visible: Boolean) {
        internalState.update { it.copy(isEpubTocVisible = visible) }
    }

    fun openEpubLightbox(image: EpubBlock.ImageBlock) {
        internalState.update { it.copy(epubLightboxImage = image) }
    }

    fun dismissEpubLightbox() {
        internalState.update { it.copy(epubLightboxImage = null) }
    }

    fun dismissEpubFootnote() {
        internalState.update { it.copy(epubFootnote = null) }
    }

    fun lookupEpubWord(word: String) {
        val cleaned = word.trim()
        if (cleaned.isEmpty()) return
        val repo = dictionaryRepository ?: return
        val currentState = internalState.value
        val bookLanguage = currentState.epubBook?.metadata?.language
        val autoOnlineFallback = currentState.basePreferences.dictionaryOnlineFallbackEnabled

        epubDictionaryJob?.cancel()
        internalState.update {
            it.copy(
                epubDictionaryLookup = EpubDictionaryLookupState(
                    queryWord = cleaned,
                    isLoadingOffline = true,
                ),
            )
        }

        epubDictionaryJob = viewModelScope.launch {
            val installed = runCatching { repo.observeInstalledDictionaries().first() }.getOrDefault(emptyList())
            val hasEnabled = installed.any { it.isEnabled }
            val offlineResults = runCatching {
                repo.lookupOffline(word = cleaned, bookLanguage = bookLanguage)
            }.getOrDefault(emptyList())

            internalState.update { state ->
                val current = state.epubDictionaryLookup
                if (current == null || current.queryWord != cleaned) return@update state
                state.copy(
                    epubDictionaryLookup = current.copy(
                        isLoadingOffline = false,
                        offlineResults = offlineResults,
                        selectedResultIndex = 0,
                        hasInstalledDictionaries = hasEnabled,
                    ),
                )
            }

            if (offlineResults.isEmpty() && autoOnlineFallback) {
                lookupActiveWordOnline()
            }
        }
    }

    fun selectEpubDictionaryResult(index: Int) {
        internalState.update { state ->
            val current = state.epubDictionaryLookup ?: return@update state
            if (index !in current.offlineResults.indices) return@update state
            state.copy(epubDictionaryLookup = current.copy(selectedResultIndex = index))
        }
    }

    fun lookupActiveWordOnline() {
        val repo = dictionaryRepository ?: return
        val currentState = internalState.value
        val lookup = currentState.epubDictionaryLookup ?: return
        val word = lookup.queryWord
        val bookLanguage = currentState.epubBook?.metadata?.language

        internalState.update { state ->
            val current = state.epubDictionaryLookup ?: return@update state
            state.copy(
                epubDictionaryLookup = current.copy(
                    isLoadingOnline = true,
                    onlineNotFound = false,
                    onlineError = null,
                ),
            )
        }

        epubDictionaryJob = viewModelScope.launch {
            val result = repo.lookupWiktionary(word = word, languageCode = bookLanguage)
            internalState.update { state ->
                val current = state.epubDictionaryLookup
                if (current == null || current.queryWord != word) return@update state
                result.fold(
                    onSuccess = { hit ->
                        state.copy(
                            epubDictionaryLookup = current.copy(
                                isLoadingOnline = false,
                                onlineResult = hit,
                                onlineNotFound = hit == null,
                                onlineError = null,
                            ),
                        )
                    },
                    onFailure = { err ->
                        state.copy(
                            epubDictionaryLookup = current.copy(
                                isLoadingOnline = false,
                                onlineNotFound = false,
                                onlineError = err.message ?: "Network error",
                            ),
                        )
                    },
                )
            }
        }
    }

    fun dismissEpubDictionary() {
        epubDictionaryJob?.cancel()
        epubDictionaryJob = null
        internalState.update { it.copy(epubDictionaryLookup = null) }
    }

    fun selectEpubSpine(
        spineIndex: Int,
        startAtEnd: Boolean = false,
        anchorId: String? = null,
        showTransitionBanner: Boolean = false,
    ) {
        val state = internalState.value
        val book = state.epubBook ?: return
        if (book.spine.isEmpty()) return
        val clamped = spineIndex.coerceIn(0, book.spine.lastIndex)

        epubChapterLoadJob?.cancel()
        internalState.update {
            it.copy(
                epubSpineIndex = clamped,
                isEpubChapterLoading = true,
                isEpubTocVisible = false,
                epubLightboxImage = null,
                epubFootnote = null,
                epubChapterErrorMessage = null,
                epubStartAtEnd = startAtEnd,
                epubAtEndOfChapter = startAtEnd,
            )
        }

        epubChapterLoadJob = viewModelScope.launch {
            val result = epubParser.loadChapter(book, clamped)
            result.fold(
                onSuccess = { chapter ->
                    val targetBlockIndex = when {
                        anchorId != null -> chapter.anchorToBlockIndex[anchorId]
                            ?: chapter.blocks.firstOrNull { it.elementId == anchorId }?.blockIndex
                            ?: 0
                        startAtEnd -> chapter.blocks.lastOrNull()?.blockIndex ?: 0
                        else -> 0
                    }
                    val targetBlock = chapter.blocks.firstOrNull { it.blockIndex == targetBlockIndex }
                        ?: chapter.blocks.firstOrNull()
                    val newLocator = EpubLocator(
                        spineIndex = clamped,
                        blockIndex = targetBlockIndex,
                        charOffset = 0,
                    )
                    val banner = if (showTransitionBanner) {
                        chapter.title?.takeIf { it.isNotBlank() }
                            ?: book.spine.getOrNull(clamped)?.title?.takeIf { it.isNotBlank() }
                    } else {
                        null
                    }
                    internalState.update { current ->
                        current.copy(
                            epubSpineIndex = clamped,
                            epubChapterContent = chapter,
                            isEpubChapterLoading = false,
                            epubLocator = newLocator,
                            epubCurrentBlock = targetBlock,
                            epubAtEndOfChapter = startAtEnd,
                            epubStartAtEnd = startAtEnd,
                            epubNavigationEventId = current.epubNavigationEventId + 1L,
                            epubTransitionBanner = banner,
                            epubChapterErrorMessage = null,
                        )
                    }
                    saveProgressInternal(internalState.value, immediate = false)
                    prefetchAdjacentEpubChapters(book, clamped)
                },
                onFailure = { throwable ->
                    internalState.update { current ->
                        current.copy(
                            isEpubChapterLoading = false,
                            epubChapterErrorMessage = throwable.message ?: "Failed to load chapter",
                        )
                    }
                },
            )
        }
    }

    private fun prefetchAdjacentEpubChapters(book: EpubBook, currentSpineIndex: Int) {
        val nextIdx = currentSpineIndex + 1
        if (nextIdx in book.spine.indices) {
            viewModelScope.launch {
                epubParser.loadChapter(book, nextIdx)
            }
        }
        val prevIdx = currentSpineIndex - 1
        if (prevIdx in book.spine.indices) {
            viewModelScope.launch {
                epubParser.loadChapter(book, prevIdx)
            }
        }
    }

    fun onEpubLocatorChanged(
        blockIndex: Int,
        charOffset: Int,
        currentBlock: EpubBlock? = null,
        atEndOfChapter: Boolean = false,
    ) {
        val state = internalState.value
        val book = state.epubBook ?: return
        val newLocator = EpubLocator(
            spineIndex = state.epubSpineIndex,
            blockIndex = blockIndex.coerceAtLeast(0),
            charOffset = charOffset.coerceAtLeast(0),
        )
        val resolvedBlock = currentBlock
            ?: state.epubChapterContent?.blocks?.firstOrNull { it.blockIndex == blockIndex }
        if (
            state.epubLocator == newLocator &&
            state.epubAtEndOfChapter == atEndOfChapter &&
            !state.epubStartAtEnd
        ) {
            return
        }
        internalState.update { current ->
            current.copy(
                epubLocator = newLocator,
                epubCurrentBlock = resolvedBlock,
                epubAtEndOfChapter = atEndOfChapter,
                epubStartAtEnd = false,
            )
        }
        val isBookEnd = state.epubSpineIndex >= book.spine.lastIndex && atEndOfChapter
        viewModelScope.launch {
            saveProgressInternal(internalState.value, immediate = isBookEnd)
        }
    }

    fun nextEpubSpineChapter() {
        val state = internalState.value
        val book = state.epubBook ?: return
        val info = state.chapterInfo ?: return
        if (state.epubSpineIndex < book.spine.lastIndex) {
            selectEpubSpine(
                spineIndex = state.epubSpineIndex + 1,
                startAtEnd = false,
                showTransitionBanner = true,
            )
        } else if (info.nextChapterId != null) {
            autoAdvanceToNextChapter()
        }
    }

    fun previousEpubSpineChapter() {
        val state = internalState.value
        val book = state.epubBook ?: return
        val info = state.chapterInfo ?: return
        if (state.epubSpineIndex > 0) {
            selectEpubSpine(
                spineIndex = state.epubSpineIndex - 1,
                startAtEnd = true,
                showTransitionBanner = true,
            )
        } else if (info.prevChapterId != null) {
            autoAdvanceToPreviousChapter()
        }
    }

    fun handleEpubLinkClick(href: String, isFootnoteRef: Boolean) {
        val trimmed = href.trim()
        if (trimmed.isEmpty()) return
        if (
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("mailto:", ignoreCase = true)
        ) {
            return
        }

        val state = internalState.value
        val book = state.epubBook ?: return
        val chapter = state.epubChapterContent

        val hashIdx = trimmed.indexOf('#')
        val rawPath = if (hashIdx >= 0) trimmed.substring(0, hashIdx) else trimmed
        val fragment = if (hashIdx >= 0) trimmed.substring(hashIdx + 1).takeIf { it.isNotBlank() } else null

        if (rawPath.isEmpty()) {
            if (fragment != null && chapter != null) {
                val footnoteBlocks = chapter.footnotes[fragment]
                if (!footnoteBlocks.isNullOrEmpty()) {
                    internalState.update {
                        it.copy(epubFootnote = EpubFootnoteState(id = fragment, blocks = footnoteBlocks))
                    }
                    return
                }
                val anchorBlock = chapter.anchorToBlockIndex[fragment]
                    ?: chapter.blocks.firstOrNull { it.elementId == fragment }?.blockIndex
                if (anchorBlock != null) {
                    jumpToEpubBlockInCurrentChapter(anchorBlock)
                }
            }
            return
        }

        val currentHref = book.spine.getOrNull(state.epubSpineIndex)?.href.orEmpty()
        val resolvedHref = resolveRelativeEpubPath(currentHref, rawPath)
        val targetSpineIndex = findSpineIndexForHref(book, resolvedHref, rawPath)
        if (targetSpineIndex == null) return

        if (targetSpineIndex == state.epubSpineIndex && chapter != null) {
            if (fragment != null) {
                val footnoteBlocks = chapter.footnotes[fragment]
                if (!footnoteBlocks.isNullOrEmpty()) {
                    internalState.update {
                        it.copy(epubFootnote = EpubFootnoteState(id = fragment, blocks = footnoteBlocks))
                    }
                    return
                }
                val anchorBlock = chapter.anchorToBlockIndex[fragment]
                    ?: chapter.blocks.firstOrNull { it.elementId == fragment }?.blockIndex
                if (anchorBlock != null) {
                    jumpToEpubBlockInCurrentChapter(anchorBlock)
                }
            }
            return
        }

        if (isFootnoteRef && fragment != null) {
            viewModelScope.launch {
                val targetChapter = epubParser.loadChapter(book, targetSpineIndex).getOrNull()
                val footnoteBlocks = targetChapter?.footnotes?.get(fragment)
                if (!footnoteBlocks.isNullOrEmpty()) {
                    internalState.update {
                        it.copy(epubFootnote = EpubFootnoteState(id = fragment, blocks = footnoteBlocks))
                    }
                } else {
                    selectEpubSpine(spineIndex = targetSpineIndex, anchorId = fragment)
                }
            }
        } else {
            selectEpubSpine(spineIndex = targetSpineIndex, anchorId = fragment)
        }
    }

    private fun jumpToEpubBlockInCurrentChapter(blockIndex: Int) {
        val state = internalState.value
        val block = state.epubChapterContent?.blocks?.firstOrNull { it.blockIndex == blockIndex }
        val newLocator = EpubLocator(
            spineIndex = state.epubSpineIndex,
            blockIndex = blockIndex,
            charOffset = 0,
        )
        internalState.update { current ->
            current.copy(
                epubLocator = newLocator,
                epubCurrentBlock = block,
                epubStartAtEnd = false,
                epubNavigationEventId = current.epubNavigationEventId + 1L,
            )
        }
        viewModelScope.launch {
            saveProgressInternal(internalState.value, immediate = false)
        }
    }

    // ---- Comic / PDF Navigation Actions ----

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
                    serverId = info.serverId,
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
                    serverId = info.serverId,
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
        epubChapterLoadJob?.cancel()
        inFlightPages.clear()
        resolvedPages.value = emptyMap()
        isTransitioningChapter = false
        internalState.update {
            it.copy(
                isLoading = true,
                errorMessage = null,
                chapterInfo = null,
                showChapterTransitionBanner = false,
                epubBook = null,
                epubChapterContent = null,
                isEpubChapterLoading = false,
                epubLightboxImage = null,
                epubFootnote = null,
                epubTransitionBanner = null,
                epubChapterErrorMessage = null,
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
                    serverId = route.serverId,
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
                    if (info.format == ContentFormat.EPUB) {
                        loadEpubBook(info)
                        return@fold
                    }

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
                                    serverId = if (info.isLocal) null else info.serverId,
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
                                serverId = if (info.isLocal) null else info.serverId,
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
                    if (info.isLocal && info.localComicId != null) {
                        checkKosyncRemoteProgress(
                            localComicId = info.localComicId!!,
                            totalItems = info.pageCount,
                            localIndex = startPage,
                            isEpub = false,
                        )
                    }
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

    private suspend fun loadEpubBook(info: ReaderChapterInfo) {
        val uri = info.localUri
        if (uri.isNullOrBlank()) {
            internalState.update {
                it.copy(
                    isLoading = false,
                    chapterInfo = null,
                    errorMessage = "EPUB file is unavailable.",
                )
            }
            return
        }

        val bookResult = epubParser.parseBook(uri)
        val book = bookResult.getOrElse { throwable ->
            internalState.update {
                it.copy(
                    isLoading = false,
                    chapterInfo = null,
                    errorMessage = throwable.message ?: "Unable to parse EPUB.",
                )
            }
            return
        }

        if (book.spine.isEmpty()) {
            internalState.update {
                it.copy(
                    isLoading = false,
                    chapterInfo = info.copy(pageCount = 0),
                    epubBook = null,
                    errorMessage = null,
                )
            }
            return
        }

        val kavitaRoute = route as? ReaderRoute.KavitaChapter
        val startPosition = kavitaRoute?.startPosition ?: ChapterStartPosition.RESUME

        var initialSpineIndex = 0
        var initialBlockIndex = 0
        var initialCharOffset = 0
        var startAtEnd = false
        var rawKavitaScrollId: String? = null

        when (startPosition) {
            ChapterStartPosition.FIRST_PAGE -> {
                initialSpineIndex = 0
            }
            ChapterStartPosition.LAST_PAGE -> {
                initialSpineIndex = book.spine.lastIndex
                startAtEnd = true
            }
            ChapterStartPosition.RESUME -> {
                val savedProgress = runCatching {
                    readerRepository.observeProgress(
                        serverId = if (info.isLocal) null else info.serverId,
                        chapterId = if (info.isLocal) null else info.chapterId,
                        localComicId = info.localComicId,
                    ).firstOrNull()
                }.getOrNull()

                val rawLocator = savedProgress?.locator
                val parts = rawLocator?.split('|')
                val decodedLocal = EpubLocatorCodec.decodeLocal(parts?.getOrNull(0))
                if (decodedLocal != null) {
                    initialSpineIndex = decodedLocal.spineIndex.coerceIn(0, book.spine.lastIndex)
                    initialBlockIndex = decodedLocal.blockIndex
                    initialCharOffset = decodedLocal.charOffset
                } else {
                    initialSpineIndex = (savedProgress?.pageNum ?: 0).coerceIn(0, book.spine.lastIndex)
                    rawKavitaScrollId = parts?.getOrNull(1)?.takeIf { it.isNotBlank() }
                        ?: rawLocator?.takeIf { it.isNotBlank() }
                }
            }
        }

        val chapterResult = epubParser.loadChapter(book, initialSpineIndex)
        val chapter = chapterResult.getOrNull()
        val chapterError = chapterResult.exceptionOrNull()?.message

        if (chapter != null) {
            if (startAtEnd) {
                initialBlockIndex = chapter.blocks.lastOrNull()?.blockIndex ?: 0
            } else if (rawKavitaScrollId != null) {
                initialBlockIndex = EpubLocatorCodec.resolveKavitaScrollId(rawKavitaScrollId, chapter)
                    ?: initialBlockIndex
            }
        }

        val initialLocator = EpubLocator(
            spineIndex = initialSpineIndex,
            blockIndex = initialBlockIndex,
            charOffset = initialCharOffset,
        )
        val initialBlock = chapter?.blocks?.firstOrNull { it.blockIndex == initialBlockIndex }
            ?: chapter?.blocks?.firstOrNull()
        val transitionBanner = if (kavitaRoute?.showTransitionBanner == true) {
            info.chapterTitle.ifBlank { book.metadata.title }
        } else {
            null
        }

        internalState.update { state ->
            state.copy(
                isLoading = false,
                chapterInfo = info,
                epubBook = book,
                epubSpineIndex = initialSpineIndex,
                epubChapterContent = chapter,
                isEpubChapterLoading = false,
                epubLocator = initialLocator,
                epubCurrentBlock = initialBlock,
                epubAtEndOfChapter = startAtEnd,
                epubStartAtEnd = startAtEnd,
                epubNavigationEventId = state.epubNavigationEventId + 1L,
                epubTransitionBanner = transitionBanner,
                epubChapterErrorMessage = chapterError,
                errorMessage = null,
            )
        }
        if (info.isLocal && info.localComicId != null) {
            checkKosyncRemoteProgress(
                localComicId = info.localComicId!!,
                totalItems = book.spine.size,
                localIndex = initialSpineIndex,
                isEpub = true,
            )
        }
    }

    private fun checkKosyncRemoteProgress(
        localComicId: Long,
        totalItems: Int,
        localIndex: Int,
        isEpub: Boolean,
    ) {
        val repo = kosyncRepository ?: return
        if (totalItems <= 0) return
        viewModelScope.launch {
            val remote = repo.fetchRemoteProgress(localComicId).getOrNull() ?: return@launch
            val remoteTargetIndex = if (!isEpub) {
                val parsedPage = remote.progress.trim().toIntOrNull()
                if (parsedPage != null && parsedPage in 1..totalItems) {
                    (parsedPage - 1).coerceIn(0, totalItems - 1)
                } else {
                    kotlin.math.round(remote.percentage * (totalItems - 1)).toInt()
                        .coerceIn(0, totalItems - 1)
                }
            } else {
                kotlin.math.round(remote.percentage * (totalItems - 1)).toInt()
                    .coerceIn(0, totalItems - 1)
            }
            val localPercentage = if (totalItems <= 1) {
                if (localIndex > 0) 1.0 else 0.0
            } else {
                localIndex.toDouble() / (totalItems - 1).toDouble()
            }
            val differsMeaningfully = remoteTargetIndex != localIndex &&
                kotlin.math.abs(remote.percentage - localPercentage) >= 0.01
            if (differsMeaningfully) {
                internalState.update { state ->
                    state.copy(
                        kosyncPrompt = KosyncSyncPrompt(
                            remotePercentage = remote.percentage,
                            remoteDevice = remote.device,
                            targetIndex = remoteTargetIndex,
                            isEpub = isEpub,
                        ),
                    )
                }
            }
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
        if (info.format == ContentFormat.EPUB) {
            val book = state.epubBook ?: return
            if (book.spine.isEmpty()) return
            val localEncoded = EpubLocatorCodec.encodeLocal(state.epubLocator)
            val kavitaScrollId = EpubLocatorCodec.encodeKavitaScrollId(state.epubCurrentBlock).orEmpty()
            val combinedLocator = "$localEncoded|$kavitaScrollId"
            val isCompleted = forceCompleted ||
                (state.epubSpineIndex >= book.spine.lastIndex && state.epubAtEndOfChapter)
            val savedSpineIndex = if (forceCompleted) {
                maxOf(state.epubSpineIndex, book.spine.lastIndex)
            } else {
                state.epubSpineIndex
            }
            val progress = ReadingProgress(
                id = if (info.isLocal) {
                    "local_${info.localComicId}"
                } else {
                    "kavita_${info.serverId}_${info.chapterId}"
                },
                serverId = if (info.isLocal) null else info.serverId,
                chapterId = if (info.isLocal) null else info.chapterId,
                localComicId = info.localComicId,
                seriesId = info.seriesId.takeIf { it > 0 },
                volumeId = info.volumeId.takeIf { it > 0 },
                libraryId = info.libraryId.takeIf { it > 0 },
                pageNum = savedSpineIndex,
                totalPages = book.spine.size.coerceAtLeast(1),
                locator = combinedLocator,
                updatedAtEpochMs = clock(),
                isDirty = !info.isLocal,
                isCompleted = isCompleted,
            )
            readerRepository.saveProgress(progress, immediate = immediate || isCompleted)
            return
        }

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
                "kavita_${info.serverId}_${info.chapterId}"
            },
            serverId = if (info.isLocal) null else info.serverId,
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
        if (info.format == ContentFormat.EPUB && epubBook != null) {
            return ReaderUiState.EpubReading(
                chapterInfo = info,
                book = epubBook,
                currentSpineIndex = epubSpineIndex,
                chapterContent = epubChapterContent,
                isLoadingChapter = isEpubChapterLoading,
                locator = epubLocator,
                preferences = basePreferences,
                isHudVisible = isHudVisible,
                isTocSheetVisible = isEpubTocVisible,
                isSettingsSheetVisible = isSettingsSheetVisible,
                activeLightboxImage = epubLightboxImage,
                activeFootnote = epubFootnote,
                activeDictionaryLookup = epubDictionaryLookup,
                chapterTransitionBanner = epubTransitionBanner,
                errorMessage = epubChapterErrorMessage,
                startAtEnd = epubStartAtEnd,
                navigationEventId = epubNavigationEventId,
                screenTimeout = settings.screenTimeout,
                volumeKeysEnabled = settings.volumeKeysEnabled,
                kosyncPrompt = kosyncPrompt,
            )
        }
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
            guidedViewActive = settings.isGuidedViewActive,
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
            kosyncPrompt = kosyncPrompt,
        )
    }

    private fun updateSeriesOverride(
        transform: (SeriesReaderOverride) -> SeriesReaderOverride,
    ) {
        var toPersist: SeriesReaderOverride? = null
        internalState.update { state ->
            val (seriesId, localComicId) = resolveOverrideTarget(state.chapterInfo)
            val overrideServerId = if (seriesId != null) {
                state.chapterInfo?.serverId ?: (route as? ReaderRoute.KavitaChapter)?.serverId
            } else {
                null
            }
            val overrideId = when {
                seriesId != null -> "kavita_${overrideServerId}_series_$seriesId"
                localComicId != null -> "local_$localComicId"
                else -> ""
            }
            val base = state.seriesOverride ?: SeriesReaderOverride(
                id = overrideId,
                serverId = overrideServerId,
                seriesId = seriesId,
                localComicId = localComicId,
            )
            val updated = transform(base).copy(
                id = overrideId,
                serverId = overrideServerId,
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
        autoCropMargins = if (preserveSessionPrefs) existingSettings.autoCropMargins else prefs.autoCropMargins,
        customBrightnessEnabled = if (preserveSessionPrefs) {
            existingSettings.customBrightnessEnabled
        } else {
            prefs.customBrightnessEnabled
        },
        customBrightness = if (preserveSessionPrefs) existingSettings.customBrightness else prefs.customBrightness,
        colorFilter = if (preserveSessionPrefs) existingSettings.colorFilter else prefs.readerColorFilter,
        contrast = if (preserveSessionPrefs) existingSettings.contrast else prefs.readerContrast,
        tapZoneLayout = if (preserveSessionPrefs) existingSettings.tapZoneLayout else prefs.tapZoneLayout,
        invertTapZones = if (preserveSessionPrefs) existingSettings.invertTapZones else prefs.invertTapZones,
        guidedViewMode = override?.guidedViewMode ?: prefs.defaultGuidedViewMode,
        guidedSpotlight = if (preserveSessionPrefs) existingSettings.guidedSpotlight else prefs.guidedSpotlight,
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
            guidedViewActive = settings.isGuidedViewActive,
        ),
        coverOffsetEnabled = settings.coverOffsetEnabled,
        doublePairs = info.doublePairs,
    )

    private fun computeDoublePageActive(
        readerMode: ReaderMode,
        doublePageMode: DoublePageMode,
        isContainerWide: Boolean,
        guidedViewActive: Boolean,
    ): Boolean {
        if (readerMode == ReaderMode.VERTICAL) return false
        // Guided panel view steps through one page at a time.
        if (guidedViewActive) return false
        return when (doublePageMode) {
            DoublePageMode.AUTO -> isContainerWide
            DoublePageMode.ALWAYS -> true
            DoublePageMode.OFF -> false
        }
    }

    private fun resolveRelativeEpubPath(baseHref: String, relativePath: String): String {
        val cleaned = relativePath.trimStart('/')
        if (relativePath.startsWith("/")) return normalizeSegments(cleaned)
        val baseDir = baseHref.substringBeforeLast('/', "")
        val combined = if (baseDir.isEmpty()) cleaned else "$baseDir/$cleaned"
        return normalizeSegments(combined)
    }

    private fun normalizeSegments(path: String): String {
        val stack = ArrayDeque<String>()
        for (segment in path.split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> if (stack.isNotEmpty()) stack.removeLast()
                else -> stack.addLast(segment)
            }
        }
        return stack.joinToString("/")
    }

    private fun findSpineIndexForHref(
        book: EpubBook,
        resolvedHref: String,
        rawPath: String,
    ): Int? {
        val normalizedTarget = resolvedHref.trimStart('/')
        val normalizedRaw = rawPath.trimStart('/')
        book.spine.indexOfFirst { it.href.trimStart('/') == normalizedTarget }
            .takeIf { it >= 0 }?.let { return it }
        book.spine.indexOfFirst { it.href.trimStart('/') == normalizedRaw }
            .takeIf { it >= 0 }?.let { return it }
        book.spine.indexOfFirst {
            it.href.endsWith("/$normalizedRaw") || it.href.substringAfterLast('/') == normalizedRaw.substringAfterLast('/')
        }.takeIf { it >= 0 }?.let { return it }
        return null
    }

    companion object {
        private const val PRE_RESOLVE_BEHIND = 2
        private const val PRE_RESOLVE_AHEAD = 5
    }
}
