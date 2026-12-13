package dev.vikingsen.runereader.feature.library.impl.ui

import dev.vikingsen.runereader.feature.library.impl.resources.*

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.RemoveDone
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.KavitaImage
import dev.vikingsen.runereader.core.model.Series
import dev.vikingsen.runereader.feature.library.impl.ui.components.ComicCard
import dev.vikingsen.runereader.feature.library.impl.ui.components.ItemActionBottomSheet
import dev.vikingsen.runereader.feature.library.impl.ui.components.SheetActionItem
import dev.vikingsen.runereader.feature.library.impl.ui.components.rememberDownloadWithNotificationPrompt

@Composable
fun CollectionDetailScreen(
    viewModel: CollectionDetailViewModel,
    onOpenSeries: (serverId: String, seriesId: Int) -> Unit,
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
                CollectionDetailEvent.ActionFailed -> {
                    snackbarHostState.showSnackbar(getString(Res.string.action_failed))
                }
            }
        }
    }

    CollectionDetailContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onNavigateBack = onNavigateBack,
        onRefresh = viewModel::refresh,
        onOpenSeries = onOpenSeries,
        onToggleWantToRead = viewModel::toggleWantToRead,
        onMarkSeriesRead = viewModel::markSeriesRead,
        onDownloadSeries = { seriesId ->
            runWithNotificationPrompt { viewModel.downloadSeries(seriesId) }
        },
        onRemoveSeriesDownload = viewModel::removeSeriesDownload,
        onResetSeriesProgress = viewModel::resetSeriesProgress,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CollectionDetailContent(
    uiState: CollectionDetailUiState,
    snackbarHostState: SnackbarHostState,
    onNavigateBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSeries: (serverId: String, seriesId: Int) -> Unit,
    onToggleWantToRead: (Series) -> Unit,
    onMarkSeriesRead: (Int, Boolean) -> Unit,
    onDownloadSeries: (Int) -> Unit,
    onRemoveSeriesDownload: (Int) -> Unit,
    onResetSeriesProgress: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var sheetSeries by remember { mutableStateOf<Series?>(null) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = uiState.title,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(Res.string.library_back_cd),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when {
                uiState.isLoading && uiState.series.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
                uiState.hasError && uiState.series.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(Res.string.collection_detail_error),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = onRefresh) {
                            Text(text = stringResource(Res.string.library_retry))
                        }
                    }
                }
                uiState.series.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(Res.string.collection_detail_empty),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 136.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(
                            items = uiState.series,
                            key = { it.id },
                            contentType = { "series_card" },
                        ) { series ->
                            val subtitle = series.libraryName?.takeIf { it.isNotBlank() }
                                ?: pluralStringResource(
                                    Res.plurals.library_pages_progress,
                                    series.pages,
                                    series.pagesRead,
                                    series.pages,
                                )
                            ComicCard(
                                title = series.name,
                                subtitle = subtitle,
                                coverModel = KavitaImage.SeriesCover(series.id, series.serverId),
                                pages = series.pages,
                                pagesRead = series.pagesRead,
                                downloadStatus = series.downloadStatus,
                                format = series.format,
                                onClick = { onOpenSeries(series.serverId, series.id) },
                                onLongClick = { sheetSeries = series },
                            )
                        }
                    }
                }
            }
        }
    }

    sheetSeries?.let { series ->
        val isCompleted = series.pages > 0 && series.pagesRead >= series.pages
        val isDownloaded = series.downloadStatus == DownloadStatus.DOWNLOADED ||
            series.downloadStatus == DownloadStatus.DOWNLOADING ||
            series.downloadStatus == DownloadStatus.QUEUED

        val actions = buildList {
            add(
                SheetActionItem(
                    label = stringResource(Res.string.action_sheet_open_series),
                    icon = Icons.Default.Info,
                    isHighlighted = true,
                    onClick = { onOpenSeries(series.serverId, series.id) },
                ),
            )
            add(
                SheetActionItem(
                    label = stringResource(
                        if (isCompleted) Res.string.action_sheet_mark_unread else Res.string.action_sheet_mark_read,
                    ),
                    icon = if (isCompleted) Icons.Default.RemoveDone else Icons.Default.DoneAll,
                    onClick = { onMarkSeriesRead(series.id, !isCompleted) },
                ),
            )
            if (!isDownloaded) {
                add(
                    SheetActionItem(
                        label = stringResource(Res.string.action_sheet_download),
                        icon = Icons.Default.Download,
                        onClick = { onDownloadSeries(series.id) },
                    ),
                )
            }
            add(
                SheetActionItem(
                    label = stringResource(
                        if (series.isWantToRead) Res.string.action_sheet_want_to_read_remove else Res.string.action_sheet_want_to_read_add,
                    ),
                    icon = if (series.isWantToRead) Icons.Default.BookmarkRemove else Icons.Default.BookmarkAdd,
                    onClick = { onToggleWantToRead(series) },
                ),
            )
            if (isDownloaded) {
                add(
                    SheetActionItem(
                        label = stringResource(Res.string.action_sheet_remove_download),
                        icon = Icons.Default.DeleteOutline,
                        isDestructive = true,
                        onClick = { onRemoveSeriesDownload(series.id) },
                    ),
                )
            }
            if (series.pagesRead > 0) {
                add(
                    SheetActionItem(
                        label = stringResource(Res.string.action_sheet_reset_progress),
                        icon = Icons.Default.RestartAlt,
                        isDestructive = true,
                        onClick = { onResetSeriesProgress(series.id) },
                    ),
                )
            }
        }

        ItemActionBottomSheet(
            title = series.name,
            subtitle = series.libraryName,
            actions = actions,
            onDismiss = { sheetSeries = null },
        )
    }
}
