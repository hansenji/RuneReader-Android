package dev.vikingsen.runereader.feature.library.impl.ui

import dev.vikingsen.runereader.feature.library.impl.resources.*

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.RemoveDone
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import org.jetbrains.compose.resources.getString
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.core.layout.WindowSizeClass
import dev.vikingsen.runereader.core.model.Chapter
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.KavitaImage
import dev.vikingsen.runereader.core.model.Series
import dev.vikingsen.runereader.core.model.Volume
import dev.vikingsen.runereader.domain.model.SeriesDetail
import dev.vikingsen.runereader.feature.library.impl.ui.components.CoverArtwork
import dev.vikingsen.runereader.feature.library.impl.ui.components.ItemActionBottomSheet
import dev.vikingsen.runereader.feature.library.impl.ui.components.LibraryColors
import dev.vikingsen.runereader.feature.library.impl.ui.components.SheetActionItem
import dev.vikingsen.runereader.feature.library.impl.ui.components.rememberDownloadWithNotificationPrompt

@Composable
fun SeriesDetailScreen(
    viewModel: SeriesDetailViewModel,
    onOpenChapter: (serverId: String, chapterId: Int, seriesId: Int, volumeId: Int, libraryId: Int) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val downloadNotificationPromptShown by viewModel.downloadNotificationPromptShown.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val runWithNotificationPrompt = rememberDownloadWithNotificationPrompt(
        hasPrompted = downloadNotificationPromptShown,
        onMarkPrompted = viewModel::markDownloadNotificationPromptShown,
    )

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                SeriesDetailEvent.ActionFailed -> {
                    snackbarHostState.showSnackbar(getString(Res.string.action_failed))
                }
            }
        }
    }

    SeriesDetailContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onNavigateBack = onNavigateBack,
        onRefresh = viewModel::refresh,
        onSelectTab = viewModel::selectTab,
        onToggleSynopsis = viewModel::toggleSynopsisExpanded,
        onToggleWantToRead = viewModel::toggleWantToRead,
        onDownloadSeries = {
            runWithNotificationPrompt { viewModel.downloadSeries() }
        },
        onRemoveSeriesDownload = viewModel::removeSeriesDownload,
        onDownloadVolume = { volumeId ->
            runWithNotificationPrompt { viewModel.downloadVolume(volumeId) }
        },
        onRemoveVolumeDownload = viewModel::removeVolumeDownload,
        onDownloadChapter = { chapterId, volumeId ->
            runWithNotificationPrompt { viewModel.downloadChapter(chapterId, volumeId) }
        },
        onRemoveChapterDownload = viewModel::removeChapterDownload,
        onCancelChapterDownload = viewModel::cancelChapterDownload,
        onMarkSeriesRead = viewModel::markSeriesRead,
        onMarkVolumeRead = viewModel::markVolumeRead,
        onMarkChapterRead = viewModel::markChapterRead,
        onResetProgress = viewModel::resetProgress,
        onOpenChapter = onOpenChapter,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SeriesDetailContent(
    uiState: SeriesDetailUiState,
    snackbarHostState: SnackbarHostState,
    onNavigateBack: () -> Unit,
    onRefresh: () -> Unit,
    onSelectTab: (SeriesDetailTab) -> Unit,
    onToggleSynopsis: () -> Unit,
    onToggleWantToRead: () -> Unit,
    onDownloadSeries: () -> Unit,
    onRemoveSeriesDownload: () -> Unit,
    onDownloadVolume: (Int) -> Unit,
    onRemoveVolumeDownload: (Int) -> Unit,
    onDownloadChapter: (chapterId: Int, volumeId: Int) -> Unit,
    onRemoveChapterDownload: (Int) -> Unit,
    onCancelChapterDownload: (Int) -> Unit,
    onMarkSeriesRead: (Boolean) -> Unit,
    onMarkVolumeRead: (Int, Boolean) -> Unit,
    onMarkChapterRead: (volumeId: Int, chapterId: Int, read: Boolean) -> Unit,
    onResetProgress: (volumeId: Int?, chapterId: Int?) -> Unit,
    onOpenChapter: (serverId: String, chapterId: Int, seriesId: Int, volumeId: Int, libraryId: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showSeriesSheet by remember { mutableStateOf(false) }
    var sheetVolume by remember { mutableStateOf<Volume?>(null) }
    var sheetChapter by remember { mutableStateOf<Chapter?>(null) }
    val expandedVolumes = remember { mutableStateMapOf<Int, Boolean>() }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding()),
        ) {
            when {
                uiState.isLoading && uiState.detail == null -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                    OverlayTopBar(
                        showMoreAction = false,
                        onNavigateBack = onNavigateBack,
                        onMoreClick = {},
                    )
                }
                uiState.hasError && uiState.detail == null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(Res.string.series_detail_error_load),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = onRefresh) {
                            Text(text = stringResource(Res.string.library_retry))
                        }
                    }
                    OverlayTopBar(
                        showMoreAction = false,
                        onNavigateBack = onNavigateBack,
                        onMoreClick = {},
                    )
                }
                uiState.detail != null -> {
                    val detail = uiState.detail
                    val series = detail.series
                    val chaptersList = remember(detail) {
                        (detail.chapters + detail.storylineChapters).distinctBy { it.id }
                    }

                    val isTwoPane = currentWindowAdaptiveInfoV2()
                        .windowSizeClass
                        .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)

                    PullToRefreshBox(
                        isRefreshing = uiState.isRefreshing,
                        onRefresh = onRefresh,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        if (isTwoPane) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("series_detail_two_pane"),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(0.42f)
                                        .fillMaxHeight()
                                        .verticalScroll(rememberScrollState()),
                                ) {
                                    SeriesHeaderSection(
                                        series = series,
                                        primaryChapter = uiState.primaryChapter,
                                        isSynopsisExpanded = uiState.isSynopsisExpanded,
                                        onToggleSynopsis = onToggleSynopsis,
                                        onToggleWantToRead = onToggleWantToRead,
                                        onDownloadSeries = onDownloadSeries,
                                        onRemoveSeriesDownload = onRemoveSeriesDownload,
                                        onPrimaryCtaClick = { chapter ->
                                            onOpenChapter(
                                                series.serverId,
                                                chapter.id,
                                                series.id,
                                                chapter.volumeId,
                                                series.libraryId,
                                            )
                                        },
                                    )
                                    Spacer(modifier = Modifier.height(24.dp))
                                }

                                Column(
                                    modifier = Modifier
                                        .weight(0.58f)
                                        .fillMaxHeight()
                                        .statusBarsPadding()
                                        .padding(top = 56.dp),
                                ) {
                                    SeriesDetailTabBar(
                                        selectedTab = uiState.selectedTab,
                                        volumesCount = detail.volumes.size,
                                        chaptersCount = chaptersList.size,
                                        specialsCount = detail.specials.size,
                                        onSelectTab = onSelectTab,
                                    )

                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        seriesTabItems(
                                            selectedTab = uiState.selectedTab,
                                            series = series,
                                            volumes = detail.volumes,
                                            chapters = chaptersList,
                                            specials = detail.specials,
                                            expandedVolumes = expandedVolumes,
                                            onOpenChapter = { chapter ->
                                                onOpenChapter(
                                                    series.serverId,
                                                    chapter.id,
                                                    series.id,
                                                    chapter.volumeId,
                                                    series.libraryId,
                                                )
                                            },
                                            onDownloadVolume = onDownloadVolume,
                                            onRemoveVolumeDownload = onRemoveVolumeDownload,
                                            onVolumeLongClick = { sheetVolume = it },
                                            onDownloadChapter = onDownloadChapter,
                                            onCancelChapterDownload = onCancelChapterDownload,
                                            onRemoveChapterDownload = onRemoveChapterDownload,
                                            onChapterLongClick = { sheetChapter = it },
                                        )
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("series_detail_single_pane"),
                                contentPadding = PaddingValues(bottom = 24.dp),
                            ) {
                                item(key = "series_header", contentType = "series_header") {
                                    SeriesHeaderSection(
                                        series = series,
                                        primaryChapter = uiState.primaryChapter,
                                        isSynopsisExpanded = uiState.isSynopsisExpanded,
                                        onToggleSynopsis = onToggleSynopsis,
                                        onToggleWantToRead = onToggleWantToRead,
                                        onDownloadSeries = onDownloadSeries,
                                        onRemoveSeriesDownload = onRemoveSeriesDownload,
                                        onPrimaryCtaClick = { chapter ->
                                            onOpenChapter(
                                                series.serverId,
                                                chapter.id,
                                                series.id,
                                                chapter.volumeId,
                                                series.libraryId,
                                            )
                                        },
                                    )
                                }

                                item(key = "series_tabs", contentType = "series_tabs") {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    SeriesDetailTabBar(
                                        selectedTab = uiState.selectedTab,
                                        volumesCount = detail.volumes.size,
                                        chaptersCount = chaptersList.size,
                                        specialsCount = detail.specials.size,
                                        onSelectTab = onSelectTab,
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                }

                                seriesTabItems(
                                    selectedTab = uiState.selectedTab,
                                    series = series,
                                    volumes = detail.volumes,
                                    chapters = chaptersList,
                                    specials = detail.specials,
                                    expandedVolumes = expandedVolumes,
                                    horizontalPadding = 16.dp,
                                    itemSpacing = 10.dp,
                                    onOpenChapter = { chapter ->
                                        onOpenChapter(
                                            series.serverId,
                                            chapter.id,
                                            series.id,
                                            chapter.volumeId,
                                            series.libraryId,
                                        )
                                    },
                                    onDownloadVolume = onDownloadVolume,
                                    onRemoveVolumeDownload = onRemoveVolumeDownload,
                                    onVolumeLongClick = { sheetVolume = it },
                                    onDownloadChapter = onDownloadChapter,
                                    onCancelChapterDownload = onCancelChapterDownload,
                                    onRemoveChapterDownload = onRemoveChapterDownload,
                                    onChapterLongClick = { sheetChapter = it },
                                )
                            }
                        }
                    }

                    OverlayTopBar(
                        showMoreAction = true,
                        onNavigateBack = onNavigateBack,
                        onMoreClick = { showSeriesSheet = true },
                    )
                }
            }
        }
    }

    val currentDetail = uiState.detail
    if (showSeriesSheet && currentDetail != null) {
        val series = currentDetail.series
        val isCompleted = series.pages > 0 && series.pagesRead >= series.pages
        val isDownloaded = series.downloadStatus == DownloadStatus.DOWNLOADED ||
            series.downloadStatus == DownloadStatus.DOWNLOADING ||
            series.downloadStatus == DownloadStatus.QUEUED

        val actions = buildList {
            uiState.primaryChapter?.takeIf { series.format.isComicReadable }?.let { primary ->
                add(
                    SheetActionItem(
                        label = stringResource(
                            if (series.pagesRead > 0 && !isCompleted) {
                                Res.string.action_sheet_continue_reading
                            } else {
                                Res.string.action_sheet_read
                            },
                        ),
                        icon = Icons.AutoMirrored.Filled.MenuBook,
                        isHighlighted = true,
                        onClick = {
                            onOpenChapter(series.serverId, primary.id, series.id, primary.volumeId, series.libraryId)
                        },
                    ),
                )
            }
            add(
                SheetActionItem(
                    label = stringResource(
                        if (isCompleted) Res.string.action_sheet_mark_unread else Res.string.action_sheet_mark_read,
                    ),
                    icon = if (isCompleted) Icons.Default.RemoveDone else Icons.Default.DoneAll,
                    onClick = { onMarkSeriesRead(!isCompleted) },
                ),
            )
            if (!isDownloaded) {
                add(
                    SheetActionItem(
                        label = stringResource(Res.string.action_sheet_download),
                        icon = Icons.Default.Download,
                        onClick = onDownloadSeries,
                    ),
                )
            }
            add(
                SheetActionItem(
                    label = stringResource(
                        if (series.isWantToRead) Res.string.action_sheet_want_to_read_remove else Res.string.action_sheet_want_to_read_add,
                    ),
                    icon = if (series.isWantToRead) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                    onClick = onToggleWantToRead,
                ),
            )
            if (isDownloaded) {
                add(
                    SheetActionItem(
                        label = stringResource(Res.string.action_sheet_remove_download),
                        icon = Icons.Default.DeleteOutline,
                        isDestructive = true,
                        onClick = onRemoveSeriesDownload,
                    ),
                )
            }
            if (series.pagesRead > 0) {
                add(
                    SheetActionItem(
                        label = stringResource(Res.string.action_sheet_reset_progress),
                        icon = Icons.Default.RestartAlt,
                        isDestructive = true,
                        onClick = { onResetProgress(null, null) },
                    ),
                )
            }
        }

        ItemActionBottomSheet(
            title = series.name,
            subtitle = pluralStringResource(Res.plurals.library_pages_progress, series.pages, series.pagesRead, series.pages),
            actions = actions,
            onDismiss = { showSeriesSheet = false },
        )
    }

    sheetVolume?.let { volume ->
        val isCompleted = volume.pages > 0 && volume.pagesRead >= volume.pages
        val isDownloaded = volume.downloadStatus == DownloadStatus.DOWNLOADED ||
            volume.downloadStatus == DownloadStatus.DOWNLOADING ||
            volume.downloadStatus == DownloadStatus.QUEUED
        val volTitle = volume.name.ifBlank {
            stringResource(Res.string.series_detail_volume_number, volume.number)
        }

        val actions = buildList {
            add(
                SheetActionItem(
                    label = stringResource(
                        if (isCompleted) Res.string.action_sheet_mark_unread else Res.string.action_sheet_mark_read,
                    ),
                    icon = if (isCompleted) Icons.Default.RemoveDone else Icons.Default.DoneAll,
                    onClick = { onMarkVolumeRead(volume.id, !isCompleted) },
                ),
            )
            if (!isDownloaded) {
                add(
                    SheetActionItem(
                        label = stringResource(Res.string.action_sheet_download),
                        icon = Icons.Default.Download,
                        onClick = { onDownloadVolume(volume.id) },
                    ),
                )
            } else {
                add(
                    SheetActionItem(
                        label = stringResource(Res.string.action_sheet_remove_download),
                        icon = Icons.Default.DeleteOutline,
                        isDestructive = true,
                        onClick = { onRemoveVolumeDownload(volume.id) },
                    ),
                )
            }
            if (volume.pagesRead > 0) {
                add(
                    SheetActionItem(
                        label = stringResource(Res.string.action_sheet_reset_progress),
                        icon = Icons.Default.RestartAlt,
                        isDestructive = true,
                        onClick = { onResetProgress(volume.id, null) },
                    ),
                )
            }
        }

        ItemActionBottomSheet(
            title = volTitle,
            subtitle = pluralStringResource(Res.plurals.library_pages_progress, volume.pages, volume.pagesRead, volume.pages),
            actions = actions,
            onDismiss = { sheetVolume = null },
        )
    }

    sheetChapter?.let { chapter ->
        val series = currentDetail?.series
        val isCompleted = chapter.pages > 0 && chapter.pagesRead >= chapter.pages
        val isDownloading = chapter.downloadStatus == DownloadStatus.DOWNLOADING ||
            chapter.downloadStatus == DownloadStatus.QUEUED
        val isDownloaded = chapter.downloadStatus == DownloadStatus.DOWNLOADED
        val chapTitle = chapter.title.ifBlank {
            stringResource(Res.string.series_detail_chapter_number, chapter.number)
        }

        val actions = buildList {
            if (series != null && series.format.isComicReadable) {
                add(
                    SheetActionItem(
                        label = stringResource(
                            if (chapter.pagesRead > 0 && !isCompleted) {
                                Res.string.action_sheet_continue_reading
                            } else {
                                Res.string.action_sheet_read
                            },
                        ),
                        icon = Icons.AutoMirrored.Filled.MenuBook,
                        isHighlighted = true,
                        onClick = {
                            onOpenChapter(series.serverId, chapter.id, series.id, chapter.volumeId, series.libraryId)
                        },
                    ),
                )
            }
            add(
                SheetActionItem(
                    label = stringResource(
                        if (isCompleted) Res.string.action_sheet_mark_unread else Res.string.action_sheet_mark_read,
                    ),
                    icon = if (isCompleted) Icons.Default.RemoveDone else Icons.Default.DoneAll,
                    onClick = { onMarkChapterRead(chapter.volumeId, chapter.id, !isCompleted) },
                ),
            )
            when {
                isDownloading -> add(
                    SheetActionItem(
                        label = stringResource(Res.string.action_sheet_cancel_download),
                        icon = Icons.Default.Close,
                        isDestructive = true,
                        onClick = { onCancelChapterDownload(chapter.id) },
                    ),
                )
                isDownloaded -> add(
                    SheetActionItem(
                        label = stringResource(Res.string.action_sheet_remove_download),
                        icon = Icons.Default.DeleteOutline,
                        isDestructive = true,
                        onClick = { onRemoveChapterDownload(chapter.id) },
                    ),
                )
                else -> add(
                    SheetActionItem(
                        label = stringResource(Res.string.action_sheet_download),
                        icon = Icons.Default.Download,
                        onClick = { onDownloadChapter(chapter.id, chapter.volumeId) },
                    ),
                )
            }
            if (chapter.pagesRead > 0) {
                add(
                    SheetActionItem(
                        label = stringResource(Res.string.action_sheet_reset_progress),
                        icon = Icons.Default.RestartAlt,
                        isDestructive = true,
                        onClick = { onResetProgress(chapter.volumeId, chapter.id) },
                    ),
                )
            }
        }

        ItemActionBottomSheet(
            title = chapTitle,
            subtitle = pluralStringResource(Res.plurals.library_pages_progress, chapter.pages, chapter.pagesRead, chapter.pages),
            actions = actions,
            onDismiss = { sheetChapter = null },
        )
    }
}

@Composable
private fun OverlayTopBar(
    showMoreAction: Boolean,
    onNavigateBack: () -> Unit,
    onMoreClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onNavigateBack,
            modifier = Modifier
                .clip(CircleShape)
                .background(LibraryColors.BadgeScrim),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(Res.string.library_back_cd),
                tint = Color.White,
            )
        }

        if (showMoreAction) {
            IconButton(
                onClick = onMoreClick,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(LibraryColors.BadgeScrim),
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = stringResource(Res.string.library_more_actions_cd),
                    tint = Color.White,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeriesHeaderSection(
    series: Series,
    primaryChapter: Chapter?,
    isSynopsisExpanded: Boolean,
    onToggleSynopsis: () -> Unit,
    onToggleWantToRead: () -> Unit,
    onDownloadSeries: () -> Unit,
    onRemoveSeriesDownload: () -> Unit,
    onPrimaryCtaClick: (Chapter) -> Unit,
) {
    val bgColor = MaterialTheme.colorScheme.background

    Box(modifier = Modifier.fillMaxWidth()) {
        // Blurred 40.dp backdrop fading into DarkBg
        CoverArtwork(
            model = KavitaImage.SeriesCover(series.id, series.serverId),
            title = series.name,
            contentDescription = null,
            fallbackFontSize = 48.sp,
            modifier = Modifier
                .fillMaxWidth()
                .height(276.dp)
                .drawWithCache {
                    val scrimBrush = Brush.verticalGradient(
                        colors = listOf(
                            bgColor.copy(alpha = 0.25f),
                            bgColor.copy(alpha = 0.78f),
                            bgColor,
                        ),
                    )
                    onDrawWithContent {
                        drawContent()
                        drawRect(scrimBrush)
                    }
                }
                .blur(40.dp),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 72.dp, start = 16.dp, end = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
            ) {
                CoverArtwork(
                    model = KavitaImage.SeriesCover(series.id, series.serverId),
                    title = series.name,
                    contentDescription = series.name,
                    fallbackFontSize = 32.sp,
                    modifier = Modifier
                        .width(124.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, LibraryColors.CoverBorder, RoundedCornerShape(16.dp)),
                )

                Spacer(modifier = Modifier.width(16.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = series.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )

                    if (series.writers.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = series.writers.joinToString(", "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = pluralStringResource(
                            Res.plurals.library_pages_progress,
                            series.pages,
                            series.pagesRead,
                            series.pages,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Metadata chips
            val statusLabel = publicationStatusLabel(series.publicationStatus)
            val formatBadge = if (!series.format.isComicReadable) {
                stringResource(Res.string.library_format_coming_soon)
            } else {
                null
            }
            val metadataChips = buildList {
                series.libraryName?.takeIf { it.isNotBlank() }?.let { add(it) }
                statusLabel?.let { add(it) }
                formatBadge?.let { add(it) }
                addAll(series.genres.take(4))
            }
            if (metadataChips.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    metadataChips.forEach { label ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }

            // Primary CTAs
            val isReadable = series.format.isComicReadable && primaryChapter != null
            val isInProgress = series.pagesRead > 0 && series.pagesRead < series.pages
            Button(
                onClick = { primaryChapter?.let(onPrimaryCtaClick) },
                enabled = isReadable,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.MenuBook,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (!series.format.isComicReadable) {
                        stringResource(
                            Res.string.series_detail_format_unsupported,
                            series.format.name,
                        )
                    } else {
                        stringResource(
                            if (isInProgress) {
                                Res.string.series_detail_continue_reading
                            } else {
                                Res.string.series_detail_read
                            },
                        )
                    },
                    fontWeight = FontWeight.Bold,
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val isDownloaded = series.downloadStatus == DownloadStatus.DOWNLOADED
                val isDownloading = series.downloadStatus == DownloadStatus.DOWNLOADING ||
                    series.downloadStatus == DownloadStatus.QUEUED

                OutlinedButton(
                    onClick = {
                        if (isDownloaded) onRemoveSeriesDownload() else onDownloadSeries()
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    when {
                        isDownloaded -> Icon(
                            imageVector = Icons.Default.OfflinePin,
                            contentDescription = null,
                            tint = LibraryColors.OfflineGreen,
                            modifier = Modifier.size(18.dp),
                        )
                        isDownloading -> CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        else -> Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            when {
                                isDownloaded -> Res.string.series_detail_downloaded
                                isDownloading -> Res.string.series_detail_downloading
                                else -> Res.string.series_detail_download_series
                            },
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                OutlinedButton(
                    onClick = onToggleWantToRead,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Icon(
                        imageVector = if (series.isWantToRead) {
                            Icons.Default.Bookmark
                        } else {
                            Icons.Default.BookmarkBorder
                        },
                        contentDescription = null,
                        tint = if (series.isWantToRead) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (series.isWantToRead) {
                                Res.string.series_detail_in_want_to_read
                            } else {
                                Res.string.series_detail_want_to_read
                            },
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            val highlightColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
            val formattedSummary = remember(series.summary, highlightColor) {
                series.summary?.let { parseSynopsisHtml(it, highlightColor = highlightColor) }
                    ?: AnnotatedString("")
            }
            if (formattedSummary.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = formattedSummary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (isSynopsisExpanded) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable(onClick = onToggleSynopsis),
                )
                TextButton(
                    onClick = onToggleSynopsis,
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = stringResource(
                            if (isSynopsisExpanded) {
                                Res.string.series_detail_synopsis_less
                            } else {
                                Res.string.series_detail_synopsis_more
                            },
                        ),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun SeriesDetailTabBar(
    selectedTab: SeriesDetailTab,
    volumesCount: Int,
    chaptersCount: Int,
    specialsCount: Int,
    onSelectTab: (SeriesDetailTab) -> Unit,
) {
    val selectedIndex = selectedTab.ordinal
    PrimaryTabRow(
        selectedTabIndex = selectedIndex,
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.primary,
    ) {
        Tab(
            selected = selectedTab == SeriesDetailTab.VOLUMES,
            onClick = { onSelectTab(SeriesDetailTab.VOLUMES) },
            selectedContentColor = MaterialTheme.colorScheme.primary,
            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            text = {
                Text(
                    text = stringResource(Res.string.series_detail_tab_volumes, volumesCount),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
        )
        Tab(
            selected = selectedTab == SeriesDetailTab.CHAPTERS,
            onClick = { onSelectTab(SeriesDetailTab.CHAPTERS) },
            selectedContentColor = MaterialTheme.colorScheme.primary,
            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            text = {
                Text(
                    text = stringResource(Res.string.series_detail_tab_chapters, chaptersCount),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
        )
        Tab(
            selected = selectedTab == SeriesDetailTab.SPECIALS,
            onClick = { onSelectTab(SeriesDetailTab.SPECIALS) },
            selectedContentColor = MaterialTheme.colorScheme.primary,
            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            text = {
                Text(
                    text = stringResource(Res.string.series_detail_tab_specials, specialsCount),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
        )
    }
}

private fun LazyListScope.seriesTabItems(
    selectedTab: SeriesDetailTab,
    series: Series,
    volumes: List<Volume>,
    chapters: List<Chapter>,
    specials: List<Chapter>,
    expandedVolumes: MutableMap<Int, Boolean>,
    horizontalPadding: androidx.compose.ui.unit.Dp = 0.dp,
    itemSpacing: androidx.compose.ui.unit.Dp = 0.dp,
    onOpenChapter: (Chapter) -> Unit,
    onDownloadVolume: (Int) -> Unit,
    onRemoveVolumeDownload: (Int) -> Unit,
    onVolumeLongClick: (Volume) -> Unit,
    onDownloadChapter: (chapterId: Int, volumeId: Int) -> Unit,
    onCancelChapterDownload: (Int) -> Unit,
    onRemoveChapterDownload: (Int) -> Unit,
    onChapterLongClick: (Chapter) -> Unit,
) {
    when (selectedTab) {
        SeriesDetailTab.VOLUMES -> {
            if (volumes.isEmpty()) {
                item(key = "empty_volumes", contentType = "empty_tab") {
                    TabEmptyText(text = stringResource(Res.string.series_detail_empty_volumes))
                }
            } else {
                items(
                    items = volumes,
                    key = { "vol_${it.id}" },
                    contentType = { "volume_card" },
                ) { volume ->
                    val isExpanded = expandedVolumes[volume.id] ?: (volumes.size == 1)
                    Box(
                        modifier = Modifier.padding(
                            start = horizontalPadding,
                            end = horizontalPadding,
                            bottom = itemSpacing,
                        ),
                    ) {
                        VolumeCard(
                            volume = volume,
                            isExpanded = isExpanded,
                            isReadable = series.format.isComicReadable,
                            onToggleExpand = {
                                expandedVolumes[volume.id] = !isExpanded
                            },
                            onDownloadClick = {
                                if (volume.downloadStatus == DownloadStatus.DOWNLOADED) {
                                    onRemoveVolumeDownload(volume.id)
                                } else {
                                    onDownloadVolume(volume.id)
                                }
                            },
                            onLongClick = { onVolumeLongClick(volume) },
                            onChapterClick = onOpenChapter,
                            onChapterDownloadClick = { chapter ->
                                when (chapter.downloadStatus) {
                                    DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED ->
                                        onCancelChapterDownload(chapter.id)
                                    DownloadStatus.DOWNLOADED ->
                                        onRemoveChapterDownload(chapter.id)
                                    else ->
                                        onDownloadChapter(chapter.id, chapter.volumeId)
                                }
                            },
                            onChapterLongClick = onChapterLongClick,
                        )
                    }
                }
            }
        }
        SeriesDetailTab.CHAPTERS -> {
            if (chapters.isEmpty()) {
                item(key = "empty_chapters", contentType = "empty_tab") {
                    TabEmptyText(text = stringResource(Res.string.series_detail_empty_chapters))
                }
            } else {
                items(
                    items = chapters,
                    key = { "ch_${it.id}" },
                    contentType = { "chapter_row" },
                ) { chapter ->
                    Box(
                        modifier = Modifier.padding(
                            start = horizontalPadding,
                            end = horizontalPadding,
                            bottom = itemSpacing,
                        ),
                    ) {
                        ChapterRowCard(
                            chapter = chapter,
                            isReadable = series.format.isComicReadable,
                            onClick = { onOpenChapter(chapter) },
                            onLongClick = { onChapterLongClick(chapter) },
                            onDownloadClick = {
                                when (chapter.downloadStatus) {
                                    DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED ->
                                        onCancelChapterDownload(chapter.id)
                                    DownloadStatus.DOWNLOADED ->
                                        onRemoveChapterDownload(chapter.id)
                                    else ->
                                        onDownloadChapter(chapter.id, chapter.volumeId)
                                }
                            },
                        )
                    }
                }
            }
        }
        SeriesDetailTab.SPECIALS -> {
            if (specials.isEmpty()) {
                item(key = "empty_specials", contentType = "empty_tab") {
                    TabEmptyText(text = stringResource(Res.string.series_detail_empty_specials))
                }
            } else {
                items(
                    items = specials,
                    key = { "sp_${it.id}" },
                    contentType = { "chapter_row" },
                ) { special ->
                    Box(
                        modifier = Modifier.padding(
                            start = horizontalPadding,
                            end = horizontalPadding,
                            bottom = itemSpacing,
                        ),
                    ) {
                        ChapterRowCard(
                            chapter = special,
                            isReadable = series.format.isComicReadable,
                            onClick = { onOpenChapter(special) },
                            onLongClick = { onChapterLongClick(special) },
                            onDownloadClick = {
                                when (special.downloadStatus) {
                                    DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED ->
                                        onCancelChapterDownload(special.id)
                                    DownloadStatus.DOWNLOADED ->
                                        onRemoveChapterDownload(special.id)
                                    else ->
                                        onDownloadChapter(special.id, special.volumeId)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VolumeCard(
    volume: Volume,
    isExpanded: Boolean,
    isReadable: Boolean,
    onToggleExpand: () -> Unit,
    onDownloadClick: () -> Unit,
    onLongClick: () -> Unit,
    onChapterClick: (Chapter) -> Unit,
    onChapterDownloadClick: (Chapter) -> Unit,
    onChapterLongClick: (Chapter) -> Unit,
) {
    val volumeTitle = volume.name.ifBlank {
        stringResource(Res.string.series_detail_volume_number, volume.number)
    }
    val progressFraction = if (volume.pages > 0) {
        (volume.pagesRead.toFloat() / volume.pages.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val isCompleted = volume.pages > 0 && volume.pagesRead >= volume.pages
    val isInProgress = volume.pages > 0 && volume.pagesRead in 1 until volume.pages

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = {
                            if (volume.chapters.size == 1 && isReadable) {
                                onChapterClick(volume.chapters.first())
                            } else {
                                onToggleExpand()
                            }
                        },
                        onLongClick = onLongClick,
                    )
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverArtwork(
                    model = KavitaImage.VolumeCover(volume.id, volume.serverId),
                    title = volumeTitle,
                    contentDescription = volumeTitle,
                    fallbackFontSize = 22.sp,
                    modifier = Modifier
                        .size(width = 48.dp, height = 72.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = volumeTitle,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isCompleted) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = stringResource(Res.string.library_completed_cd),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = pluralStringResource(
                            Res.plurals.library_pages_progress,
                            volume.pages,
                            volume.pagesRead,
                            volume.pages,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (isInProgress) {
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { progressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            strokeCap = StrokeCap.Round,
                            gapSize = 0.dp,
                            drawStopIndicator = {},
                        )
                    }
                }

                DownloadActionButton(
                    status = volume.downloadStatus,
                    contentDescription = stringResource(Res.string.series_detail_download_volume_cd),
                    onClick = onDownloadClick,
                )

                if (volume.chapters.isNotEmpty()) {
                    IconButton(onClick = onToggleExpand) {
                        Icon(
                            imageVector = if (isExpanded) {
                                Icons.Default.ExpandLess
                            } else {
                                Icons.Default.ExpandMore
                            },
                            contentDescription = stringResource(
                                if (isExpanded) {
                                    Res.string.cd_collapse_volume
                                } else {
                                    Res.string.cd_expand_volume
                                },
                            ),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            AnimatedVisibility(visible = isExpanded && volume.chapters.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    volume.chapters.forEach { chapter ->
                        ChapterRowCard(
                            chapter = chapter,
                            isReadable = isReadable,
                            onClick = { onChapterClick(chapter) },
                            onLongClick = { onChapterLongClick(chapter) },
                            onDownloadClick = { onChapterDownloadClick(chapter) },
                            containerColor = MaterialTheme.colorScheme.background,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChapterRowCard(
    chapter: Chapter,
    isReadable: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDownloadClick: () -> Unit,
    containerColor: Color = MaterialTheme.colorScheme.surface,
) {
    val chapterTitle = chapter.title.ifBlank {
        if (chapter.isSpecial) {
            stringResource(Res.string.series_detail_special_label)
        } else {
            stringResource(Res.string.series_detail_chapter_number, chapter.number)
        }
    }
    val isCompleted = chapter.pages > 0 && chapter.pagesRead >= chapter.pages
    val isInProgress = chapter.pages > 0 && chapter.pagesRead in 1 until chapter.pages
    val progressFraction = if (chapter.pages > 0) {
        (chapter.pagesRead.toFloat() / chapter.pages.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                enabled = isReadable,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverArtwork(
                model = KavitaImage.ChapterCover(chapter.id, chapter.serverId),
                title = chapterTitle,
                contentDescription = chapterTitle,
                fallbackFontSize = 18.sp,
                modifier = Modifier
                    .size(width = 40.dp, height = 60.dp)
                    .clip(RoundedCornerShape(6.dp)),
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = chapterTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isCompleted) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = stringResource(Res.string.library_completed_cd),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = pluralStringResource(
                        Res.plurals.library_pages_progress,
                        chapter.pages,
                        chapter.pagesRead,
                        chapter.pages,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (isInProgress) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        strokeCap = StrokeCap.Round,
                        gapSize = 0.dp,
                        drawStopIndicator = {},
                    )
                }
            }

            DownloadActionButton(
                status = chapter.downloadStatus,
                contentDescription = stringResource(
                    if (chapter.downloadStatus == DownloadStatus.DOWNLOADING ||
                        chapter.downloadStatus == DownloadStatus.QUEUED
                    ) {
                        Res.string.series_detail_cancel_download_cd
                    } else {
                        Res.string.series_detail_download_chapter_cd
                    },
                ),
                onClick = onDownloadClick,
            )

            IconButton(onClick = onLongClick) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = stringResource(Res.string.library_more_actions_cd),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DownloadActionButton(
    status: DownloadStatus,
    contentDescription: String,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick) {
        when (status) {
            DownloadStatus.DOWNLOADED -> Icon(
                imageVector = Icons.Default.OfflinePin,
                contentDescription = contentDescription,
                tint = LibraryColors.OfflineGreen,
            )
            DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
            )
            else -> Icon(
                imageVector = Icons.Default.Download,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TabEmptyText(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun publicationStatusLabel(status: Int): String? = when (status) {
    0 -> stringResource(Res.string.series_detail_status_ongoing)
    1 -> stringResource(Res.string.series_detail_status_hiatus)
    2 -> stringResource(Res.string.series_detail_status_completed)
    3 -> stringResource(Res.string.series_detail_status_cancelled)
    4 -> stringResource(Res.string.series_detail_status_ended)
    else -> null
}

private val HTML_TOKEN_REGEX = Regex("<!--.*?-->|<(/?)([a-zA-Z][a-zA-Z0-9]*)(?:\\s[^>]*)?/?>", RegexOption.DOT_MATCHES_ALL)
private val HTML_NUMERIC_ENTITY_REGEX = Regex("&#(?:x([0-9a-fA-F]+)|([0-9]+));")
private val TRAILING_LINE_SPACE_REGEX = Regex("[ \\t]+\\n")
private val LEADING_LINE_SPACE_REGEX = Regex("\\n[ \\t]+")
private val EXCESS_NEWLINES_REGEX = Regex("\\n{3,}")

private val BLOCK_TAGS = setOf("p", "div", "blockquote", "h1", "h2", "h3", "h4", "h5", "h6", "ul", "ol")

internal fun parseSynopsisHtml(
    raw: String,
    highlightColor: Color = Color(0x3338BDF8),
): AnnotatedString {
    val normalized = raw.replace("\r\n", "\n").replace("\r", "\n")
    if (!normalized.contains('<') && !normalized.contains('&')) {
        val cleaned = normalized
            .replace(TRAILING_LINE_SPACE_REGEX, "\n")
            .replace(LEADING_LINE_SPACE_REGEX, "\n")
            .replace(EXCESS_NEWLINES_REGEX, "\n\n")
            .trim()
        return AnnotatedString(cleaned)
    }

    val built = buildAnnotatedString {
        val styleStack = ArrayDeque<String>()
        var hasContent = false
        var pendingBreak = 0
        var pendingBullet = false
        var cursor = 0

        fun appendDecodedText(segment: String) {
            if (segment.isEmpty()) return
            val decoded = decodeHtmlEntities(segment)
                .replace(TRAILING_LINE_SPACE_REGEX, "\n")
                .replace(LEADING_LINE_SPACE_REGEX, "\n")
                .replace(EXCESS_NEWLINES_REGEX, "\n\n")
            val text = if (!hasContent || pendingBreak > 0 || pendingBullet) {
                decoded.trimStart()
            } else {
                decoded
            }
            if (text.isEmpty()) return

            if (hasContent && pendingBreak > 0) {
                append(if (pendingBreak >= 2) "\n\n" else "\n")
            }
            pendingBreak = 0
            if (pendingBullet) {
                append("• ")
                pendingBullet = false
            }
            append(text)
            hasContent = true
        }

        for (match in HTML_TOKEN_REGEX.findAll(normalized)) {
            appendDecodedText(normalized.substring(cursor, match.range.first))
            cursor = match.range.last + 1

            val tagName = match.groupValues[2].lowercase()
            if (tagName.isEmpty()) continue // HTML comment
            val isClosing = match.groupValues[1] == "/"

            if (!isClosing) {
                val style = htmlTagSpanStyle(tagName, highlightColor)
                if (style != null) {
                    pushStyle(style)
                    styleStack.addLast(tagName)
                } else {
                    when (tagName) {
                        "br" -> if (hasContent) {
                            pendingBreak = if (pendingBreak > 0) 2 else 1
                        }
                        "li" -> {
                            if (hasContent) pendingBreak = maxOf(pendingBreak, 1)
                            pendingBullet = true
                        }
                        in BLOCK_TAGS -> if (hasContent) {
                            pendingBreak = maxOf(pendingBreak, 2)
                        }
                    }
                }
            } else {
                val canonical = canonicalStyleTag(tagName)
                if (canonical != null) {
                    val idx = styleStack.indexOfLast { canonicalStyleTag(it) == canonical }
                    if (idx >= 0) {
                        repeat(styleStack.size - idx) {
                            styleStack.removeLast()
                            pop()
                        }
                    }
                } else {
                    when (tagName) {
                        "li" -> if (hasContent) pendingBreak = maxOf(pendingBreak, 1)
                        in BLOCK_TAGS -> if (hasContent) pendingBreak = maxOf(pendingBreak, 2)
                    }
                }
            }
        }

        if (cursor < normalized.length) {
            appendDecodedText(normalized.substring(cursor))
        }

        repeat(styleStack.size) {
            pop()
        }
    }

    var end = built.length
    while (end > 0 && built[end - 1].isWhitespace()) {
        end--
    }
    return if (end == built.length) built else built.subSequence(0, end)
}

private fun canonicalStyleTag(tag: String): String? = when (tag) {
    "b", "strong" -> "b"
    "i", "em", "cite" -> "i"
    "u", "ins" -> "u"
    "s", "del", "strike" -> "s"
    "code" -> "code"
    "mark" -> "mark"
    else -> null
}

private fun htmlTagSpanStyle(tag: String, highlightColor: Color): SpanStyle? = when (tag) {
    "b", "strong" -> SpanStyle(fontWeight = FontWeight.Bold)
    "i", "em", "cite" -> SpanStyle(fontStyle = FontStyle.Italic)
    "u", "ins" -> SpanStyle(textDecoration = TextDecoration.Underline)
    "s", "del", "strike" -> SpanStyle(textDecoration = TextDecoration.LineThrough)
    "code" -> SpanStyle(fontFamily = FontFamily.Monospace)
    "mark" -> SpanStyle(background = highlightColor)
    else -> null
}

private fun decodeHtmlEntities(text: String): String {
    if (!text.contains('&')) return text
    val numericDecoded = HTML_NUMERIC_ENTITY_REGEX.replace(text) { match ->
        val codePoint = match.groupValues[1].takeIf { it.isNotEmpty() }?.toIntOrNull(16)
            ?: match.groupValues[2].toIntOrNull()
        if (codePoint != null && codePoint in 1..0x10FFFF) {
            codePointToString(codePoint)
        } else {
            match.value
        }
    }
    return numericDecoded
        .replace("&nbsp;", " ")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&mdash;", "\u2014")
        .replace("&ndash;", "\u2013")
        .replace("&hellip;", "\u2026")
        .replace("&rsquo;", "\u2019")
        .replace("&lsquo;", "\u2018")
        .replace("&rdquo;", "\u201D")
        .replace("&ldquo;", "\u201C")
        .replace("&amp;", "&")
}

private fun codePointToString(codePoint: Int): String = if (codePoint <= 0xFFFF) {
    codePoint.toChar().toString()
} else {
    val offset = codePoint - 0x10000
    charArrayOf(
        (0xD800 + (offset shr 10)).toChar(),
        (0xDC00 + (offset and 0x3FF)).toChar(),
    ).concatToString()
}
