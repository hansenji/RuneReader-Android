package dev.vikingsen.runereader.feature.reader.impl.epub

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.vikingsen.runereader.core.epub.EpubBlock
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.EpubFontFamily
import dev.vikingsen.runereader.core.model.EpubLayoutMode
import dev.vikingsen.runereader.core.model.EpubTextAlign
import dev.vikingsen.runereader.core.model.EpubTheme
import dev.vikingsen.runereader.core.model.ReaderColorFilter
import dev.vikingsen.runereader.core.model.ReaderScreenTimeout
import dev.vikingsen.runereader.core.model.TapZoneLayout
import dev.vikingsen.runereader.feature.reader.impl.ReaderUiState
import dev.vikingsen.runereader.feature.reader.impl.resources.Res
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_loading_chapter
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_retry
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun EpubReaderScreen(
    state: ReaderUiState.EpubReading,
    onBackClick: () -> Unit,
    onToggleHud: () -> Unit,
    onSetHudVisible: (Boolean) -> Unit,
    onSetTocVisible: (Boolean) -> Unit,
    onSetSettingsVisible: (Boolean) -> Unit,
    onSelectSpine: (spineIndex: Int, anchorId: String?) -> Unit,
    onLocatorChanged: (blockIndex: Int, charOffset: Int, currentBlock: EpubBlock?, atEndOfChapter: Boolean) -> Unit,
    onNextChapter: () -> Unit,
    onPreviousChapter: () -> Unit,
    onLinkClick: (href: String, isFootnoteRef: Boolean) -> Unit,
    onOpenLightbox: (EpubBlock.ImageBlock) -> Unit,
    onDismissLightbox: () -> Unit,
    onDismissFootnote: () -> Unit,
    onWordLongPress: (String) -> Unit = {},
    onSelectDictionaryResult: (Int) -> Unit = {},
    onSearchWiktionary: () -> Unit = {},
    onDismissDictionary: () -> Unit = {},
    onDismissTransitionBanner: () -> Unit,
    onThemeChange: (EpubTheme) -> Unit,
    onLayoutModeChange: (EpubLayoutMode) -> Unit,
    onSpreadModeChange: (DoublePageMode) -> Unit,
    onFontFamilyChange: (EpubFontFamily) -> Unit,
    onFontSizeChange: (Int) -> Unit,
    onLineHeightChange: (Float) -> Unit,
    onMarginChange: (Int) -> Unit,
    onTextAlignChange: (EpubTextAlign) -> Unit,
    onScreenTimeoutChange: (ReaderScreenTimeout) -> Unit,
    onVolumeKeysChange: (Boolean) -> Unit,
    onCustomBrightnessEnabledChange: (Boolean) -> Unit = {},
    onCustomBrightnessChange: (Float) -> Unit = {},
    onColorFilterChange: (ReaderColorFilter) -> Unit = {},
    onContrastChange: (Float) -> Unit = {},
    onTapZoneLayoutChange: (TapZoneLayout) -> Unit = {},
    onInvertTapZonesChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = remember(state.preferences.epubTheme) { state.preferences.epubTheme.toPalette() }
    val density = LocalDensity.current.density
    val styleConfig = remember(
        state.preferences.epubFontFamily,
        state.preferences.epubFontSizeSp,
        state.preferences.epubLineHeightMultiplier,
        state.preferences.epubTextAlign,
        palette,
        density,
    ) {
        EpubStyleConfig(
            fontFamily = state.preferences.epubFontFamily,
            fontSizeSp = state.preferences.epubFontSizeSp,
            lineHeightMultiplier = state.preferences.epubLineHeightMultiplier,
            textAlign = state.preferences.epubTextAlign,
            palette = palette,
            density = density,
        )
    }

    val canvasActions = remember { EpubCanvasActions() }
    var currentPageInChapter by remember(state.currentSpineIndex) { mutableIntStateOf(0) }
    var totalPagesInChapter by remember(state.currentSpineIndex) { mutableIntStateOf(0) }
    var hudInteractionTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(
        state.isHudVisible,
        state.isSettingsSheetVisible,
        state.isTocSheetVisible,
        state.activeFootnote,
        state.activeDictionaryLookup,
        hudInteractionTick,
    ) {
        if (
            state.isHudVisible &&
            !state.isSettingsSheetVisible &&
            !state.isTocSheetVisible &&
            state.activeFootnote == null &&
            state.activeDictionaryLookup == null
        ) {
            delay(EPUB_HUD_AUTO_HIDE_DELAY_MS)
            onSetHudVisible(false)
        }
    }

    LaunchedEffect(state.chapterTransitionBanner) {
        if (!state.chapterTransitionBanner.isNullOrBlank()) {
            delay(EPUB_BANNER_AUTO_HIDE_DELAY_MS)
            onDismissTransitionBanner()
        }
    }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) {
                    return@onPreviewKeyEvent false
                }
                when (keyEvent.key) {
                    Key.Escape -> {
                        when {
                            state.activeLightboxImage != null -> onDismissLightbox()
                            state.activeDictionaryLookup != null -> onDismissDictionary()
                            state.activeFootnote != null -> onDismissFootnote()
                            state.isTocSheetVisible -> onSetTocVisible(false)
                            state.isSettingsSheetVisible -> onSetSettingsVisible(false)
                            else -> onBackClick()
                        }
                        true
                    }
                    Key.VolumeUp -> {
                        if (state.volumeKeysEnabled) {
                            canvasActions.previousPage()
                            true
                        } else {
                            false
                        }
                    }
                    Key.VolumeDown -> {
                        if (state.volumeKeysEnabled) {
                            canvasActions.nextPage()
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionLeft, Key.PageUp -> {
                        canvasActions.previousPage()
                        true
                    }
                    Key.DirectionRight, Key.PageDown -> {
                        canvasActions.nextPage()
                        true
                    }
                    Key.Spacebar -> {
                        if (keyEvent.isShiftPressed) {
                            canvasActions.previousPage()
                        } else {
                            canvasActions.nextPage()
                        }
                        true
                    }
                    Key.MoveHome -> {
                        canvasActions.firstPage()
                        true
                    }
                    Key.MoveEnd -> {
                        canvasActions.lastPage()
                        true
                    }
                    else -> false
                }
            },
    ) {
        val chapter = state.chapterContent
        when {
            state.isLoadingChapter -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(color = palette.link)
                    Text(
                        text = stringResource(Res.string.epub_loading_chapter),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.secondary,
                    )
                }
            }
            state.errorMessage != null && chapter == null -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.text,
                        textAlign = TextAlign.Center,
                    )
                    Button(onClick = { onSelectSpine(state.currentSpineIndex, null) }) {
                        Text(text = stringResource(Res.string.reader_retry))
                    }
                }
            }
            chapter != null -> {
                EpubPageCanvas(
                    state = state,
                    chapter = chapter,
                    styleConfig = styleConfig,
                    canvasActions = canvasActions,
                    onToggleHud = onToggleHud,
                    onLocatorChanged = onLocatorChanged,
                    onPageProgressChanged = { pageIdx, total ->
                        currentPageInChapter = pageIdx
                        totalPagesInChapter = total
                    },
                    onNextChapter = onNextChapter,
                    onPreviousChapter = onPreviousChapter,
                    onLinkClick = onLinkClick,
                    onImageClick = onOpenLightbox,
                    onWordLongPress = onWordLongPress,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        EpubHudOverlay(
            state = state,
            palette = palette,
            currentPageInChapter = currentPageInChapter,
            totalPagesInChapter = totalPagesInChapter,
            onBackClick = onBackClick,
            onOpenToc = {
                hudInteractionTick++
                onSetTocVisible(true)
            },
            onOpenSettings = {
                hudInteractionTick++
                onSetSettingsVisible(true)
            },
            onSelectSpine = { spineIndex ->
                hudInteractionTick++
                onSelectSpine(spineIndex, null)
            },
            onPreviousChapter = {
                hudInteractionTick++
                onPreviousChapter()
            },
            onNextChapter = {
                hudInteractionTick++
                onNextChapter()
            },
        )

        if (state.isTocSheetVisible) {
            EpubTocSheet(
                book = state.book,
                currentSpineIndex = state.currentSpineIndex,
                palette = palette,
                onSelectEntry = { spineIndex, anchorId ->
                    onSelectSpine(spineIndex, anchorId)
                },
                onDismiss = {
                    onSetTocVisible(false)
                    hudInteractionTick++
                },
            )
        }

        if (state.isSettingsSheetVisible) {
            EpubSettingsSheet(
                preferences = state.preferences,
                screenTimeout = state.screenTimeout,
                volumeKeysEnabled = state.volumeKeysEnabled,
                palette = palette,
                onDismiss = {
                    onSetSettingsVisible(false)
                    hudInteractionTick++
                },
                onThemeChange = onThemeChange,
                onLayoutModeChange = onLayoutModeChange,
                onSpreadModeChange = onSpreadModeChange,
                onFontFamilyChange = onFontFamilyChange,
                onFontSizeChange = onFontSizeChange,
                onLineHeightChange = onLineHeightChange,
                onMarginChange = onMarginChange,
                onTextAlignChange = onTextAlignChange,
                onScreenTimeoutChange = onScreenTimeoutChange,
                onVolumeKeysChange = onVolumeKeysChange,
                onCustomBrightnessEnabledChange = onCustomBrightnessEnabledChange,
                onCustomBrightnessChange = onCustomBrightnessChange,
                onColorFilterChange = onColorFilterChange,
                onContrastChange = onContrastChange,
                onTapZoneLayoutChange = onTapZoneLayoutChange,
                onInvertTapZonesChange = onInvertTapZonesChange,
            )
        }

        val activeFootnote = state.activeFootnote
        if (activeFootnote != null) {
            EpubFootnoteSheet(
                footnote = activeFootnote,
                styleConfig = styleConfig,
                onLinkClick = onLinkClick,
                onDismiss = onDismissFootnote,
            )
        }

        val activeDictionary = state.activeDictionaryLookup
        if (activeDictionary != null) {
            EpubDictionarySheet(
                lookup = activeDictionary,
                styleConfig = styleConfig,
                onSelectResultIndex = onSelectDictionaryResult,
                onSearchWiktionary = onSearchWiktionary,
                onDismiss = onDismissDictionary,
            )
        }

        val lightboxImage = state.activeLightboxImage
        if (lightboxImage != null) {
            val documentId = state.chapterInfo.localComicId ?: -state.chapterInfo.chapterId.toLong()
            EpubIllustrationLightbox(
                documentId = documentId,
                epubUri = state.book.uri,
                image = lightboxImage,
                onDismiss = onDismissLightbox,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private const val EPUB_HUD_AUTO_HIDE_DELAY_MS = 4_000L
private const val EPUB_BANNER_AUTO_HIDE_DELAY_MS = 2_000L
