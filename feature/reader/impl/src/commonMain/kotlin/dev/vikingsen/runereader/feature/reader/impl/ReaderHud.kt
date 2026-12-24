package dev.vikingsen.runereader.feature.reader.impl

import dev.vikingsen.runereader.feature.reader.impl.resources.*

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewDay
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.vikingsen.runereader.core.model.GuidedViewMode
import dev.vikingsen.runereader.core.model.ReaderMode
import kotlin.math.roundToInt

@Composable
internal fun ReaderHudOverlay(
    state: ReaderUiState.Reading,
    onBackClick: () -> Unit,
    onToggleHud: () -> Unit,
    onCycleReadingMode: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleGuidedView: () -> Unit,
    onScrubStart: () -> Unit,
    onScrubEnd: () -> Unit,
    onScrubToPage: (Int) -> Unit,
    onRequestPage: (Int) -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = state.isHudVisible,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            ReaderTopBar(
                state = state,
                onBackClick = onBackClick,
                onCycleReadingMode = onCycleReadingMode,
                onOpenSettings = onOpenSettings,
                onToggleGuidedView = onToggleGuidedView,
            )
        }

        AnimatedVisibility(
            visible = state.isHudVisible,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            ReaderBottomBar(
                state = state,
                onScrubStart = onScrubStart,
                onScrubEnd = onScrubEnd,
                onScrubToPage = onScrubToPage,
                onRequestPage = onRequestPage,
                onPreviousChapter = onPreviousChapter,
                onNextChapter = onNextChapter,
            )
        }

        val transitionBannerLabel = state.chapterInfo.chapterTitle.ifBlank {
            state.chapterInfo.seriesName
        }
        AnimatedVisibility(
            visible = state.showChapterTransitionBanner &&
                !state.isHudVisible &&
                transitionBannerLabel.isNotBlank(),
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                    ),
                )
                .padding(horizontal = 24.dp, vertical = 12.dp),
        ) {
            Surface(
                color = ReaderColors.PillScrim,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.border(
                    width = 1.dp,
                    color = ReaderColors.HudBorder,
                    shape = RoundedCornerShape(16.dp),
                ),
            ) {
                Text(
                    text = transitionBannerLabel,
                    color = ReaderColors.TextPrimary,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
        }

        AnimatedVisibility(
            visible = !state.isHudVisible && state.settings.showPageCounterWhenHudHidden,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
                    ),
                )
                .padding(end = 16.dp, bottom = 12.dp),
        ) {
            Surface(
                onClick = onToggleHud,
                color = ReaderColors.PillScrim,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.border(
                    width = 1.dp,
                    color = ReaderColors.HudBorder,
                    shape = RoundedCornerShape(12.dp),
                ),
            ) {
                Text(
                    text = stringResource(
                        Res.string.reader_page_counter,
                        state.currentPage + 1,
                        state.totalPages,
                    ),
                    color = ReaderColors.TextPrimary.copy(alpha = 0.9f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun ReaderTopBar(
    state: ReaderUiState.Reading,
    onBackClick: () -> Unit,
    onCycleReadingMode: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleGuidedView: () -> Unit,
) {
    val barColor = ReaderColors.DarkSurface.copy(alpha = 0.88f)
    val info = state.chapterInfo
    val showChapterSubtitle = info.chapterTitle.isNotBlank() && info.chapterTitle != info.seriesName
    val interactionSource = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(barColor)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {},
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                    ),
                )
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(onClick = onBackClick) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(Res.string.reader_back),
                    tint = ReaderColors.TextPrimary,
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = info.seriesName.ifBlank { info.chapterTitle },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = ReaderColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (showChapterSubtitle) {
                    Text(
                        text = info.chapterTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = ReaderColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Surface(
                color = ReaderColors.DarkSurfaceVariant.copy(alpha = 0.85f),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(
                    text = stringResource(
                        Res.string.reader_page_counter,
                        state.currentPage + 1,
                        state.totalPages,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = ReaderColors.TextPrimary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }

            IconButton(onClick = onCycleReadingMode) {
                val modeIcon = when (state.settings.readerMode) {
                    ReaderMode.LTR -> Icons.AutoMirrored.Filled.MenuBook
                    ReaderMode.RTL -> Icons.Default.SwapHoriz
                    ReaderMode.VERTICAL -> Icons.Default.ViewDay
                }
                Icon(
                    imageVector = modeIcon,
                    contentDescription = stringResource(Res.string.reader_toggle_mode_cd),
                    tint = ReaderColors.RuneCyan,
                )
            }

            if (state.settings.readerMode != ReaderMode.VERTICAL) {
                val guidedOn = state.settings.guidedViewMode == GuidedViewMode.PANEL
                IconButton(onClick = onToggleGuidedView) {
                    Icon(
                        imageVector = Icons.Default.CenterFocusStrong,
                        contentDescription = stringResource(
                            if (guidedOn) Res.string.reader_guided_view_off_cd else Res.string.reader_guided_view_on_cd,
                        ),
                        tint = if (guidedOn) ReaderColors.RuneCyan else ReaderColors.TextPrimary,
                    )
                }
            }

            IconButton(onClick = onOpenSettings) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = stringResource(Res.string.reader_settings_cd),
                    tint = ReaderColors.TextPrimary,
                )
            }
        }
        HorizontalDivider(thickness = 1.dp, color = ReaderColors.HudBorder)
    }
}

@Composable
private fun ReaderBottomBar(
    state: ReaderUiState.Reading,
    onScrubStart: () -> Unit,
    onScrubEnd: () -> Unit,
    onScrubToPage: (Int) -> Unit,
    onRequestPage: (Int) -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
) {
    val barColor = ReaderColors.DarkSurface.copy(alpha = 0.88f)
    val maxPage = (state.totalPages - 1).coerceAtLeast(0)
    var isScrubbing by remember { mutableStateOf(false) }
    var sliderValue by remember(state.currentPage) {
        mutableFloatStateOf(state.currentPage.toFloat())
    }
    val previewPage = sliderValue.roundToInt().coerceIn(0, maxPage)
    val isRtl = state.settings.readerMode == ReaderMode.RTL

    if (isScrubbing && state.chapterInfo.isLocal) {
        SideEffect(previewPage, onRequestPage) {
            onRequestPage(previewPage)
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AnimatedVisibility(
            visible = isScrubbing,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            ScrubberPreviewBubble(
                state = state,
                previewPage = previewPage,
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }

        val bottomBarInteractionSource = remember { MutableInteractionSource() }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(barColor)
                .clickable(
                    interactionSource = bottomBarInteractionSource,
                    indication = null,
                    onClick = {},
                ),
        ) {
            HorizontalDivider(thickness = 1.dp, color = ReaderColors.HudBorder)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(
                            WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
                        ),
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (maxPage > 0) {
                    val layoutDirection = if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                        ValueSlider(
                            value = sliderValue,
                            onValueChange = { next ->
                                if (!isScrubbing) {
                                    isScrubbing = true
                                    onScrubStart()
                                }
                                sliderValue = next
                            },
                            onValueChangeFinished = {
                                isScrubbing = false
                                onScrubEnd()
                                onScrubToPage(sliderValue.roundToInt().coerceIn(0, maxPage))
                            },
                            valueRange = 0f..maxPage.toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = ReaderColors.RuneCyan,
                                activeTrackColor = ReaderColors.RuneCyan,
                                inactiveTrackColor = ReaderColors.DarkSurfaceVariant,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = onPreviousChapter,
                        enabled = state.chapterInfo.prevChapterId != null,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.NavigateBefore,
                            contentDescription = null,
                            tint = if (state.chapterInfo.prevChapterId != null) {
                                ReaderColors.RuneCyan
                            } else {
                                ReaderColors.TextMuted
                            },
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(Res.string.reader_prev_chapter),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (state.chapterInfo.prevChapterId != null) {
                                ReaderColors.TextPrimary
                            } else {
                                ReaderColors.TextMuted
                            },
                        )
                    }

                    TextButton(
                        onClick = onNextChapter,
                        enabled = state.chapterInfo.nextChapterId != null,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = stringResource(Res.string.reader_next_chapter),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (state.chapterInfo.nextChapterId != null) {
                                ReaderColors.TextPrimary
                            } else {
                                ReaderColors.TextMuted
                            },
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.NavigateNext,
                            contentDescription = null,
                            tint = if (state.chapterInfo.nextChapterId != null) {
                                ReaderColors.RuneCyan
                            } else {
                                ReaderColors.TextMuted
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScrubberPreviewBubble(
    state: ReaderUiState.Reading,
    previewPage: Int,
    modifier: Modifier = Modifier,
) {
    val previewModel = remember(state.chapterInfo, previewPage, state.resolvedPages[previewPage]) {
        resolveScrubberPreviewModel(
            chapterInfo = state.chapterInfo,
            pageIndex = previewPage,
            resolvedPages = state.resolvedPages,
        )
    }

    Surface(
        modifier = modifier.border(
            width = 1.dp,
            color = ReaderColors.DarkSurfaceVariant,
            shape = RoundedCornerShape(16.dp),
        ),
        shape = RoundedCornerShape(16.dp),
        color = ReaderColors.DarkSurface.copy(alpha = 0.94f),
        shadowElevation = 8.dp,
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(84.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ReaderColors.DarkBg),
                contentAlignment = Alignment.Center,
            ) {
                if (previewModel != null) {
                    AsyncImage(
                        model = previewModel,
                        contentDescription = stringResource(
                            Res.string.reader_thumbnail_preview_cd,
                            previewPage + 1,
                        ),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Text(
                text = stringResource(Res.string.reader_preview_page, previewPage + 1),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = ReaderColors.RuneCyan,
            )
        }
    }
}
