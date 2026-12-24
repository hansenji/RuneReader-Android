package dev.vikingsen.runereader.feature.reader.impl

import dev.vikingsen.runereader.feature.reader.impl.resources.*

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import coil3.Image
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import dev.vikingsen.runereader.core.model.FitMode
import dev.vikingsen.runereader.core.model.PageDimension
import dev.vikingsen.runereader.core.model.PageSource
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.model.ReaderSpread
import dev.vikingsen.runereader.core.model.TapZoneLayout
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val MIN_ZOOM = 1f
private const val MAX_ZOOM = 4f
private const val DOUBLE_TAP_ZOOM = 2.2f
private const val ZOOM_ACTIVE_EPSILON = 1.01f
private const val GUIDED_ANIMATION_MS = 320
private const val GUIDED_SPOTLIGHT_ALPHA = 0.6f

@Composable
internal fun PagedComicReader(
    state: ReaderUiState.Reading,
    onSpreadSelected: (Int) -> Unit,
    onRequestPage: (Int) -> Unit,
    onToggleHud: () -> Unit,
    onNextPage: () -> Unit,
    onPreviousPage: () -> Unit,
    guidedState: GuidedViewState,
    onOpenNextChapter: () -> Unit,
    onOpenPreviousChapter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isRtl = state.settings.readerMode == ReaderMode.RTL
    val guided = guidedState.takeIf { state.settings.isGuidedViewActive }
    val hasPrevSlot = state.chapterInfo.prevChapterId != null
    val hasNextSlot = state.chapterInfo.nextChapterId != null
    val prevOffset = if (hasPrevSlot) 1 else 0
    val totalPagerItems = prevOffset + state.spreads.size + (if (hasNextSlot) 1 else 0)

    val targetPagerIndex = (prevOffset + state.currentSpreadIndex)
        .coerceIn(0, (totalPagerItems - 1).coerceAtLeast(0))

    val pagerState = rememberPagerState(
        initialPage = targetPagerIndex,
        pageCount = { totalPagerItems },
    )

    var lastSpreadCount by remember { mutableIntStateOf(state.spreads.size) }
    var lastReaderMode by remember { mutableStateOf(state.settings.readerMode) }
    var isCurrentPageZoomed by remember { mutableStateOf(false) }
    var isSyncingPager by remember { mutableStateOf(false) }

    val latestSpreads by rememberUpdatedState(state.spreads)
    val latestPrevOffset by rememberUpdatedState(prevOffset)
    val latestHasPrevSlot by rememberUpdatedState(hasPrevSlot)
    val latestHasNextSlot by rememberUpdatedState(hasNextSlot)
    val latestOnOpenPreviousChapter by rememberUpdatedState(onOpenPreviousChapter)
    val latestOnOpenNextChapter by rememberUpdatedState(onOpenNextChapter)
    val latestOnSpreadSelected by rememberUpdatedState(onSpreadSelected)
    val edgeHandoffThresholdPx = with(LocalDensity.current) { 48.dp.toPx() }

    LaunchedEffect(targetPagerIndex, totalPagerItems, state.spreads.size, state.settings.readerMode) {
        val layoutChanged = lastSpreadCount != state.spreads.size || lastReaderMode != state.settings.readerMode
        lastSpreadCount = state.spreads.size
        lastReaderMode = state.settings.readerMode

        if (targetPagerIndex != pagerState.currentPage && (layoutChanged || !pagerState.isScrollInProgress)) {
            isSyncingPager = true
            try {
                if (layoutChanged || abs(targetPagerIndex - pagerState.currentPage) > 2) {
                    pagerState.scrollToPage(targetPagerIndex)
                } else {
                    pagerState.animateScrollToPage(targetPagerIndex)
                }
            } finally {
                isSyncingPager = false
            }
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow {
            if (isSyncingPager) null else pagerState.settledPage
        }
            .distinctUntilChanged()
            .collect { settled ->
                if (settled == null) return@collect
                isCurrentPageZoomed = false
                val spreads = latestSpreads
                val currentPrevOffset = latestPrevOffset
                when {
                    latestHasPrevSlot && settled == 0 -> latestOnOpenPreviousChapter()
                    latestHasNextSlot && settled == currentPrevOffset + spreads.size ->
                        latestOnOpenNextChapter()
                    spreads.isNotEmpty() -> {
                        val spreadIdx = (settled - currentPrevOffset).coerceIn(0, spreads.lastIndex)
                        latestOnSpreadSelected(spreadIdx)
                    }
                }
            }
    }

    HorizontalPager(
        state = pagerState,
        modifier = modifier.fillMaxSize(),
        reverseLayout = isRtl,
        // Guided view handles swipes itself so they step through panels.
        userScrollEnabled = !isCurrentPageZoomed && guided == null,
        beyondViewportPageCount = 1,
    ) { pagerIndex ->
        when {
            hasPrevSlot && pagerIndex == 0 -> {
                ChapterTransitionLoadingPage(
                    isNextChapter = false,
                    onTapCanvas = onToggleHud,
                )
            }
            hasNextSlot && pagerIndex == prevOffset + state.spreads.size -> {
                ChapterTransitionLoadingPage(
                    isNextChapter = true,
                    onTapCanvas = onToggleHud,
                )
            }
            else -> {
                val spreadIndex = (pagerIndex - prevOffset).coerceIn(0, state.spreads.lastIndex)
                val spread = state.spreads[spreadIndex]
                val isSettledActive = pagerState.settledPage == pagerIndex
                val colorFilter = remember(state.settings.colorFilter, state.settings.contrast) {
                    buildReaderColorFilter(state.settings.colorFilter, state.settings.contrast)
                }

                ZoomablePagedSpread(
                    spread = spread,
                    fitMode = state.settings.fitMode,
                    isRtl = isRtl,
                    autoCropMargins = state.settings.autoCropMargins,
                    colorFilter = colorFilter,
                    tapZoneLayout = state.settings.tapZoneLayout,
                    invertTapZones = state.settings.invertTapZones,
                    resolvedPages = state.resolvedPages,
                    guided = guided,
                    guidedSpotlight = state.settings.guidedSpotlight,
                    isSettledPage = isSettledActive,
                    edgeHandoffThresholdPx = edgeHandoffThresholdPx,
                    onRequestPage = onRequestPage,
                    onZoomStateChanged = { isZoomed ->
                        if (pagerState.currentPage == pagerIndex) {
                            isCurrentPageZoomed = isZoomed
                        }
                    },
                    onPreviousPage = onPreviousPage,
                    onToggleHud = onToggleHud,
                    onNextPage = onNextPage,
                    onSwipePastLeftEdge = {
                        if (isRtl) onNextPage() else onPreviousPage()
                    },
                    onSwipePastRightEdge = {
                        if (isRtl) onPreviousPage() else onNextPage()
                    },
                )
            }
        }
    }
}

@Composable
private fun ZoomablePagedSpread(
    spread: ReaderSpread,
    fitMode: FitMode,
    isRtl: Boolean,
    autoCropMargins: Boolean,
    colorFilter: ColorFilter?,
    tapZoneLayout: TapZoneLayout,
    invertTapZones: Boolean,
    resolvedPages: Map<Int, PageSource>,
    guided: GuidedViewState?,
    guidedSpotlight: Boolean,
    isSettledPage: Boolean,
    edgeHandoffThresholdPx: Float,
    onRequestPage: (Int) -> Unit,
    onZoomStateChanged: (Boolean) -> Unit,
    onPreviousPage: () -> Unit,
    onToggleHud: () -> Unit,
    onNextPage: () -> Unit,
    onSwipePastLeftEdge: () -> Unit,
    onSwipePastRightEdge: () -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    val scaleAnim = remember { Animatable(MIN_ZOOM) }
    val offsetAnim = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val isZoomed by remember {
        derivedStateOf { scaleAnim.value > ZOOM_ACTIVE_EPSILON }
    }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    val guidedKey = if (guided != null && spread is ReaderSpread.Single) {
        resolvedPages[spread.pageIndex]?.let { GuidedPageKey(it, autoCropMargins, isRtl) }
    } else {
        null
    }
    val guidedPage = guided?.pageFor(guidedKey)
    val guidedStep = if (guided != null && guidedKey != null && guided.currentKey == guidedKey) guided.step else null
    val guidedPanel = guidedStep?.let { guidedPage?.panels?.getOrNull(it) }
    val isGuidedPaused = guided?.isPaused == true

    LaunchedEffect(isSettledPage, guidedKey) {
        if (isSettledPage && guidedKey != null) guided?.onPageSettled(guidedKey)
    }

    LaunchedEffect(guidedPage, guidedStep, isGuidedPaused, containerSize, isSettledPage) {
        if (!isSettledPage || isGuidedPaused || guidedPage == null || guidedStep == null) return@LaunchedEffect
        val target = if (guidedPanel == null) {
            GuidedTransform.Identity
        } else {
            guidedTransformFor(guidedPanel, guidedPage.imageWidth, guidedPage.imageHeight, containerSize, MAX_ZOOM)
        }
        onZoomStateChanged(target.scale > ZOOM_ACTIVE_EPSILON)
        launch { scaleAnim.animateTo(target.scale, tween(GUIDED_ANIMATION_MS)) }
        launch { offsetAnim.animateTo(target.offset, tween(GUIDED_ANIMATION_MS)) }
    }

    // Turning guided view off returns to the whole page.
    LaunchedEffect(guided == null) {
        if (guided == null && (scaleAnim.value > MIN_ZOOM || offsetAnim.value != Offset.Zero)) {
            onZoomStateChanged(false)
            launch { scaleAnim.animateTo(MIN_ZOOM, tween(GUIDED_ANIMATION_MS)) }
            launch { offsetAnim.animateTo(Offset.Zero, tween(GUIDED_ANIMATION_MS)) }
        }
    }

    LaunchedEffect(isSettledPage) {
        if (!isSettledPage && (scaleAnim.value > MIN_ZOOM || offsetAnim.value != Offset.Zero)) {
            scaleAnim.snapTo(MIN_ZOOM)
            offsetAnim.snapTo(Offset.Zero)
            onZoomStateChanged(false)
        }
    }

    SideEffect(spread, onRequestPage) {
        when (spread) {
            is ReaderSpread.Single -> onRequestPage(spread.pageIndex)
            is ReaderSpread.Double -> {
                onRequestPage(spread.leadingPageIndex)
                onRequestPage(spread.trailingPageIndex)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { containerSize = it }
            .pointerInput(isRtl, containerSize, tapZoneLayout, invertTapZones, guided) {
                detectTapGestures(
                    onTap = { tapOffset ->
                        val width = containerSize.width.coerceAtLeast(1)
                        val height = containerSize.height.coerceAtLeast(1)
                        val action = resolveTapZone(
                            normalizedX = tapOffset.x / width.toFloat(),
                            normalizedY = tapOffset.y / height.toFloat(),
                            layout = tapZoneLayout,
                            isRtl = isRtl,
                            invert = invertTapZones,
                        )
                        when (action) {
                            TapZoneAction.PREVIOUS_PAGE -> onPreviousPage()
                            TapZoneAction.NEXT_PAGE -> onNextPage()
                            TapZoneAction.TOGGLE_HUD -> onToggleHud()
                        }
                    },
                    onDoubleTap = { tapOffset ->
                        guided?.pause()
                        coroutineScope.launch {
                            if (scaleAnim.value > 1.05f) {
                                launch { scaleAnim.animateTo(MIN_ZOOM, tween(220)) }
                                launch { offsetAnim.animateTo(Offset.Zero, tween(220)) }
                                onZoomStateChanged(false)
                            } else {
                                val targetScale = DOUBLE_TAP_ZOOM
                                val center = Offset(
                                    containerSize.width / 2f,
                                    containerSize.height / 2f,
                                )
                                val rawOffset = (center - tapOffset) * (targetScale - 1f)
                                val clamped = clampPanOffset(rawOffset, targetScale, containerSize)
                                onZoomStateChanged(true)
                                launch { scaleAnim.animateTo(targetScale, tween(220)) }
                                launch { offsetAnim.animateTo(clamped, tween(220)) }
                            }
                        }
                    },
                )
            }
            .pointerInput(isRtl, containerSize, edgeHandoffThresholdPx, guided) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var overscrollX = 0f
                    var guidedSwipeX = 0f
                    var isGuidedSwipe = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount == 0) {
                            if (isGuidedSwipe && guidedSwipeX > edgeHandoffThresholdPx) {
                                onSwipePastLeftEdge()
                            } else if (isGuidedSwipe && guidedSwipeX < -edgeHandoffThresholdPx) {
                                onSwipePastRightEdge()
                            }
                            break
                        }

                        if (pressedCount >= 2) {
                            guided?.pause()
                            isGuidedSwipe = false
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val newScale = (scaleAnim.value * zoomChange).coerceIn(MIN_ZOOM, MAX_ZOOM)
                            val newOffset = if (newScale <= ZOOM_ACTIVE_EPSILON) {
                                Offset.Zero
                            } else {
                                clampPanOffset(offsetAnim.value + panChange, newScale, containerSize)
                            }
                            coroutineScope.launch {
                                scaleAnim.snapTo(newScale)
                                offsetAnim.snapTo(newOffset)
                            }
                            onZoomStateChanged(newScale > ZOOM_ACTIVE_EPSILON)
                            event.changes.forEach { it.consume() }
                        } else if (guided != null && !guided.isPaused) {
                            // Guided view: a horizontal swipe steps a panel instead of panning.
                            isGuidedSwipe = true
                            guidedSwipeX += event.calculatePan().x
                            event.changes.forEach { change ->
                                if (change.positionChanged()) change.consume()
                            }
                        } else if (scaleAnim.value > ZOOM_ACTIVE_EPSILON) {
                            val panChange = event.calculatePan()
                            val maxX = maxHorizontalPan(scaleAnim.value, containerSize)
                            val maxY = maxVerticalPan(scaleAnim.value, containerSize)
                            val candidateX = offsetAnim.value.x + panChange.x
                            val clampedY = (offsetAnim.value.y + panChange.y).coerceIn(-maxY, maxY)

                            val nextX = when {
                                candidateX > maxX -> {
                                    overscrollX += (candidateX - maxX)
                                    maxX
                                }
                                candidateX < -maxX -> {
                                    overscrollX += (candidateX + maxX)
                                    -maxX
                                }
                                else -> {
                                    overscrollX = 0f
                                    candidateX
                                }
                            }

                            coroutineScope.launch {
                                offsetAnim.snapTo(Offset(nextX, clampedY))
                            }
                            event.changes.forEach { change ->
                                if (change.positionChanged()) change.consume()
                            }

                            if (overscrollX > edgeHandoffThresholdPx) {
                                coroutineScope.launch {
                                    scaleAnim.snapTo(MIN_ZOOM)
                                    offsetAnim.snapTo(Offset.Zero)
                                }
                                onZoomStateChanged(false)
                                onSwipePastLeftEdge()
                                break
                            } else if (overscrollX < -edgeHandoffThresholdPx) {
                                coroutineScope.launch {
                                    scaleAnim.snapTo(MIN_ZOOM)
                                    offsetAnim.snapTo(Offset.Zero)
                                }
                                onZoomStateChanged(false)
                                onSwipePastRightEdge()
                                break
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val zoomModifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = scaleAnim.value
                scaleY = scaleAnim.value
                translationX = offsetAnim.value.x
                translationY = offsetAnim.value.y
            }

        when (spread) {
            is ReaderSpread.Single -> {
                val source = resolvedPages[spread.pageIndex]
                SinglePageContent(
                    pageIndex = spread.pageIndex,
                    pageSource = source,
                    // Panel coordinates assume the whole page is fitted on screen.
                    fitMode = if (guided != null) FitMode.SCREEN else fitMode,
                    isZoomed = isZoomed,
                    autoCropMargins = autoCropMargins,
                    colorFilter = colorFilter,
                    onImageLoaded = if (guided != null && guidedKey != null) {
                        { image ->
                            if (!guided.hasPage(guidedKey)) {
                                coroutineScope.launch { guided.detect(guidedKey, image) }
                            }
                        }
                    } else {
                        null
                    },
                    modifier = zoomModifier,
                )
            }
            is ReaderSpread.Double -> {
                val leftIndex = if (isRtl) spread.trailingPageIndex else spread.leadingPageIndex
                val rightIndex = if (isRtl) spread.leadingPageIndex else spread.trailingPageIndex

                Row(
                    modifier = zoomModifier,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        ComicPageImage(
                            pageIndex = leftIndex,
                            pageSource = resolvedPages[leftIndex],
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.CenterEnd,
                            autoCropMargins = autoCropMargins,
                            colorFilter = colorFilter,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        ComicPageImage(
                            pageIndex = rightIndex,
                            pageSource = resolvedPages[rightIndex],
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.CenterStart,
                            autoCropMargins = autoCropMargins,
                            colorFilter = colorFilter,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }

        if (guidedSpotlight && guidedPage != null && guidedPanel != null && !isGuidedPaused) {
            val panelRect = panelScreenRect(guidedPanel, guidedPage.imageWidth, guidedPage.imageHeight, containerSize)
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val r = panelRect.transformed(scaleAnim.value, offsetAnim.value, containerSize)
                        val dim = Color.Black.copy(alpha = GUIDED_SPOTLIGHT_ALPHA)
                        drawRect(dim, Offset.Zero, Size(size.width, r.top.coerceAtLeast(0f)))
                        drawRect(dim, Offset(0f, r.bottom), Size(size.width, (size.height - r.bottom).coerceAtLeast(0f)))
                        drawRect(dim, Offset(0f, r.top), Size(r.left.coerceAtLeast(0f), r.height))
                        drawRect(dim, Offset(r.right, r.top), Size((size.width - r.right).coerceAtLeast(0f), r.height))
                    },
            )
        }
    }
}

@Composable
private fun SinglePageContent(
    pageIndex: Int,
    pageSource: PageSource?,
    fitMode: FitMode,
    isZoomed: Boolean,
    autoCropMargins: Boolean,
    colorFilter: ColorFilter?,
    onImageLoaded: ((Image) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    when (fitMode) {
        FitMode.SCREEN -> {
            Box(
                modifier = modifier,
                contentAlignment = Alignment.Center,
            ) {
                ComicPageImage(
                    pageIndex = pageIndex,
                    pageSource = pageSource,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.Center,
                    autoCropMargins = autoCropMargins,
                    colorFilter = colorFilter,
                    onImageLoaded = onImageLoaded,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        FitMode.WIDTH -> {
            Box(
                modifier = modifier.verticalScroll(
                    state = rememberScrollState(),
                    enabled = !isZoomed,
                ),
                contentAlignment = Alignment.Center,
            ) {
                ComicPageImage(
                    pageIndex = pageIndex,
                    pageSource = pageSource,
                    contentScale = ContentScale.FillWidth,
                    alignment = Alignment.Center,
                    autoCropMargins = autoCropMargins,
                    colorFilter = colorFilter,
                    onImageLoaded = onImageLoaded,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        FitMode.HEIGHT -> {
            Box(
                modifier = modifier,
                contentAlignment = Alignment.Center,
            ) {
                ComicPageImage(
                    pageIndex = pageIndex,
                    pageSource = pageSource,
                    contentScale = ContentScale.FillHeight,
                    alignment = Alignment.Center,
                    autoCropMargins = autoCropMargins,
                    colorFilter = colorFilter,
                    onImageLoaded = onImageLoaded,
                    modifier = Modifier.fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
internal fun VerticalWebtoonReader(
    state: ReaderUiState.Reading,
    onVisiblePageChanged: (Int) -> Unit,
    onRequestPage: (Int) -> Unit,
    onToggleHud: () -> Unit,
    onOpenNextChapter: () -> Unit,
    onOpenPreviousChapter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasPrevChapter = state.chapterInfo.prevChapterId != null
    val hasNextChapter = state.chapterInfo.nextChapterId != null
    val initialIndex = state.currentPage.coerceIn(0, (state.totalPages - 1).coerceAtLeast(0))
    val lazyListState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)

    val dimensionsByPage = remember(state.chapterInfo.pageDimensions) {
        state.chapterInfo.pageDimensions.associateBy { it.pageNumber }
    }

    val coroutineScope = rememberCoroutineScope()
    val scaleAnim = remember { Animatable(MIN_ZOOM) }
    val offsetXAnim = remember { Animatable(0f) }
    val isZoomed by remember {
        derivedStateOf { scaleAnim.value > ZOOM_ACTIVE_EPSILON }
    }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var lastProgrammaticTarget by remember { mutableIntStateOf(state.currentPage) }

    val triggerThresholdPx = with(LocalDensity.current) { 72.dp.toPx() }
    val maxPullPx = triggerThresholdPx * 1.4f
    var pullOffsetPx by remember { mutableFloatStateOf(0f) }
    var snapBackJob by remember { mutableStateOf<Job?>(null) }
    val showPrevOverscroll by remember {
        derivedStateOf { pullOffsetPx > 8f }
    }
    val isPrevReadyToRelease by remember(triggerThresholdPx) {
        derivedStateOf { pullOffsetPx >= triggerThresholdPx }
    }
    val showNextOverscroll by remember {
        derivedStateOf { pullOffsetPx < -8f }
    }
    val isNextReadyToRelease by remember(triggerThresholdPx) {
        derivedStateOf { pullOffsetPx <= -triggerThresholdPx }
    }

    val latestHasPrevChapter by rememberUpdatedState(hasPrevChapter)
    val latestHasNextChapter by rememberUpdatedState(hasNextChapter)
    val latestOnOpenPreviousChapter by rememberUpdatedState(onOpenPreviousChapter)
    val latestOnOpenNextChapter by rememberUpdatedState(onOpenNextChapter)
    val latestOnRequestPage by rememberUpdatedState(onRequestPage)
    val latestCurrentPage by rememberUpdatedState(state.currentPage)
    val latestOnVisiblePageChanged by rememberUpdatedState(onVisiblePageChanged)

    val overscrollConnection = remember(lazyListState, triggerThresholdPx, maxPullPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || pullOffsetPx == 0f) {
                    return Offset.Zero
                }
                if (pullOffsetPx > 0f && available.y < 0f) {
                    snapBackJob?.cancel()
                    val prev = pullOffsetPx
                    val next = (prev + available.y * 0.5f).coerceAtLeast(0f)
                    pullOffsetPx = next
                    val consumedY = (next - prev) / 0.5f
                    return Offset(0f, consumedY)
                }
                if (pullOffsetPx < 0f && available.y > 0f) {
                    snapBackJob?.cancel()
                    val prev = pullOffsetPx
                    val next = (prev + available.y * 0.5f).coerceAtMost(0f)
                    pullOffsetPx = next
                    val consumedY = (next - prev) / 0.5f
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source != NestedScrollSource.UserInput || scaleAnim.value > ZOOM_ACTIVE_EPSILON) {
                    return Offset.Zero
                }
                if (available.y > 0f && latestHasPrevChapter && !lazyListState.canScrollBackward) {
                    snapBackJob?.cancel()
                    pullOffsetPx = (pullOffsetPx + available.y * 0.5f).coerceAtMost(maxPullPx)
                    return Offset(0f, available.y)
                }
                if (available.y < 0f && latestHasNextChapter && !lazyListState.canScrollForward) {
                    snapBackJob?.cancel()
                    pullOffsetPx = (pullOffsetPx + available.y * 0.5f).coerceAtLeast(-maxPullPx)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val currentPull = pullOffsetPx
                if (currentPull == 0f) return Velocity.Zero

                if (currentPull >= triggerThresholdPx && latestHasPrevChapter) {
                    pullOffsetPx = 0f
                    latestOnOpenPreviousChapter()
                    return available
                }
                if (currentPull <= -triggerThresholdPx && latestHasNextChapter) {
                    pullOffsetPx = 0f
                    latestOnOpenNextChapter()
                    return available
                }

                snapBackJob?.cancel()
                snapBackJob = coroutineScope.launch {
                    animate(
                        initialValue = currentPull,
                        targetValue = 0f,
                        animationSpec = tween(180),
                    ) { value, _ ->
                        pullOffsetPx = value
                    }
                }
                return Velocity.Zero
            }
        }
    }

    LaunchedEffect(state.currentPage) {
        val targetListIndex = state.currentPage.coerceIn(0, (state.totalPages - 1).coerceAtLeast(0))
        if (!lazyListState.isScrollInProgress && state.currentPage != lastProgrammaticTarget) {
            lastProgrammaticTarget = state.currentPage
            lazyListState.scrollToItem(targetListIndex)
        }
    }

    LaunchedEffect(lazyListState, state.totalPages) {
        snapshotFlow {
            val layoutInfo = lazyListState.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo
            if (visibleItems.isEmpty()) return@snapshotFlow null
            val firstVisible = visibleItems.first().index.coerceIn(0, (state.totalPages - 1).coerceAtLeast(0))
            val lastVisible = visibleItems.last().index.coerceIn(0, (state.totalPages - 1).coerceAtLeast(0))
            val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
            val centered = visibleItems.minByOrNull { item ->
                val itemCenter = item.offset + item.size / 2
                abs(itemCenter - viewportCenter)
            }?.index?.takeIf { it in 0 until state.totalPages }
            Triple(firstVisible, lastVisible, centered)
        }
            .distinctUntilChanged()
            .collect { snapshot ->
                if (snapshot == null) return@collect
                val (firstVisible, lastVisible, visiblePage) = snapshot
                if (state.totalPages > 0) {
                    for (pageIndex in firstVisible..lastVisible) {
                        latestOnRequestPage(pageIndex)
                    }
                }
                if (visiblePage != null && visiblePage != latestCurrentPage) {
                    lastProgrammaticTarget = visiblePage
                    latestOnVisiblePageChanged(visiblePage)
                }
            }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .nestedScroll(overscrollConnection)
            .onSizeChanged { containerSize = it }
            .pointerInput(containerSize) {
                detectTapGestures(
                    onTap = { onToggleHud() },
                    onDoubleTap = { tapOffset ->
                        coroutineScope.launch {
                            if (scaleAnim.value > 1.05f) {
                                launch { scaleAnim.animateTo(MIN_ZOOM, tween(220)) }
                                launch { offsetXAnim.animateTo(0f, tween(220)) }
                            } else {
                                val targetScale = DOUBLE_TAP_ZOOM
                                val centerX = containerSize.width / 2f
                                val rawX = (centerX - tapOffset.x) * (targetScale - 1f)
                                val maxX = maxHorizontalPan(targetScale, containerSize)
                                launch { scaleAnim.animateTo(targetScale, tween(220)) }
                                launch { offsetXAnim.animateTo(rawX.coerceIn(-maxX, maxX), tween(220)) }
                            }
                        }
                    },
                )
            }
            .pointerInput(containerSize) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount == 0) break

                        if (pressedCount >= 2) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val newScale = (scaleAnim.value * zoomChange).coerceIn(MIN_ZOOM, MAX_ZOOM)
                            val maxX = maxHorizontalPan(newScale, containerSize)
                            val newX = if (newScale <= ZOOM_ACTIVE_EPSILON) {
                                0f
                            } else {
                                (offsetXAnim.value + panChange.x).coerceIn(-maxX, maxX)
                            }
                            coroutineScope.launch {
                                scaleAnim.snapTo(newScale)
                                offsetXAnim.snapTo(newX)
                            }
                            if (panChange.y != 0f) {
                                lazyListState.dispatchRawDelta(-panChange.y)
                            }
                            event.changes.forEach { it.consume() }
                        } else if (scaleAnim.value > ZOOM_ACTIVE_EPSILON) {
                            val panChange = event.calculatePan()
                            val maxX = maxHorizontalPan(scaleAnim.value, containerSize)
                            val newX = (offsetXAnim.value + panChange.x).coerceIn(-maxX, maxX)
                            coroutineScope.launch {
                                offsetXAnim.snapTo(newX)
                            }
                            if (panChange.y != 0f) {
                                lazyListState.dispatchRawDelta(-panChange.y)
                            }
                            event.changes.forEach { change ->
                                if (change.positionChanged()) change.consume()
                            }
                        }
                    }
                }
            },
    ) {
        LazyColumn(
            state = lazyListState,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scaleAnim.value
                    scaleY = scaleAnim.value
                    translationX = offsetXAnim.value
                },
            verticalArrangement = Arrangement.spacedBy(0.dp),
            userScrollEnabled = !isZoomed,
        ) {
            items(
                count = state.totalPages,
                key = { it },
                contentType = { "webtoon_page" },
            ) { pageIndex ->
                val dim: PageDimension? = dimensionsByPage[pageIndex]
                val pageModifier = if (dim != null && dim.width > 0 && dim.height > 0) {
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(dim.width.toFloat() / dim.height.toFloat())
                } else {
                    Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 240.dp)
                }
                val colorFilter = remember(state.settings.colorFilter, state.settings.contrast) {
                    buildReaderColorFilter(state.settings.colorFilter, state.settings.contrast)
                }
                ComicPageImage(
                    pageIndex = pageIndex,
                    pageSource = state.resolvedPages[pageIndex],
                    contentScale = ContentScale.FillWidth,
                    alignment = Alignment.Center,
                    autoCropMargins = state.settings.autoCropMargins,
                    colorFilter = colorFilter,
                    modifier = pageModifier,
                )
            }
        }

        AnimatedVisibility(
            visible = showPrevOverscroll && hasPrevChapter,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                    ),
                )
                .padding(top = 16.dp),
        ) {
            VerticalOverscrollIndicator(
                isNextChapter = false,
                isReadyToRelease = isPrevReadyToRelease,
            )
        }

        AnimatedVisibility(
            visible = showNextOverscroll && hasNextChapter,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
                    ),
                )
                .padding(bottom = 16.dp),
        ) {
            VerticalOverscrollIndicator(
                isNextChapter = true,
                isReadyToRelease = isNextReadyToRelease,
            )
        }
    }
}

@Composable
internal fun ComicPageImage(
    pageIndex: Int,
    pageSource: PageSource?,
    contentScale: ContentScale,
    alignment: Alignment,
    autoCropMargins: Boolean = false,
    colorFilter: ColorFilter? = null,
    onImageLoaded: ((Image) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val platformContext = LocalPlatformContext.current
    val baseModel = remember(pageSource) { pageSource?.toCoilModel() }
    val model = remember(baseModel, autoCropMargins, platformContext) {
        when {
            baseModel == null -> null
            autoCropMargins -> ImageRequest.Builder(platformContext)
                .data(baseModel)
                .configureAutoCropMargins(true)
                .build()
            else -> baseModel
        }
    }
    var imageState by remember(model) {
        mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty)
    }
    val contentDescription = stringResource(Res.string.reader_page_image_cd, pageIndex + 1)

    // Also delivers an image that finished loading before a listener was attached.
    val loadedImage = (imageState as? AsyncImagePainter.State.Success)?.result?.image
    val latestOnImageLoaded by rememberUpdatedState(onImageLoaded)
    LaunchedEffect(loadedImage, onImageLoaded != null) {
        if (loadedImage != null) latestOnImageLoaded?.invoke(loadedImage)
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        if (model != null && imageState !is AsyncImagePainter.State.Error) {
            AsyncImage(
                model = model,
                contentDescription = contentDescription,
                contentScale = contentScale,
                alignment = alignment,
                colorFilter = colorFilter,
                onState = { state -> imageState = state },
                modifier = Modifier.fillMaxSize(),
            )
        }

        when {
            model == null ||
                imageState is AsyncImagePainter.State.Empty ||
                imageState is AsyncImagePainter.State.Loading -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    color = ReaderColors.RuneCyan,
                    strokeWidth = 2.5.dp,
                )
            }
            imageState is AsyncImagePainter.State.Error -> {
                Icon(
                    imageVector = Icons.Outlined.BrokenImage,
                    contentDescription = contentDescription,
                    tint = ReaderColors.TextMuted,
                    modifier = Modifier
                        .padding(24.dp)
                        .size(40.dp),
                )
            }
        }
    }
}

@Composable
private fun ChapterTransitionLoadingPage(
    isNextChapter: Boolean,
    onTapCanvas: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onTapCanvas() })
            }
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(28.dp),
                color = ReaderColors.RuneCyan,
                strokeWidth = 2.5.dp,
            )
            Text(
                text = stringResource(
                    if (isNextChapter) {
                        Res.string.reader_loading_next_chapter
                    } else {
                        Res.string.reader_loading_prev_chapter
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = ReaderColors.TextSecondary,
            )
        }
    }
}

@Composable
private fun VerticalOverscrollIndicator(
    isNextChapter: Boolean,
    isReadyToRelease: Boolean,
    modifier: Modifier = Modifier,
) {
    val accentColor = if (isReadyToRelease) ReaderColors.RuneCyan else ReaderColors.TextPrimary
    val labelRes = when {
        isNextChapter && isReadyToRelease -> Res.string.reader_release_next_chapter
        isNextChapter -> Res.string.reader_pull_next_chapter
        isReadyToRelease -> Res.string.reader_release_prev_chapter
        else -> Res.string.reader_pull_prev_chapter
    }
    Surface(
        modifier = modifier.border(
            width = 1.dp,
            color = if (isReadyToRelease) ReaderColors.RuneCyan else ReaderColors.HudBorder,
            shape = RoundedCornerShape(16.dp),
        ),
        shape = RoundedCornerShape(16.dp),
        color = ReaderColors.PillScrim,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (isNextChapter) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = accentColor,
            )
        }
    }
}

private fun maxHorizontalPan(scale: Float, size: IntSize): Float =
    ((size.width * (scale - 1f)) / 2f).coerceAtLeast(0f)

private fun maxVerticalPan(scale: Float, size: IntSize): Float =
    ((size.height * (scale - 1f)) / 2f).coerceAtLeast(0f)

private fun clampPanOffset(offset: Offset, scale: Float, size: IntSize): Offset {
    val maxX = maxHorizontalPan(scale, size)
    val maxY = maxVerticalPan(scale, size)
    return Offset(
        x = offset.x.coerceIn(-maxX, maxX),
        y = offset.y.coerceIn(-maxY, maxY),
    )
}
