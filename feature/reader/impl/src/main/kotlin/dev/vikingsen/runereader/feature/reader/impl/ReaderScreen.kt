package dev.vikingsen.runereader.feature.reader.impl

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.SystemClock
import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.FitMode
import dev.vikingsen.runereader.core.model.ReaderBackground
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.model.ReaderScreenTimeout
import dev.vikingsen.runereader.feature.reader.api.ReaderRoute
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

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                ReaderEffect.NavigateBack -> onNavigateBack()
                is ReaderEffect.OpenChapter -> onOpenChapter(
                    ReaderRoute.KavitaChapter(
                        chapterId = effect.chapterId,
                        seriesId = effect.seriesId,
                        volumeId = effect.volumeId,
                        libraryId = effect.libraryId,
                        startPosition = effect.startPosition,
                        showTransitionBanner = effect.showTransitionBanner,
                    ),
                )
            }
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        viewModel.onReaderStop()
    }

    val isSettingsOpen = (uiState as? ReaderUiState.Reading)?.isSettingsSheetVisible == true
    BackHandler(enabled = !isSettingsOpen) {
        viewModel.navigateBack()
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
        onResetSeriesOverrides = viewModel::resetSeriesOverrides,
        onBackgroundChange = viewModel::setBackground,
        onScreenTimeoutChange = viewModel::setScreenTimeout,
        onVolumeKeysChange = viewModel::setVolumeKeysEnabled,
        onShowPageCounterChange = viewModel::setShowPageCounterWhenHudHidden,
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
    onResetSeriesOverrides: () -> Unit = {},
    onBackgroundChange: (ReaderBackground) -> Unit,
    onScreenTimeoutChange: (ReaderScreenTimeout) -> Unit = {},
    onVolumeKeysChange: (Boolean) -> Unit,
    onShowPageCounterChange: (Boolean) -> Unit,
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
    modifier: Modifier = Modifier,
) {
    val readingState = uiState as? ReaderUiState.Reading
    val hideSystemBars = readingState != null &&
        !readingState.isHudVisible &&
        !readingState.isSettingsSheetVisible

    ReaderSystemBarsEffect(hideSystemBars = hideSystemBars)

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
        timeout = readingState?.settings?.screenTimeout ?: ReaderScreenTimeout.SYSTEM_DEFAULT,
        interactionEvents = interactionEvents,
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
                    var lastMoveEmitTimeMs = 0L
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
                                val now = SystemClock.uptimeMillis()
                                if (now - lastMoveEmitTimeMs >= POINTER_MOVE_THROTTLE_MS) {
                                    lastMoveEmitTimeMs = now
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
                            onPreviousPage()
                            true
                        } else {
                            false
                        }
                    }
                    Key.VolumeDown -> {
                        if (readingState.settings.volumeKeysEnabled) {
                            onNextPage()
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionLeft -> {
                        if (isRtl) onNextPage() else onPreviousPage()
                        true
                    }
                    Key.DirectionRight -> {
                        if (isRtl) onPreviousPage() else onNextPage()
                        true
                    }
                    Key.Spacebar -> {
                        if (keyEvent.isShiftPressed) onPreviousPage() else onNextPage()
                        true
                    }
                    Key.PageDown -> {
                        onNextPage()
                        true
                    }
                    Key.PageUp -> {
                        onPreviousPage()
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
                    onNextPage = onNextPage,
                    onPreviousPage = onPreviousPage,
                    onOpenNextChapter = onAutoAdvanceNextChapter,
                    onOpenPreviousChapter = onAutoAdvancePreviousChapter,
                )

                ReaderHudOverlay(
                    state = uiState,
                    onBackClick = onBackClick,
                    onCycleReadingMode = {
                        hudInteractionTick++
                        onCycleReadingMode()
                    },
                    onOpenSettings = {
                        hudInteractionTick++
                        onSetSettingsSheetVisible(true)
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
                        onResetSeriesOverrides = onResetSeriesOverrides,
                        onBackgroundChange = onBackgroundChange,
                        onScreenTimeoutChange = onScreenTimeoutChange,
                        onVolumeKeysChange = onVolumeKeysChange,
                        onShowPageCounterChange = onShowPageCounterChange,
                    )
                }
            }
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
                contentDescription = stringResource(R.string.reader_back),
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
                text = stringResource(R.string.reader_loading),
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
                contentDescription = stringResource(R.string.reader_back),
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
                text = stringResource(R.string.reader_error_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = ReaderColors.TextPrimary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = message?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.reader_error_fallback),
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
                    text = stringResource(R.string.reader_retry),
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
        ContentFormat.EPUB -> stringResource(R.string.reader_format_epub)
        ContentFormat.PDF -> stringResource(R.string.reader_format_pdf)
        else -> stringResource(R.string.reader_format_unknown)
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
                contentDescription = stringResource(R.string.reader_back),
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
                        text = stringResource(R.string.reader_coming_soon_badge),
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
                    text = stringResource(R.string.reader_coming_soon_title, formatLabel),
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
                    text = stringResource(R.string.reader_coming_soon_message, formatLabel),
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
                        text = stringResource(R.string.reader_back),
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
                contentDescription = stringResource(R.string.reader_back),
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
                text = stringResource(R.string.reader_empty_title),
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
                text = stringResource(R.string.reader_empty_message),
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
                    text = stringResource(R.string.reader_back),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun ReaderSystemBarsEffect(hideSystemBars: Boolean) {
    val view = LocalView.current
    val controller = remember(view) {
        view.context.findActivity()?.window?.let { window ->
            WindowCompat.getInsetsController(window, view)
        }
    }

    LaunchedEffect(controller, hideSystemBars) {
        controller ?: return@LaunchedEffect
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hideSystemBars) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    DisposableEffect(controller) {
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

@Composable
internal fun ReaderScreenTimeoutEffect(
    timeout: ReaderScreenTimeout,
    interactionEvents: Flow<Unit>,
) {
    val view = LocalView.current

    LaunchedEffect(view, timeout, interactionEvents) {
        when (timeout) {
            ReaderScreenTimeout.SYSTEM_DEFAULT -> {
                view.keepScreenOn = false
            }
            ReaderScreenTimeout.NEVER -> {
                view.keepScreenOn = true
            }
            ReaderScreenTimeout.TWO_MINUTES,
            ReaderScreenTimeout.FIVE_MINUTES,
            ReaderScreenTimeout.TEN_MINUTES,
            -> {
                val delayMs = timeout.timeoutMs ?: return@LaunchedEffect
                interactionEvents
                    .onStart { emit(Unit) }
                    .collectLatest {
                        view.keepScreenOn = true
                        delay(delayMs)
                        view.keepScreenOn = false
                    }
            }
        }
    }

    DisposableEffect(view) {
        onDispose {
            view.keepScreenOn = false
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private const val HUD_AUTO_HIDE_DELAY_MS = 4_000L
private const val CHAPTER_BANNER_AUTO_HIDE_DELAY_MS = 2_000L
private const val POINTER_MOVE_THROTTLE_MS = 1_000L
