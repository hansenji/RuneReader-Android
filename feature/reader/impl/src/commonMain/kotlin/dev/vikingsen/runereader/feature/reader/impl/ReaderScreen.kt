package dev.vikingsen.runereader.feature.reader.impl

import dev.vikingsen.runereader.feature.reader.impl.resources.*

import kotlin.time.TimeMark
import kotlin.time.TimeSource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.vikingsen.runereader.core.epub.EpubBlock
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.EpubFontFamily
import dev.vikingsen.runereader.core.model.EpubLayoutMode
import dev.vikingsen.runereader.core.model.EpubTextAlign
import dev.vikingsen.runereader.core.model.EpubTheme
import dev.vikingsen.runereader.core.model.FitMode
import dev.vikingsen.runereader.core.model.GuidedViewMode
import dev.vikingsen.runereader.core.model.ReaderBackground
import dev.vikingsen.runereader.core.model.ReaderColorFilter
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.model.ReaderScreenTimeout
import dev.vikingsen.runereader.core.model.TapZoneLayout
import dev.vikingsen.runereader.feature.reader.api.ReaderRoute
import dev.vikingsen.runereader.feature.reader.impl.epub.EpubReaderScreen
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.onStart

@Composable
internal fun ReaderRouteScreen(
    viewModel: ReaderViewModel,
    onNavigateBack: () -> Unit,
    onOpenChapter: (ReaderRoute.KavitaChapter) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val latestOnNavigateBack by rememberUpdatedState(onNavigateBack)
    val latestOnOpenChapter by rememberUpdatedState(onOpenChapter)

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                ReaderEffect.NavigateBack -> latestOnNavigateBack()
                is ReaderEffect.OpenChapter -> latestOnOpenChapter(
                    ReaderRoute.KavitaChapter(
                        chapterId = effect.chapterId,
                        seriesId = effect.seriesId,
                        volumeId = effect.volumeId,
                        libraryId = effect.libraryId,
                        startPosition = effect.startPosition,
                        showTransitionBanner = effect.showTransitionBanner,
                        serverId = effect.serverId,
                    ),
                )
            }
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        viewModel.onReaderStop()
    }

    val isOverlayOpen = (uiState as? ReaderUiState.Reading)?.isSettingsSheetVisible == true ||
        (uiState as? ReaderUiState.EpubReading)?.let {
            it.isSettingsSheetVisible || it.isTocSheetVisible || it.activeFootnote != null
        } == true
    val epubLightboxOpen = (uiState as? ReaderUiState.EpubReading)?.activeLightboxImage != null
    ReaderBackHandler(enabled = !isOverlayOpen) {
        if (epubLightboxOpen) {
            viewModel.dismissEpubLightbox()
        } else {
            viewModel.navigateBack()
        }
    }

    ReaderScreen(
        uiState = uiState,
        onBackClick = viewModel::navigateBack,
        onRetry = viewModel::retry,
        onContainerSizeChanged = viewModel::onContainerSizeChanged,
        onToggleHud = viewModel::toggleHud,
        onSetHudVisible = viewModel::setHudVisible,
        onSetSettingsSheetVisible = viewModel::setSettingsSheetVisible,
        onCycleReadingMode = viewModel::cycleReadingMode,
        onReaderModeChange = viewModel::setReaderMode,
        onDoublePageModeChange = viewModel::setDoublePageMode,
        onCoverOffsetChange = viewModel::setCoverOffsetEnabled,
        onFitModeChange = viewModel::setFitMode,
        onGuidedViewModeChange = viewModel::setGuidedViewMode,
        onGuidedSpotlightChange = viewModel::setGuidedSpotlight,
        onResetSeriesOverrides = viewModel::resetSeriesOverrides,
        onBackgroundChange = viewModel::setBackground,
        onScreenTimeoutChange = viewModel::setScreenTimeout,
        onVolumeKeysChange = viewModel::setVolumeKeysEnabled,
        onShowPageCounterChange = viewModel::setShowPageCounterWhenHudHidden,
        onAutoCropMarginsChange = viewModel::setAutoCropMargins,
        onCustomBrightnessEnabledChange = viewModel::setCustomBrightnessEnabled,
        onCustomBrightnessChange = viewModel::setCustomBrightness,
        onColorFilterChange = viewModel::setReaderColorFilter,
        onContrastChange = viewModel::setReaderContrast,
        onTapZoneLayoutChange = viewModel::setTapZoneLayout,
        onInvertTapZonesChange = viewModel::setInvertTapZones,
        onSpreadSelected = viewModel::onSpreadSelected,
        onGoToPage = viewModel::goToPage,
        onVerticalVisiblePageChanged = viewModel::onVerticalVisiblePageChanged,
        onNextPage = viewModel::nextPage,
        onPreviousPage = viewModel::previousPage,
        onOpenNextChapter = viewModel::openNextChapter,
        onOpenPreviousChapter = viewModel::openPreviousChapter,
        onAutoAdvanceNextChapter = viewModel::autoAdvanceToNextChapter,
        onAutoAdvancePreviousChapter = viewModel::autoAdvanceToPreviousChapter,
        onDismissChapterTransitionBanner = viewModel::dismissChapterTransitionBanner,
        onRequestPage = viewModel::ensurePageResolved,
        onSetEpubTocVisible = viewModel::setEpubTocVisible,
        onSelectEpubSpine = { spineIdx, anchorId ->
            viewModel.selectEpubSpine(spineIndex = spineIdx, anchorId = anchorId)
        },
        onEpubLocatorChanged = viewModel::onEpubLocatorChanged,
        onNextEpubSpineChapter = viewModel::nextEpubSpineChapter,
        onPreviousEpubSpineChapter = viewModel::previousEpubSpineChapter,
        onEpubLinkClick = viewModel::handleEpubLinkClick,
        onOpenEpubLightbox = viewModel::openEpubLightbox,
        onDismissEpubLightbox = viewModel::dismissEpubLightbox,
        onDismissEpubFootnote = viewModel::dismissEpubFootnote,
        onEpubWordLongPress = viewModel::lookupEpubWord,
        onSelectEpubDictionaryResult = viewModel::selectEpubDictionaryResult,
        onSearchEpubWiktionary = viewModel::lookupActiveWordOnline,
        onDismissEpubDictionary = viewModel::dismissEpubDictionary,
        onEpubThemeChange = viewModel::setEpubTheme,
        onEpubLayoutModeChange = viewModel::setEpubLayoutMode,
        onEpubSpreadModeChange = viewModel::setEpubSpreadMode,
        onEpubFontFamilyChange = viewModel::setEpubFontFamily,
        onEpubFontSizeChange = viewModel::setEpubFontSizeSp,
        onEpubLineHeightChange = viewModel::setEpubLineHeight,
        onEpubMarginChange = viewModel::setEpubHorizontalMarginDp,
        onEpubTextAlignChange = viewModel::setEpubTextAlign,
        onAcceptKosyncPrompt = viewModel::acceptKosyncPrompt,
        onDismissKosyncPrompt = viewModel::dismissKosyncPrompt,
    )
}

@Composable
internal fun ReaderScreen(
    uiState: ReaderUiState,
    onBackClick: () -> Unit,
    onRetry: () -> Unit,
    onContainerSizeChanged: (widthPx: Int, heightPx: Int) -> Unit,
    onToggleHud: () -> Unit,
    onSetHudVisible: (Boolean) -> Unit,
    onSetSettingsSheetVisible: (Boolean) -> Unit,
    onCycleReadingMode: () -> Unit,
    onReaderModeChange: (ReaderMode) -> Unit,
    onDoublePageModeChange: (DoublePageMode) -> Unit,
    onCoverOffsetChange: (Boolean) -> Unit,
    onFitModeChange: (FitMode) -> Unit,
    onGuidedViewModeChange: (GuidedViewMode) -> Unit = {},
    onGuidedSpotlightChange: (Boolean) -> Unit = {},
    onResetSeriesOverrides: () -> Unit = {},
    onBackgroundChange: (ReaderBackground) -> Unit,
    onScreenTimeoutChange: (ReaderScreenTimeout) -> Unit = {},
    onVolumeKeysChange: (Boolean) -> Unit,
    onShowPageCounterChange: (Boolean) -> Unit,
    onAutoCropMarginsChange: (Boolean) -> Unit = {},
    onCustomBrightnessEnabledChange: (Boolean) -> Unit = {},
    onCustomBrightnessChange: (Float) -> Unit = {},
    onColorFilterChange: (ReaderColorFilter) -> Unit = {},
    onContrastChange: (Float) -> Unit = {},
    onTapZoneLayoutChange: (TapZoneLayout) -> Unit = {},
    onInvertTapZonesChange: (Boolean) -> Unit = {},
    onSpreadSelected: (Int) -> Unit,
    onGoToPage: (Int) -> Unit,
    onVerticalVisiblePageChanged: (Int) -> Unit,
    onNextPage: () -> Unit,
    onPreviousPage: () -> Unit,
    onOpenNextChapter: () -> Unit,
    onOpenPreviousChapter: () -> Unit,
    onAutoAdvanceNextChapter: () -> Unit = onOpenNextChapter,
    onAutoAdvancePreviousChapter: () -> Unit = onOpenPreviousChapter,
    onDismissChapterTransitionBanner: () -> Unit = {},
    onRequestPage: (Int) -> Unit,
    onSetEpubTocVisible: (Boolean) -> Unit = {},
    onSelectEpubSpine: (spineIndex: Int, anchorId: String?) -> Unit = { _, _ -> },
    onEpubLocatorChanged: (blockIndex: Int, charOffset: Int, currentBlock: EpubBlock?, atEndOfChapter: Boolean) -> Unit = { _, _, _, _ -> },
    onNextEpubSpineChapter: () -> Unit = {},
    onPreviousEpubSpineChapter: () -> Unit = {},
    onEpubLinkClick: (href: String, isFootnoteRef: Boolean) -> Unit = { _, _ -> },
    onOpenEpubLightbox: (EpubBlock.ImageBlock) -> Unit = {},
    onDismissEpubLightbox: () -> Unit = {},
    onDismissEpubFootnote: () -> Unit = {},
    onEpubWordLongPress: (String) -> Unit = {},
    onSelectEpubDictionaryResult: (Int) -> Unit = {},
    onSearchEpubWiktionary: () -> Unit = {},
    onDismissEpubDictionary: () -> Unit = {},
    onEpubThemeChange: (EpubTheme) -> Unit = {},
    onEpubLayoutModeChange: (EpubLayoutMode) -> Unit = {},
    onEpubSpreadModeChange: (DoublePageMode) -> Unit = {},
    onEpubFontFamilyChange: (EpubFontFamily) -> Unit = {},
    onEpubFontSizeChange: (Int) -> Unit = {},
    onEpubLineHeightChange: (Float) -> Unit = {},
    onEpubMarginChange: (Int) -> Unit = {},
    onEpubTextAlignChange: (EpubTextAlign) -> Unit = {},
    onAcceptKosyncPrompt: () -> Unit = {},
    onDismissKosyncPrompt: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val readingState = uiState as? ReaderUiState.Reading
    val epubState = uiState as? ReaderUiState.EpubReading
    val guidedState = remember { GuidedViewState() }
    val isGuidedViewActive = readingState?.settings?.isGuidedViewActive == true
    // In guided view, next/previous step through panels before turning the page.
    val onNextStep: () -> Unit = {
        if (!(isGuidedViewActive && guidedState.next())) onNextPage()
    }
    val onPreviousStep: () -> Unit = {
        if (!(isGuidedViewActive && guidedState.previous())) onPreviousPage()
    }
    val hideSystemBars = when {
        readingState != null -> !readingState.isHudVisible && !readingState.isSettingsSheetVisible
        epubState != null -> !epubState.isHudVisible &&
            !epubState.isSettingsSheetVisible &&
            !epubState.isTocSheetVisible &&
            epubState.activeFootnote == null &&
            epubState.activeDictionaryLookup == null &&
            epubState.activeLightboxImage == null
        else -> false
    }

    val useLightSystemBars = (uiState as? ReaderUiState.EpubReading)?.preferences?.epubTheme?.let {
        it == dev.vikingsen.runereader.core.model.EpubTheme.LIGHT ||
            it == dev.vikingsen.runereader.core.model.EpubTheme.SEPIA
    } ?: false

    ReaderSystemBarsEffect(
        hideSystemBars = hideSystemBars,
        useLightSystemBars = useLightSystemBars,
    )

    val interactionEvents = remember {
        MutableSharedFlow<Unit>(
            extraBufferCapacity = 1,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        interactionEvents.tryEmit(Unit)
    }

    ReaderScreenTimeoutEffect(
        timeout = readingState?.settings?.screenTimeout
            ?: epubState?.screenTimeout
            ?: ReaderScreenTimeout.SYSTEM_DEFAULT,
        interactionEvents = interactionEvents,
    )

    val customBrightnessEnabled = readingState?.settings?.customBrightnessEnabled
        ?: epubState?.preferences?.customBrightnessEnabled
        ?: false
    val customBrightnessValue = readingState?.settings?.customBrightness
        ?: epubState?.preferences?.customBrightness
        ?: 0.5f
    ReaderBrightnessEffect(
        enabled = customBrightnessEnabled,
        brightness = customBrightnessValue,
    )
    val brightnessDimAlpha = computeBrightnessDimAlpha(
        enabled = customBrightnessEnabled,
        brightness = customBrightnessValue,
        hardwareBrightnessSupported = isHardwareBrightnessSupported,
    )

    val canvasColor = when (readingState?.settings?.background) {
        ReaderBackground.DARK_BG -> ReaderColors.DarkBg
        ReaderBackground.PURE_BLACK -> ReaderColors.PureBlack
        null -> ReaderColors.DarkBg
    }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(canvasColor)
            .pointerInput(interactionEvents) {
                awaitPointerEventScope {
                    var lastMoveMark: TimeMark? = null
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        when (event.type) {
                            PointerEventType.Press,
                            PointerEventType.Release,
                            PointerEventType.Scroll,
                            -> {
                                interactionEvents.tryEmit(Unit)
                            }
                            PointerEventType.Move -> {
                                val elapsed = lastMoveMark?.elapsedNow()?.inWholeMilliseconds
                                if (elapsed == null || elapsed >= POINTER_MOVE_THROTTLE_MS) {
                                    lastMoveMark = TimeSource.Monotonic.markNow()
                                    interactionEvents.tryEmit(Unit)
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            }
            .onSizeChanged { size ->
                onContainerSizeChanged(size.width, size.height)
            }
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) {
                    return@onPreviewKeyEvent false
                }
                interactionEvents.tryEmit(Unit)
                if (epubState != null) {
                    return@onPreviewKeyEvent false
                }
                if (readingState == null) {
                    if (keyEvent.key == Key.Escape) {
                        onBackClick()
                        return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent false
                }

                val isRtl = readingState.settings.readerMode == ReaderMode.RTL
                when (keyEvent.key) {
                    Key.VolumeUp -> {
                        if (readingState.settings.volumeKeysEnabled) {
                            onPreviousStep()
                            true
                        } else {
                            false
                        }
                    }
                    Key.VolumeDown -> {
                        if (readingState.settings.volumeKeysEnabled) {
                            onNextStep()
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionLeft -> {
                        if (isRtl) onNextStep() else onPreviousStep()
                        true
                    }
                    Key.DirectionRight -> {
                        if (isRtl) onPreviousStep() else onNextStep()
                        true
                    }
                    Key.Spacebar -> {
                        if (keyEvent.isShiftPressed) onPreviousStep() else onNextStep()
                        true
                    }
                    Key.PageDown -> {
                        onNextStep()
                        true
                    }
                    Key.PageUp -> {
                        onPreviousStep()
                        true
                    }
                    Key.MoveHome -> {
                        onGoToPage(0)
                        true
                    }
                    Key.MoveEnd -> {
                        onGoToPage((readingState.totalPages - 1).coerceAtLeast(0))
                        true
                    }
                    Key.Escape -> {
                        onBackClick()
                        true
                    }
                    else -> false
                }
            },
    ) {
        when (uiState) {
            ReaderUiState.Loading -> {
                ReaderLoadingContent(onBackClick = onBackClick)
            }
            is ReaderUiState.Error -> {
                ReaderErrorContent(
                    message = uiState.message,
                    onBackClick = onBackClick,
                    onRetry = onRetry,
                )
            }
            is ReaderUiState.UnsupportedFormat -> {
                ComingSoonFormatScreen(
                    state = uiState,
                    onBackClick = onBackClick,
                )
            }
            is ReaderUiState.Empty -> {
                ReaderEmptyContent(
                    state = uiState,
                    onBackClick = onBackClick,
                )
            }
            is ReaderUiState.Reading -> {
                var isScrubbing by remember { mutableStateOf(false) }
                var hudInteractionTick by remember { mutableIntStateOf(0) }

                LaunchedEffect(
                    uiState.isHudVisible,
                    uiState.isSettingsSheetVisible,
                    isScrubbing,
                    hudInteractionTick,
                ) {
                    if (uiState.isHudVisible && !uiState.isSettingsSheetVisible && !isScrubbing) {
                        delay(HUD_AUTO_HIDE_DELAY_MS)
                        onSetHudVisible(false)
                    }
                }

                LaunchedEffect(
                    uiState.chapterInfo.chapterId,
                    uiState.showChapterTransitionBanner,
                ) {
                    if (uiState.showChapterTransitionBanner) {
                        delay(CHAPTER_BANNER_AUTO_HIDE_DELAY_MS)
                        onDismissChapterTransitionBanner()
                    }
                }

                KeyedReadingBody(
                    state = uiState,
                    onSpreadSelected = onSpreadSelected,
                    onVerticalVisiblePageChanged = onVerticalVisiblePageChanged,
                    onRequestPage = onRequestPage,
                    onToggleHud = onToggleHud,
                    onNextPage = onNextStep,
                    onPreviousPage = onPreviousStep,
                    guidedState = guidedState,
                    onOpenNextChapter = onAutoAdvanceNextChapter,
                    onOpenPreviousChapter = onAutoAdvancePreviousChapter,
                )

                ReaderHudOverlay(
                    state = uiState,
                    onBackClick = onBackClick,
                    onToggleHud = onToggleHud,
                    onCycleReadingMode = {
                        hudInteractionTick++
                        onCycleReadingMode()
                    },
                    onOpenSettings = {
                        hudInteractionTick++
                        onSetSettingsSheetVisible(true)
                    },
                    onToggleGuidedView = {
                        hudInteractionTick++
                        onGuidedViewModeChange(
                            if (uiState.settings.guidedViewMode == GuidedViewMode.PANEL) GuidedViewMode.OFF else GuidedViewMode.PANEL,
                        )
                    },
                    onScrubStart = { isScrubbing = true },
                    onScrubEnd = {
                        isScrubbing = false
                        hudInteractionTick++
                    },
                    onScrubToPage = { page ->
                        hudInteractionTick++
                        onGoToPage(page)
                    },
                    onRequestPage = onRequestPage,
                    onPreviousChapter = onOpenPreviousChapter,
                    onNextChapter = onOpenNextChapter,
                )

                if (uiState.isSettingsSheetVisible) {
                    ReaderSettingsBottomSheet(
                        settings = uiState.settings,
                        hasSeriesOverrides = uiState.hasSeriesOverrides,
                        isLocalComic = uiState.chapterInfo.isLocal,
                        onDismiss = {
                            onSetSettingsSheetVisible(false)
                            hudInteractionTick++
                        },
                        onReaderModeChange = onReaderModeChange,
                        onDoublePageModeChange = onDoublePageModeChange,
                        onCoverOffsetChange = onCoverOffsetChange,
                        onFitModeChange = onFitModeChange,
                        onGuidedViewModeChange = onGuidedViewModeChange,
                        onGuidedSpotlightChange = onGuidedSpotlightChange,
                        onResetSeriesOverrides = onResetSeriesOverrides,
                        onBackgroundChange = onBackgroundChange,
                        onScreenTimeoutChange = onScreenTimeoutChange,
                        onVolumeKeysChange = onVolumeKeysChange,
                        onShowPageCounterChange = onShowPageCounterChange,
                        onAutoCropMarginsChange = onAutoCropMarginsChange,
                        onCustomBrightnessEnabledChange = onCustomBrightnessEnabledChange,
                        onCustomBrightnessChange = onCustomBrightnessChange,
                        onColorFilterChange = onColorFilterChange,
                        onContrastChange = onContrastChange,
                        onTapZoneLayoutChange = onTapZoneLayoutChange,
                        onInvertTapZonesChange = onInvertTapZonesChange,
                    )
                }
            }
            is ReaderUiState.EpubReading -> {
                EpubReaderScreen(
                    state = uiState,
                    onBackClick = onBackClick,
                    onToggleHud = onToggleHud,
                    onSetHudVisible = onSetHudVisible,
                    onSetTocVisible = onSetEpubTocVisible,
                    onSetSettingsVisible = onSetSettingsSheetVisible,
                    onSelectSpine = onSelectEpubSpine,
                    onLocatorChanged = onEpubLocatorChanged,
                    onNextChapter = onNextEpubSpineChapter,
                    onPreviousChapter = onPreviousEpubSpineChapter,
                    onLinkClick = onEpubLinkClick,
                    onOpenLightbox = onOpenEpubLightbox,
                    onDismissLightbox = onDismissEpubLightbox,
                    onDismissFootnote = onDismissEpubFootnote,
                    onWordLongPress = onEpubWordLongPress,
                    onSelectDictionaryResult = onSelectEpubDictionaryResult,
                    onSearchWiktionary = onSearchEpubWiktionary,
                    onDismissDictionary = onDismissEpubDictionary,
                    onDismissTransitionBanner = onDismissChapterTransitionBanner,
                    onThemeChange = onEpubThemeChange,
                    onLayoutModeChange = onEpubLayoutModeChange,
                    onSpreadModeChange = onEpubSpreadModeChange,
                    onFontFamilyChange = onEpubFontFamilyChange,
                    onFontSizeChange = onEpubFontSizeChange,
                    onLineHeightChange = onEpubLineHeightChange,
                    onMarginChange = onEpubMarginChange,
                    onTextAlignChange = onEpubTextAlignChange,
                    onScreenTimeoutChange = onScreenTimeoutChange,
                    onVolumeKeysChange = onVolumeKeysChange,
                    onCustomBrightnessEnabledChange = onCustomBrightnessEnabledChange,
                    onCustomBrightnessChange = onCustomBrightnessChange,
                    onColorFilterChange = onColorFilterChange,
                    onContrastChange = onContrastChange,
                    onTapZoneLayoutChange = onTapZoneLayoutChange,
                    onInvertTapZonesChange = onInvertTapZonesChange,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        if (brightnessDimAlpha > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = brightnessDimAlpha)),
            )
        }

        val activeKosyncPrompt = readingState?.kosyncPrompt ?: epubState?.kosyncPrompt
        if (activeKosyncPrompt != null) {
            val pct = kotlin.math.round(activeKosyncPrompt.remotePercentage * 100.0).toInt().coerceIn(0, 100)
            androidx.compose.material3.AlertDialog(
                onDismissRequest = onDismissKosyncPrompt,
                title = { Text(stringResource(Res.string.reader_kosync_prompt_title)) },
                text = {
                    Text(
                        text = if (activeKosyncPrompt.remoteDevice.isNotBlank()) {
                            stringResource(
                                Res.string.reader_kosync_prompt_message_with_device,
                                activeKosyncPrompt.remoteDevice,
                                pct,
                            )
                        } else {
                            stringResource(Res.string.reader_kosync_prompt_message, pct)
                        },
                    )
                },
                confirmButton = {
                    Button(onClick = onAcceptKosyncPrompt) {
                        Text(stringResource(Res.string.reader_kosync_prompt_accept))
                    }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = onDismissKosyncPrompt) {
                        Text(stringResource(Res.string.reader_kosync_prompt_dismiss))
                    }
                },
            )
        }
    }
}

@Composable
private fun KeyedReadingBody(
    state: ReaderUiState.Reading,
    onSpreadSelected: (Int) -> Unit,
    onVerticalVisiblePageChanged: (Int) -> Unit,
    onRequestPage: (Int) -> Unit,
    onToggleHud: () -> Unit,
    onNextPage: () -> Unit,
    onPreviousPage: () -> Unit,
    guidedState: GuidedViewState,
    onOpenNextChapter: () -> Unit,
    onOpenPreviousChapter: () -> Unit,
) {
    key(state.chapterInfo.chapterId, state.chapterInfo.localComicId) {
        if (state.settings.readerMode == ReaderMode.VERTICAL) {
            VerticalWebtoonReader(
                state = state,
                onVisiblePageChanged = onVerticalVisiblePageChanged,
                onRequestPage = onRequestPage,
                onToggleHud = onToggleHud,
                onOpenNextChapter = onOpenNextChapter,
                onOpenPreviousChapter = onOpenPreviousChapter,
            )
        } else {
            PagedComicReader(
                state = state,
                onSpreadSelected = onSpreadSelected,
                onRequestPage = onRequestPage,
                onToggleHud = onToggleHud,
                onNextPage = onNextPage,
                onPreviousPage = onPreviousPage,
                guidedState = guidedState,
                onOpenNextChapter = onOpenNextChapter,
                onOpenPreviousChapter = onOpenPreviousChapter,
            )
        }
    }
}

@Composable
private fun ReaderLoadingContent(
    onBackClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
    ) {
        IconButton(
            onClick = onBackClick,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(Res.string.reader_back),
                tint = ReaderColors.TextPrimary,
            )
        }
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CircularProgressIndicator(color = ReaderColors.RuneCyan)
            Text(
                text = stringResource(Res.string.reader_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = ReaderColors.TextSecondary,
            )
        }
    }
}

@Composable
private fun ReaderErrorContent(
    message: String?,
    onBackClick: () -> Unit,
    onRetry: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(24.dp),
    ) {
        IconButton(
            onClick = onBackClick,
            modifier = Modifier.align(Alignment.TopStart),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(Res.string.reader_back),
                tint = ReaderColors.TextPrimary,
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = 400.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = ReaderColors.SoftPink,
                modifier = Modifier.size(48.dp),
            )
            Text(
                text = stringResource(Res.string.reader_error_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = ReaderColors.TextPrimary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = message?.takeIf { it.isNotBlank() }
                    ?: stringResource(Res.string.reader_error_fallback),
                style = MaterialTheme.typography.bodyMedium,
                color = ReaderColors.TextSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ReaderColors.RuneCyan,
                    contentColor = Color(0xFF082F49),
                ),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(
                    text = stringResource(Res.string.reader_retry),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun ComingSoonFormatScreen(
    state: ReaderUiState.UnsupportedFormat,
    onBackClick: () -> Unit,
) {
    val formatLabel = when (state.format) {
        ContentFormat.EPUB -> stringResource(Res.string.reader_format_epub)
        ContentFormat.PDF -> stringResource(Res.string.reader_format_pdf)
        else -> stringResource(Res.string.reader_format_unknown)
    }
    val formatIcon = when (state.format) {
        ContentFormat.PDF -> Icons.Outlined.PictureAsPdf
        ContentFormat.EPUB -> Icons.AutoMirrored.Outlined.MenuBook
        else -> Icons.Outlined.AutoStories
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ReaderColors.DarkBg)
            .safeDrawingPadding()
            .padding(24.dp),
    ) {
        IconButton(
            onClick = onBackClick,
            modifier = Modifier.align(Alignment.TopStart),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(Res.string.reader_back),
                tint = ReaderColors.TextPrimary,
            )
        }

        Surface(
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .border(
                    width = 1.dp,
                    color = ReaderColors.DarkSurfaceVariant,
                    shape = RoundedCornerShape(24.dp),
                ),
            shape = RoundedCornerShape(24.dp),
            color = ReaderColors.DarkSurface,
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    color = ReaderColors.ElectricPurple.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(50),
                ) {
                    Text(
                        text = stringResource(Res.string.reader_coming_soon_badge),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = ReaderColors.ElectricPurple,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }

                Icon(
                    imageVector = formatIcon,
                    contentDescription = null,
                    tint = ReaderColors.RuneCyan,
                    modifier = Modifier.size(48.dp),
                )

                Text(
                    text = stringResource(Res.string.reader_coming_soon_title, formatLabel),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = ReaderColors.TextPrimary,
                    textAlign = TextAlign.Center,
                )

                val itemTitle = listOf(state.seriesName, state.chapterTitle)
                    .filter { it.isNotBlank() }
                    .distinct()
                    .joinToString(" • ")
                if (itemTitle.isNotBlank()) {
                    Text(
                        text = itemTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ReaderColors.RuneCyan,
                        textAlign = TextAlign.Center,
                    )
                }

                Text(
                    text = stringResource(Res.string.reader_coming_soon_message, formatLabel),
                    style = MaterialTheme.typography.bodyMedium,
                    color = ReaderColors.TextSecondary,
                    textAlign = TextAlign.Center,
                )

                Spacer(modifier = Modifier.height(8.dp))

                Button(
                    onClick = onBackClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ReaderColors.RuneCyan,
                        contentColor = Color(0xFF082F49),
                    ),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = stringResource(Res.string.reader_back),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderEmptyContent(
    state: ReaderUiState.Empty,
    onBackClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ReaderColors.DarkBg)
            .safeDrawingPadding()
            .padding(24.dp),
    ) {
        IconButton(
            onClick = onBackClick,
            modifier = Modifier.align(Alignment.TopStart),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(Res.string.reader_back),
                tint = ReaderColors.TextPrimary,
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = 380.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(Res.string.reader_empty_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = ReaderColors.TextPrimary,
                textAlign = TextAlign.Center,
            )
            val subtitle = state.seriesName.ifBlank { state.chapterTitle }
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ReaderColors.RuneCyan,
                    textAlign = TextAlign.Center,
                )
            }
            Text(
                text = stringResource(Res.string.reader_empty_message),
                style = MaterialTheme.typography.bodyMedium,
                color = ReaderColors.TextSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Button(
                onClick = onBackClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ReaderColors.RuneCyan,
                    contentColor = Color(0xFF082F49),
                ),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(
                    text = stringResource(Res.string.reader_back),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

private const val HUD_AUTO_HIDE_DELAY_MS = 4_000L
private const val CHAPTER_BANNER_AUTO_HIDE_DELAY_MS = 2_000L
private const val POINTER_MOVE_THROTTLE_MS = 1_000L
