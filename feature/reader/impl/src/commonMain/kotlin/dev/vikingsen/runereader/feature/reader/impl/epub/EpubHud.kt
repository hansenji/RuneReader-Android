package dev.vikingsen.runereader.feature.reader.impl.epub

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.vikingsen.runereader.feature.reader.impl.ReaderUiState
import dev.vikingsen.runereader.feature.reader.impl.ValueSlider
import dev.vikingsen.runereader.feature.reader.impl.resources.Res
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_chapter_fallback
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_chapter_progress
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_page_in_chapter
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_toc_cd
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_back
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_next_chapter
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_prev_chapter
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_settings_cd
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

@Composable
internal fun EpubHudOverlay(
    state: ReaderUiState.EpubReading,
    palette: EpubThemePalette,
    currentPageInChapter: Int,
    totalPagesInChapter: Int,
    onBackClick: () -> Unit,
    onOpenToc: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectSpine: (Int) -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val barColor = palette.surface.copy(alpha = 0.94f)
    val bookTitle = state.book.metadata.title.ifBlank {
        state.chapterInfo.seriesName.ifBlank { state.chapterInfo.chapterTitle }
    }
    val chapterTitle = state.chapterContent?.title?.takeIf { it.isNotBlank() }
        ?: state.book.spine.getOrNull(state.currentSpineIndex)?.title?.takeIf { it.isNotBlank() }
        ?: stringResource(Res.string.epub_chapter_fallback, state.currentSpineIndex + 1)

    Box(modifier = modifier.fillMaxSize()) {
        // Top Bar
        AnimatedVisibility(
            visible = state.isHudVisible,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            val topInteraction = remember { MutableInteractionSource() }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(barColor)
                    .clickable(
                        interactionSource = topInteraction,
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
                            tint = palette.text,
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = bookTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (chapterTitle != bookTitle) {
                            Text(
                                text = chapterTitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(onClick = onOpenToc) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.FormatListBulleted,
                            contentDescription = stringResource(Res.string.epub_toc_cd),
                            tint = palette.text,
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = stringResource(Res.string.reader_settings_cd),
                            tint = palette.text,
                        )
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = palette.divider)
            }
        }

        // Bottom Bar
        AnimatedVisibility(
            visible = state.isHudVisible,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            val bottomInteraction = remember { MutableInteractionSource() }
            val spineCount = state.book.spine.size.coerceAtLeast(1)
            val maxSpine = (spineCount - 1).coerceAtLeast(0)
            var sliderValue by remember(state.currentSpineIndex) {
                mutableFloatStateOf(state.currentSpineIndex.toFloat())
            }
            val canGoPrev = state.currentSpineIndex > 0 || state.chapterInfo.prevChapterId != null
            val canGoNext = state.currentSpineIndex < maxSpine || state.chapterInfo.nextChapterId != null

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(barColor)
                    .clickable(
                        interactionSource = bottomInteraction,
                        indication = null,
                        onClick = {},
                    ),
            ) {
                HorizontalDivider(thickness = 1.dp, color = palette.divider)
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (totalPagesInChapter > 0) {
                            Text(
                                text = stringResource(
                                    Res.string.epub_page_in_chapter,
                                    currentPageInChapter + 1,
                                    totalPagesInChapter,
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.secondary,
                            )
                        } else {
                            Spacer(modifier = Modifier.width(1.dp))
                        }
                        Text(
                            text = stringResource(
                                Res.string.epub_chapter_progress,
                                sliderValue.roundToInt().coerceIn(0, maxSpine) + 1,
                                spineCount,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.text,
                        )
                    }

                    if (maxSpine > 0) {
                        ValueSlider(
                            value = sliderValue,
                            onValueChange = { sliderValue = it },
                            onValueChangeFinished = {
                                val target = sliderValue.roundToInt().coerceIn(0, maxSpine)
                                if (target != state.currentSpineIndex) {
                                    onSelectSpine(target)
                                }
                            },
                            valueRange = 0f..maxSpine.toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = palette.link,
                                activeTrackColor = palette.link,
                                inactiveTrackColor = palette.surfaceVariant,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = onPreviousChapter,
                            enabled = canGoPrev,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.NavigateBefore,
                                contentDescription = null,
                                tint = if (canGoPrev) palette.link else palette.secondary.copy(alpha = 0.4f),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(Res.string.reader_prev_chapter),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (canGoPrev) palette.text else palette.secondary.copy(alpha = 0.4f),
                            )
                        }

                        TextButton(
                            onClick = onNextChapter,
                            enabled = canGoNext,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = stringResource(Res.string.reader_next_chapter),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (canGoNext) palette.text else palette.secondary.copy(alpha = 0.4f),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.NavigateNext,
                                contentDescription = null,
                                tint = if (canGoNext) palette.link else palette.secondary.copy(alpha = 0.4f),
                            )
                        }
                    }
                }
            }
        }

        // Chapter Transition Banner
        val banner = state.chapterTransitionBanner
        AnimatedVisibility(
            visible = !banner.isNullOrBlank() && !state.isHudVisible,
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
                color = palette.surface.copy(alpha = 0.92f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.border(
                    width = 1.dp,
                    color = palette.divider,
                    shape = RoundedCornerShape(16.dp),
                ),
            ) {
                Text(
                    text = banner.orEmpty(),
                    color = palette.text,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
        }
    }
}
