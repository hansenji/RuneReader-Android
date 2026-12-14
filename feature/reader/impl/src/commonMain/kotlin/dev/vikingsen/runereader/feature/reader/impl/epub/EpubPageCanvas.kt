package dev.vikingsen.runereader.feature.reader.impl.epub

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.vikingsen.runereader.core.dictionary.WordNormalizer
import dev.vikingsen.runereader.core.epub.EpubBlock
import dev.vikingsen.runereader.core.epub.EpubChapterContent
import dev.vikingsen.runereader.core.epub.EpubInline
import dev.vikingsen.runereader.core.epub.EpubResourceRequest
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.EpubLayoutMode
import dev.vikingsen.runereader.feature.reader.impl.ReaderUiState
import dev.vikingsen.runereader.feature.reader.impl.TapZoneAction
import dev.vikingsen.runereader.feature.reader.impl.applyReaderColorFilter
import dev.vikingsen.runereader.feature.reader.impl.buildReaderColorFilter
import dev.vikingsen.runereader.feature.reader.impl.resolveTapZone
import dev.vikingsen.runereader.feature.reader.impl.resources.Res
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_chapter_fallback
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_chapter_progress
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_empty_chapter
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_illustration_cd
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_page_in_chapter
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_next_chapter
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_prev_chapter
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs

internal class EpubCanvasActions {
    var nextPage: () -> Unit = {}
    var previousPage: () -> Unit = {}
    var firstPage: () -> Unit = {}
    var lastPage: () -> Unit = {}
}

@Composable
internal fun EpubPageCanvas(
    state: ReaderUiState.EpubReading,
    chapter: EpubChapterContent,
    styleConfig: EpubStyleConfig,
    canvasActions: EpubCanvasActions,
    onToggleHud: () -> Unit,
    onLocatorChanged: (blockIndex: Int, charOffset: Int, currentBlock: EpubBlock?, atEndOfChapter: Boolean) -> Unit,
    onPageProgressChanged: (currentPageInChapter: Int, totalPagesInChapter: Int) -> Unit,
    onNextChapter: () -> Unit,
    onPreviousChapter: () -> Unit,
    onLinkClick: (href: String, isFootnoteRef: Boolean) -> Unit,
    onImageClick: (EpubBlock.ImageBlock) -> Unit,
    onWordLongPress: (word: String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val documentId = state.chapterInfo.localComicId ?: -state.chapterInfo.chapterId.toLong()
    val highlightedWord = state.activeDictionaryLookup?.queryWord
    val colorFilter = remember(state.preferences.readerColorFilter, state.preferences.readerContrast) {
        buildReaderColorFilter(
            filter = state.preferences.readerColorFilter,
            contrast = state.preferences.readerContrast,
        )
    }
    val filteredModifier = modifier.applyReaderColorFilter(colorFilter)
    when (state.preferences.epubLayoutMode) {
        EpubLayoutMode.PAGINATED -> {
            EpubPaginatedCanvas(
                state = state,
                chapter = chapter,
                documentId = documentId,
                styleConfig = styleConfig,
                canvasActions = canvasActions,
                onToggleHud = onToggleHud,
                onLocatorChanged = onLocatorChanged,
                onPageProgressChanged = onPageProgressChanged,
                onNextChapter = onNextChapter,
                onPreviousChapter = onPreviousChapter,
                onLinkClick = onLinkClick,
                onImageClick = onImageClick,
                onWordLongPress = onWordLongPress,
                highlightedWord = highlightedWord,
                modifier = filteredModifier,
            )
        }
        EpubLayoutMode.SCROLL -> {
            EpubScrollCanvas(
                state = state,
                chapter = chapter,
                documentId = documentId,
                styleConfig = styleConfig,
                canvasActions = canvasActions,
                onToggleHud = onToggleHud,
                onLocatorChanged = onLocatorChanged,
                onPageProgressChanged = onPageProgressChanged,
                onNextChapter = onNextChapter,
                onPreviousChapter = onPreviousChapter,
                onLinkClick = onLinkClick,
                onImageClick = onImageClick,
                onWordLongPress = onWordLongPress,
                highlightedWord = highlightedWord,
                modifier = filteredModifier,
            )
        }
    }
}

@Composable
private fun EpubPaginatedCanvas(
    state: ReaderUiState.EpubReading,
    chapter: EpubChapterContent,
    documentId: Long,
    styleConfig: EpubStyleConfig,
    canvasActions: EpubCanvasActions,
    onToggleHud: () -> Unit,
    onLocatorChanged: (blockIndex: Int, charOffset: Int, currentBlock: EpubBlock?, atEndOfChapter: Boolean) -> Unit,
    onPageProgressChanged: (currentPageInChapter: Int, totalPagesInChapter: Int) -> Unit,
    onNextChapter: () -> Unit,
    onPreviousChapter: () -> Unit,
    onLinkClick: (href: String, isFootnoteRef: Boolean) -> Unit,
    onImageClick: (EpubBlock.ImageBlock) -> Unit,
    onWordLongPress: (word: String) -> Unit,
    highlightedWord: String?,
    modifier: Modifier = Modifier,
) {
    val palette = styleConfig.palette
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val coroutineScope = rememberCoroutineScope()
    val marginDp = state.preferences.epubHorizontalMarginDp.dp
    val footerHeightDp = 30.dp
    val topPaddingDp = 16.dp
    val spineGapDp = 28.dp
    var footerPageIndex by remember(chapter.spineIndex) { mutableStateOf(0) }
    var footerTotalPages by remember(chapter.spineIndex) { mutableStateOf(1) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .windowInsetsPadding(
                WindowInsets.displayCutout.union(
                    WindowInsets(top = 16.dp, bottom = 24.dp),
                ),
            ),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            val isWideScreen = maxWidth >= 720.dp
            val useDouble = when (state.preferences.epubSpreadMode) {
                DoublePageMode.AUTO -> isWideScreen
                DoublePageMode.ALWAYS -> true
                DoublePageMode.OFF -> false
            }

            val pageWidthPx = remember(maxWidth, marginDp, useDouble, density) {
                with(density) {
                    val usableWidth = (maxWidth - marginDp * 2).toPx()
                    if (useDouble) {
                        ((usableWidth - spineGapDp.toPx()) / 2f).toInt().coerceAtLeast(1)
                    } else {
                        usableWidth.toInt().coerceAtLeast(1)
                    }
                }
            }
            val pageHeightPx = remember(maxHeight, topPaddingDp, density) {
                with(density) {
                    (maxHeight - topPaddingDp - 8.dp).toPx().toInt().coerceAtLeast(1)
                }
            }

            val pages = remember(chapter, pageWidthPx, pageHeightPx, styleConfig) {
                EpubPaginator.paginate(
                    chapter = chapter,
                    textMeasurer = textMeasurer,
                    pageWidthPx = pageWidthPx,
                    pageHeightPx = pageHeightPx,
                    styleConfig = styleConfig,
                )
            }
            val spreads = remember(pages, state.preferences.epubSpreadMode, isWideScreen) {
                buildEpubSpreads(
                    pages = pages,
                    spreadMode = state.preferences.epubSpreadMode,
                    isWideScreen = isWideScreen,
                )
            }

            val targetSpreadIndex = remember(
                spreads,
                state.locator.blockIndex,
                state.locator.charOffset,
                state.startAtEnd,
                state.navigationEventId,
            ) {
                if (spreads.isEmpty()) {
                    0
                } else if (state.startAtEnd) {
                    spreads.lastIndex
                } else {
                    val pageIdx = findPageIndexForLocator(
                        pages = pages,
                        blockIndex = state.locator.blockIndex,
                        charOffset = state.locator.charOffset,
                    )
                    findSpreadIndexForPage(spreads, pageIdx)
                }
            }

            val pagerState = rememberPagerState(
                initialPage = targetSpreadIndex.coerceIn(0, (spreads.size - 1).coerceAtLeast(0)),
                pageCount = { spreads.size.coerceAtLeast(1) },
            )

            // Sync pager when spreads recompute (font size / rotation) or explicit navigation occurs,
            // then collect settled spread changes without racing against the restore jump.
            LaunchedEffect(chapter.spineIndex, spreads, state.navigationEventId) {
                val clamped = targetSpreadIndex.coerceIn(0, (spreads.size - 1).coerceAtLeast(0))
                if (pagerState.currentPage != clamped) {
                    pagerState.scrollToPage(clamped)
                }
                snapshotFlow { pagerState.settledPage }
                    .distinctUntilChanged()
                    .collect { spreadIdx ->
                        val spread = spreads.getOrNull(spreadIdx) ?: return@collect
                        val primaryPage = spread.primaryPage
                        footerPageIndex = primaryPage.pageIndexInChapter
                        footerTotalPages = pages.size
                        onPageProgressChanged(primaryPage.pageIndexInChapter, pages.size)
                        val block = chapter.blocks.firstOrNull { it.blockIndex == primaryPage.firstBlockIndex }
                        val atEnd = spreadIdx >= spreads.lastIndex
                        onLocatorChanged(
                            primaryPage.firstBlockIndex,
                            primaryPage.firstCharOffset,
                            block,
                            atEnd,
                        )
                    }
            }

            val goNext: () -> Unit = {
                if (pagerState.currentPage < spreads.lastIndex) {
                    coroutineScope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                } else {
                    onNextChapter()
                }
            }
            val goPrev: () -> Unit = {
                if (pagerState.currentPage > 0) {
                    coroutineScope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                } else {
                    onPreviousChapter()
                }
            }

            SideEffect(canvasActions, pagerState, spreads.size, onNextChapter, onPreviousChapter) {
                canvasActions.nextPage = goNext
                canvasActions.previousPage = goPrev
                canvasActions.firstPage = {
                    coroutineScope.launch { pagerState.animateScrollToPage(0) }
                }
                canvasActions.lastPage = {
                    coroutineScope.launch {
                        pagerState.animateScrollToPage((spreads.size - 1).coerceAtLeast(0))
                    }
                }
            }

            // Edge-overscroll chapter transition
            var overscrollAccumPx by remember { mutableFloatStateOf(0f) }
            val overscrollThresholdPx = with(density) { 72.dp.toPx() }
            val edgeNestedScroll = remember(pagerState, spreads.size, onNextChapter, onPreviousChapter) {
                object : NestedScrollConnection {
                    override fun onPostScroll(
                        consumed: Offset,
                        available: Offset,
                        source: NestedScrollSource,
                    ): Offset {
                        if (source == NestedScrollSource.UserInput && abs(available.x) > 0.5f) {
                            if (available.x < 0f && pagerState.currentPage >= spreads.lastIndex) {
                                overscrollAccumPx += available.x
                                if (overscrollAccumPx <= -overscrollThresholdPx) {
                                    overscrollAccumPx = 0f
                                    onNextChapter()
                                }
                            } else if (available.x > 0f && pagerState.currentPage <= 0) {
                                overscrollAccumPx += available.x
                                if (overscrollAccumPx >= overscrollThresholdPx) {
                                    overscrollAccumPx = 0f
                                    onPreviousChapter()
                                }
                            }
                        }
                        return Offset.Zero
                    }

                    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                        overscrollAccumPx = 0f
                        return Velocity.Zero
                    }
                }
            }

            var containerSize by remember { mutableStateOf(IntSize.Zero) }
            var containerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
            val tapZoneLayout = state.preferences.tapZoneLayout
            val invertTapZones = state.preferences.invertTapZones
            val handleTapZone: (Offset) -> Unit = { tapOffset ->
                val width = containerSize.width.toFloat()
                val height = containerSize.height.toFloat()
                if (width > 0f && height > 0f) {
                    when (
                        resolveTapZone(
                            normalizedX = tapOffset.x / width,
                            normalizedY = tapOffset.y / height,
                            layout = tapZoneLayout,
                            isRtl = false,
                            invert = invertTapZones,
                        )
                    ) {
                        TapZoneAction.PREVIOUS_PAGE -> goPrev()
                        TapZoneAction.NEXT_PAGE -> goNext()
                        TapZoneAction.TOGGLE_HUD -> onToggleHud()
                    }
                } else {
                    onToggleHud()
                }
            }
            val handleTextFallbackTap: (Offset?) -> Unit = { windowOffset ->
                val coords = containerCoords
                if (windowOffset != null && coords != null && coords.isAttached) {
                    handleTapZone(coords.windowToLocal(windowOffset))
                } else {
                    onToggleHud()
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { containerSize = it }
                    .onGloballyPositioned { containerCoords = it }
                    .nestedScroll(edgeNestedScroll)
                    .pointerInput(goPrev, goNext, onToggleHud, tapZoneLayout, invertTapZones) {
                        detectTapGestures(onTap = handleTapZone)
                    },
            ) {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    modifier = Modifier.fillMaxSize(),
                ) { spreadIdx ->
                    val spread = spreads.getOrNull(spreadIdx)
                    if (spread != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(
                                    start = marginDp,
                                    end = marginDp,
                                    top = topPaddingDp,
                                    bottom = 8.dp,
                                ),
                        ) {
                            when (spread) {
                                is EpubSpread.Single -> {
                                    EpubSinglePageContent(
                                        page = spread.page,
                                        documentId = documentId,
                                        epubUri = state.book.uri,
                                        styleConfig = styleConfig,
                                        onLinkClick = onLinkClick,
                                        onImageClick = onImageClick,
                                        onFallbackTap = handleTextFallbackTap,
                                        onWordLongPress = onWordLongPress,
                                        highlightedWord = highlightedWord,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                is EpubSpread.Double -> {
                                    Row(
                                        modifier = Modifier.fillMaxSize(),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        EpubSinglePageContent(
                                            page = spread.leading,
                                            documentId = documentId,
                                            epubUri = state.book.uri,
                                            styleConfig = styleConfig,
                                            onLinkClick = onLinkClick,
                                            onImageClick = onImageClick,
                                            onFallbackTap = handleTextFallbackTap,
                                            onWordLongPress = onWordLongPress,
                                            highlightedWord = highlightedWord,
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight(),
                                        )
                                        Box(
                                            modifier = Modifier
                                                .width(spineGapDp)
                                                .fillMaxHeight(),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .width(1.dp)
                                                    .fillMaxHeight(0.92f)
                                                    .background(palette.divider),
                                            )
                                        }
                                        if (spread.trailing != null) {
                                            EpubSinglePageContent(
                                                page = spread.trailing,
                                                documentId = documentId,
                                                epubUri = state.book.uri,
                                                styleConfig = styleConfig,
                                                onLinkClick = onLinkClick,
                                                onImageClick = onImageClick,
                                                onFallbackTap = handleTextFallbackTap,
                                                onWordLongPress = onWordLongPress,
                                                highlightedWord = highlightedWord,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxHeight(),
                                            )
                                        } else {
                                            Spacer(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxHeight(),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Subtle Footer
        val chapterTitle = chapter.title?.takeIf { it.isNotBlank() }
            ?: state.book.spine.getOrNull(state.currentSpineIndex)?.title?.takeIf { it.isNotBlank() }
            ?: stringResource(Res.string.epub_chapter_fallback, state.currentSpineIndex + 1)
        val totalSpines = state.book.spine.size.coerceAtLeast(1)

        EpubPageFooter(
            chapterTitle = chapterTitle,
            currentPageInChapter = footerPageIndex,
            totalPagesInChapter = footerTotalPages,
            spineIndex = state.currentSpineIndex,
            totalSpines = totalSpines,
            palette = palette,
            marginDp = marginDp,
            modifier = Modifier
                .fillMaxWidth()
                .height(footerHeightDp),
        )
    }
}

@Composable
private fun EpubPageFooter(
    chapterTitle: String,
    currentPageInChapter: Int,
    totalPagesInChapter: Int,
    spineIndex: Int,
    totalSpines: Int,
    palette: EpubThemePalette,
    marginDp: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.padding(horizontal = marginDp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = chapterTitle,
            style = MaterialTheme.typography.labelSmall,
            color = palette.secondary.copy(alpha = 0.78f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = "${stringResource(Res.string.epub_page_in_chapter, currentPageInChapter + 1, totalPagesInChapter.coerceAtLeast(1))}  •  ${stringResource(Res.string.epub_chapter_progress, spineIndex + 1, totalSpines)}",
            style = MaterialTheme.typography.labelSmall,
            color = palette.secondary.copy(alpha = 0.78f),
        )
    }
}

@Composable
private fun EpubSinglePageContent(
    page: EpubPage,
    documentId: Long,
    epubUri: String,
    styleConfig: EpubStyleConfig,
    onLinkClick: (href: String, isFootnoteRef: Boolean) -> Unit,
    onImageClick: (EpubBlock.ImageBlock) -> Unit,
    onFallbackTap: (Offset?) -> Unit,
    onWordLongPress: (String) -> Unit,
    highlightedWord: String?,
    modifier: Modifier = Modifier,
) {
    val palette = styleConfig.palette
    if (page.slices.isEmpty()) {
        Box(
            modifier = modifier,
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(Res.string.epub_empty_chapter),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.secondary,
                textAlign = TextAlign.Center,
            )
        }
        return
    }

    val isFullPageImage = page.slices.size == 1 &&
        (page.slices.first() as? EpubPageSlice.ImageSlice)?.image?.isFullPage == true

    if (isFullPageImage) {
        val imageSlice = page.slices.first() as EpubPageSlice.ImageSlice
        Box(
            modifier = modifier,
            contentAlignment = Alignment.Center,
        ) {
            EpubImageBlockView(
                documentId = documentId,
                epubUri = epubUri,
                image = imageSlice.image,
                palette = palette,
                isFullPage = true,
                onClick = { onImageClick(imageSlice.image) },
                modifier = Modifier.fillMaxSize(),
            )
        }
        return
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Top,
    ) {
        page.slices.forEach { slice ->
            when (slice) {
                is EpubPageSlice.TextSlice -> {
                    val inset = styleConfig.horizontalInsetDp(slice.style)
                    val textStyle = styleConfig.textStyleFor(slice.style, isIndented = slice.isIndented)
                    val spacingAfter = styleConfig.spacingAfterDp(slice.style)

                    if (slice.style == EpubSliceStyle.CODE) {
                        Surface(
                            color = palette.surface,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = inset),
                        ) {
                            EpubInteractiveText(
                                text = slice.text,
                                style = textStyle,
                                linkTargets = slice.linkTargets,
                                onLinkClick = onLinkClick,
                                onNonLinkTap = onFallbackTap,
                                onWordLongPress = onWordLongPress,
                                highlightedWord = highlightedWord,
                                highlightColor = palette.link.copy(alpha = 0.25f),
                                modifier = Modifier.padding(8.dp),
                            )
                        }
                    } else if (slice.style == EpubSliceStyle.BLOCKQUOTE) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = inset / 2, end = inset),
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(20.dp)
                                    .background(palette.divider, RoundedCornerShape(2.dp)),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            EpubInteractiveText(
                                text = slice.text,
                                style = textStyle,
                                linkTargets = slice.linkTargets,
                                onLinkClick = onLinkClick,
                                onNonLinkTap = onFallbackTap,
                                onWordLongPress = onWordLongPress,
                                highlightedWord = highlightedWord,
                                highlightColor = palette.link.copy(alpha = 0.25f),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        EpubInteractiveText(
                            text = slice.text,
                            style = textStyle,
                            linkTargets = slice.linkTargets,
                            onLinkClick = onLinkClick,
                            onNonLinkTap = onFallbackTap,
                            onWordLongPress = onWordLongPress,
                            highlightedWord = highlightedWord,
                            highlightColor = palette.link.copy(alpha = 0.25f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = inset),
                        )
                    }
                    Spacer(modifier = Modifier.height(spacingAfter))
                }
                is EpubPageSlice.ImageSlice -> {
                    EpubImageBlockView(
                        documentId = documentId,
                        epubUri = epubUri,
                        image = slice.image,
                        palette = palette,
                        isFullPage = false,
                        onClick = { onImageClick(slice.image) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                    )
                }
                is EpubPageSlice.HorizontalRuleSlice -> {
                    HorizontalDivider(
                        color = palette.divider,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun EpubScrollCanvas(
    state: ReaderUiState.EpubReading,
    chapter: EpubChapterContent,
    documentId: Long,
    styleConfig: EpubStyleConfig,
    canvasActions: EpubCanvasActions,
    onToggleHud: () -> Unit,
    onLocatorChanged: (blockIndex: Int, charOffset: Int, currentBlock: EpubBlock?, atEndOfChapter: Boolean) -> Unit,
    onPageProgressChanged: (currentPageInChapter: Int, totalPagesInChapter: Int) -> Unit,
    onNextChapter: () -> Unit,
    onPreviousChapter: () -> Unit,
    onLinkClick: (href: String, isFootnoteRef: Boolean) -> Unit,
    onImageClick: (EpubBlock.ImageBlock) -> Unit,
    onWordLongPress: (String) -> Unit,
    highlightedWord: String?,
    modifier: Modifier = Modifier,
) {
    val palette = styleConfig.palette
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val marginDp = state.preferences.epubHorizontalMarginDp.dp
    val canGoPrev = state.currentSpineIndex > 0 || state.chapterInfo.prevChapterId != null
    val canGoNext = state.currentSpineIndex < state.book.spine.lastIndex || state.chapterInfo.nextChapterId != null

    LaunchedEffect(chapter.spineIndex, state.navigationEventId) {
        onPageProgressChanged(0, 0)
        val targetIdx = if (state.startAtEnd) {
            (chapter.blocks.size).coerceAtLeast(0)
        } else {
            val found = chapter.blocks.indexOfFirst { it.blockIndex >= state.locator.blockIndex }
            if (found >= 0) found + 1 else 0
        }
        listState.scrollToItem(targetIdx.coerceIn(0, chapter.blocks.size))
    }

    LaunchedEffect(listState, chapter) {
        snapshotFlow {
            val firstVisible = listState.firstVisibleItemIndex
            val atBottom = !listState.canScrollForward
            firstVisible to atBottom
        }
            .distinctUntilChanged()
            .collect { (firstVisible, atBottom) ->
                val blockIdxInList = (firstVisible - 1).coerceIn(0, (chapter.blocks.size - 1).coerceAtLeast(0))
                val block = chapter.blocks.getOrNull(blockIdxInList)
                if (block != null) {
                    onLocatorChanged(block.blockIndex, 0, block, atBottom)
                }
            }
    }

    SideEffect(canvasActions, listState, chapter, onNextChapter, onPreviousChapter) {
        canvasActions.nextPage = {
            coroutineScope.launch {
                val viewport = listState.layoutInfo.viewportSize.height.toFloat().coerceAtLeast(400f)
                if (listState.canScrollForward) {
                    listState.scrollBy(viewport * 0.85f)
                } else {
                    onNextChapter()
                }
            }
        }
        canvasActions.previousPage = {
            coroutineScope.launch {
                val viewport = listState.layoutInfo.viewportSize.height.toFloat().coerceAtLeast(400f)
                if (listState.canScrollBackward) {
                    listState.scrollBy(-viewport * 0.85f)
                } else {
                    onPreviousChapter()
                }
            }
        }
        canvasActions.firstPage = {
            coroutineScope.launch { listState.scrollToItem(0) }
        }
        canvasActions.lastPage = {
            coroutineScope.launch { listState.scrollToItem(chapter.blocks.size) }
        }
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(
            start = marginDp,
            end = marginDp,
            top = 32.dp,
            bottom = 48.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .windowInsetsPadding(WindowInsets.displayCutout)
            .pointerInput(onToggleHud) {
                detectTapGestures(onTap = { onToggleHud() })
            },
    ) {
        item(
            key = "prev_chapter_btn",
            contentType = "chapter_nav_button",
        ) {
            if (canGoPrev) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    OutlinedButton(onClick = onPreviousChapter) {
                        Text(
                            text = stringResource(Res.string.reader_prev_chapter),
                            color = palette.link,
                        )
                    }
                }
            }
        }

        if (chapter.blocks.isEmpty()) {
            item(
                key = "empty_chapter",
                contentType = "empty_chapter",
            ) {
                Text(
                    text = stringResource(Res.string.epub_empty_chapter),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.secondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                )
            }
        } else {
            items(
                items = chapter.blocks,
                key = { it.blockIndex },
                contentType = { it::class },
            ) { block ->
                EpubScrollBlockItem(
                    block = block,
                    documentId = documentId,
                    epubUri = state.book.uri,
                    styleConfig = styleConfig,
                    onLinkClick = onLinkClick,
                    onImageClick = onImageClick,
                    onFallbackTap = { onToggleHud() },
                    onWordLongPress = onWordLongPress,
                    highlightedWord = highlightedWord,
                )
            }
        }

        item(
            key = "next_chapter_btn",
            contentType = "chapter_nav_button",
        ) {
            if (canGoNext) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    OutlinedButton(onClick = onNextChapter) {
                        Text(
                            text = stringResource(Res.string.reader_next_chapter),
                            color = palette.link,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EpubScrollBlockItem(
    block: EpubBlock,
    documentId: Long,
    epubUri: String,
    styleConfig: EpubStyleConfig,
    onLinkClick: (href: String, isFootnoteRef: Boolean) -> Unit,
    onImageClick: (EpubBlock.ImageBlock) -> Unit,
    onFallbackTap: (Offset?) -> Unit,
    onWordLongPress: (String) -> Unit,
    highlightedWord: String?,
) {
    val palette = styleConfig.palette
    val highlightColor = palette.link.copy(alpha = 0.25f)
    when (block) {
        is EpubBlock.Heading -> {
            val style = when (block.level) {
                1 -> EpubSliceStyle.HEADING_1
                2 -> EpubSliceStyle.HEADING_2
                3 -> EpubSliceStyle.HEADING_3
                else -> EpubSliceStyle.HEADING_4
            }
            val (annotated, links) = remember(block.inlines, palette, styleConfig.fontSizeSp) {
                EpubPaginator.buildAnnotatedText(block.inlines, palette, styleConfig.fontSizeSp)
            }
            EpubInteractiveText(
                text = annotated,
                style = styleConfig.textStyleFor(style),
                linkTargets = links,
                onLinkClick = onLinkClick,
                onNonLinkTap = onFallbackTap,
                onWordLongPress = onWordLongPress,
                highlightedWord = highlightedWord,
                highlightColor = highlightColor,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        is EpubBlock.Paragraph -> {
            val (annotated, links) = remember(block.inlines, palette, styleConfig.fontSizeSp) {
                EpubPaginator.buildAnnotatedText(block.inlines, palette, styleConfig.fontSizeSp)
            }
            EpubInteractiveText(
                text = annotated,
                style = styleConfig.textStyleFor(EpubSliceStyle.PARAGRAPH, isIndented = block.isIndented),
                linkTargets = links,
                onLinkClick = onLinkClick,
                onNonLinkTap = onFallbackTap,
                onWordLongPress = onWordLongPress,
                highlightedWord = highlightedWord,
                highlightColor = highlightColor,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        is EpubBlock.Blockquote -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                block.blocks.forEach { child ->
                    EpubScrollBlockItem(
                        block = child,
                        documentId = documentId,
                        epubUri = epubUri,
                        styleConfig = styleConfig,
                        onLinkClick = onLinkClick,
                        onImageClick = onImageClick,
                        onFallbackTap = onFallbackTap,
                        onWordLongPress = onWordLongPress,
                        highlightedWord = highlightedWord,
                    )
                }
            }
        }
        is EpubBlock.ListBlock -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                block.items.forEachIndexed { idx, itemInlines ->
                    val prefix = if (block.ordered) "${idx + 1}. " else "• "
                    val (annotated, links) = remember(itemInlines, prefix, palette, styleConfig.fontSizeSp) {
                        EpubPaginator.buildAnnotatedText(
                            listOf(EpubInline.Text(prefix)) + itemInlines,
                            palette,
                            styleConfig.fontSizeSp,
                        )
                    }
                    EpubInteractiveText(
                        text = annotated,
                        style = styleConfig.textStyleFor(EpubSliceStyle.LIST_ITEM),
                        linkTargets = links,
                        onLinkClick = onLinkClick,
                        onNonLinkTap = onFallbackTap,
                        onWordLongPress = onWordLongPress,
                        highlightedWord = highlightedWord,
                        highlightColor = highlightColor,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        is EpubBlock.CodeBlock -> {
            Surface(
                color = palette.surface,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = block.text,
                    style = styleConfig.textStyleFor(EpubSliceStyle.CODE),
                    modifier = Modifier.padding(10.dp),
                )
            }
        }
        is EpubBlock.ImageBlock -> {
            EpubImageBlockView(
                documentId = documentId,
                epubUri = epubUri,
                image = block,
                palette = palette,
                isFullPage = false,
                onClick = { onImageClick(block) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
            )
        }
        is EpubBlock.HorizontalRule -> {
            HorizontalDivider(
                color = palette.divider,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun EpubImageBlockView(
    documentId: Long,
    epubUri: String,
    image: EpubBlock.ImageBlock,
    palette: EpubThemePalette,
    isFullPage: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val model = remember(documentId, epubUri, image.href) {
        EpubResourceRequest(
            documentId = documentId,
            epubUri = epubUri,
            resourcePath = image.href,
        )
    }
    Column(
        modifier = modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AsyncImage(
            model = model,
            contentDescription = image.alt?.takeIf { it.isNotBlank() }
                ?: image.caption?.takeIf { it.isNotBlank() }
                ?: stringResource(Res.string.epub_illustration_cd),
            contentScale = ContentScale.Fit,
            modifier = if (isFullPage) {
                Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
            } else {
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp)
                    .clip(RoundedCornerShape(8.dp))
            },
        )
        val caption = image.caption?.takeIf { it.isNotBlank() }
        if (caption != null) {
            Text(
                text = caption,
                style = MaterialTheme.typography.bodySmall,
                color = palette.secondary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun EpubInteractiveText(
    text: AnnotatedString,
    style: TextStyle,
    linkTargets: List<EpubLinkSpan>,
    onLinkClick: (href: String, isFootnoteRef: Boolean) -> Unit,
    onNonLinkTap: ((Offset?) -> Unit)? = null,
    onWordLongPress: ((String) -> Unit)? = null,
    highlightedWord: String? = null,
    highlightColor: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
    modifier: Modifier = Modifier,
) {
    val renderedText = remember(text, highlightedWord, highlightColor) {
        if (highlightedWord.isNullOrBlank() || highlightColor == androidx.compose.ui.graphics.Color.Unspecified) {
            text
        } else {
            buildAnnotatedString {
                append(text)
                val target = highlightedWord
                var searchFrom = 0
                while (searchFrom < text.length) {
                    val idx = text.text.indexOf(target, startIndex = searchFrom, ignoreCase = true)
                    if (idx < 0) break
                    val end = idx + target.length
                    val leftBoundary = idx == 0 || !text.text[idx - 1].isLetter()
                    val rightBoundary = end >= text.length || !text.text[end].isLetter()
                    if (leftBoundary && rightBoundary) {
                        addStyle(SpanStyle(background = highlightColor), idx, end)
                    }
                    searchFrom = end
                }
            }
        }
    }

    if (linkTargets.isEmpty() && onWordLongPress == null) {
        Text(
            text = renderedText,
            style = style,
            modifier = modifier,
        )
        return
    }

    var layoutResult by remember(renderedText) { mutableStateOf<TextLayoutResult?>(null) }
    var textCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Text(
        text = renderedText,
        style = style,
        onTextLayout = { layoutResult = it },
        modifier = modifier
            .onGloballyPositioned { textCoords = it }
            .pointerInput(renderedText, linkTargets, onLinkClick, onNonLinkTap, onWordLongPress) {
                detectTapGestures(
                    onTap = { tapOffset ->
                        val result = layoutResult
                        if (result != null && linkTargets.isNotEmpty()) {
                            val charOffset = result.getOffsetForPosition(tapOffset)
                            val hit = linkTargets.firstOrNull { charOffset in it.start until it.end }
                            if (hit != null) {
                                onLinkClick(hit.href, hit.isFootnoteRef)
                                return@detectTapGestures
                            }
                        }
                        val windowPos = textCoords?.takeIf { it.isAttached }?.localToWindow(tapOffset)
                        onNonLinkTap?.invoke(windowPos)
                    },
                    onLongPress = if (onWordLongPress != null) {
                        { pressOffset ->
                            val result = layoutResult
                            if (result != null) {
                                val charOffset = result.getOffsetForPosition(pressOffset)
                                val span = WordNormalizer.extractWordAt(renderedText.text, charOffset)
                                if (span != null) {
                                    onWordLongPress(span.word)
                                }
                            }
                        }
                    } else {
                        null
                    },
                )
            },
    )
}
