package dev.vikingsen.runereader.feature.library.impl.ui

import dev.vikingsen.runereader.feature.library.impl.resources.*

import dev.vikingsen.runereader.feature.library.impl.ui.components.rememberCbzFilePicker
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.drop
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RemoveDone
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import dev.vikingsen.runereader.core.model.ContentSource
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.KavitaImage
import dev.vikingsen.runereader.core.model.LocalComic
import dev.vikingsen.runereader.core.model.ReadStatusFilter
import dev.vikingsen.runereader.core.model.Series
import dev.vikingsen.runereader.core.model.SeriesSortField
import dev.vikingsen.runereader.core.model.SourceDownloadItem
import dev.vikingsen.runereader.feature.library.impl.ui.components.ComicCard
import dev.vikingsen.runereader.feature.library.impl.ui.components.CoverArtwork
import dev.vikingsen.runereader.feature.library.impl.ui.components.ItemActionBottomSheet
import dev.vikingsen.runereader.feature.library.impl.ui.components.LibraryColors
import dev.vikingsen.runereader.feature.library.impl.ui.components.SheetActionItem
import dev.vikingsen.runereader.feature.library.impl.ui.components.rememberDownloadWithNotificationPrompt
import okio.Path.Companion.toPath

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onOpenSeries: (serverId: String, seriesId: Int) -> Unit,
    onOpenChapter: (serverId: String, chapterId: Int, seriesId: Int, volumeId: Int, libraryId: Int) -> Unit,
    onOpenLocalComic: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onAddServer: () -> Unit = onOpenSettings,
    opdsViewModel: OpdsCatalogViewModel? = null,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val opdsUiState = opdsViewModel?.uiState?.collectAsStateWithLifecycle()?.value
    val downloadNotificationPromptShown by viewModel.downloadNotificationPromptShown.collectAsStateWithLifecycle()
    val pagedSeries = viewModel.pagedSeries.collectAsLazyPagingItems()
    val snackbarHostState = remember { SnackbarHostState() }
    val runWithNotificationPrompt = rememberDownloadWithNotificationPrompt(
        hasPrompted = downloadNotificationPromptShown,
        onMarkPrompted = viewModel::markDownloadNotificationPromptShown,
    )

    val launchCbzPicker = rememberCbzFilePicker(
        onFileSelected = { uri -> viewModel.importLocalComic(uri) },
    )
    val latestOnOpenChapter by rememberUpdatedState(onOpenChapter)
    val latestOnOpenLocalComic by rememberUpdatedState(onOpenLocalComic)

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is LibraryEvent.OpenChapter -> latestOnOpenChapter(
                    event.serverId,
                    event.chapterId,
                    event.seriesId,
                    event.volumeId,
                    event.libraryId,
                )
                is LibraryEvent.ImportSuccess -> {
                    snackbarHostState.showSnackbar(getString(Res.string.library_import_success, event.title))
                }
                LibraryEvent.ImportFailed -> {
                    snackbarHostState.showSnackbar(getString(Res.string.library_import_failed))
                }
                LibraryEvent.ActionFailed -> {
                    snackbarHostState.showSnackbar(getString(Res.string.action_failed))
                }
            }
        }
    }

    LaunchedEffect(opdsViewModel) {
        opdsViewModel?.events?.collect { event ->
            when (event) {
                is OpdsCatalogEvent.OpenDownloadedBook -> {
                    latestOnOpenLocalComic(event.localComicId)
                }
                is OpdsCatalogEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(event.message)
                }
            }
        }
    }

    LibraryContent(
        uiState = uiState,
        pagedSeries = pagedSeries,
        snackbarHostState = snackbarHostState,
        onSelectSource = { source ->
            viewModel.selectSource(source)
            if (source is ContentSource.Opds) {
                opdsViewModel?.selectCatalog(source.catalogId)
            }
        },
        onSwitchServer = viewModel::switchServer,
        onAddServer = onAddServer,
        onSelectLibrary = viewModel::selectLibrary,
        onSelectOpds = viewModel::selectOpdsSegment,
        onSelectLocalDownloads = viewModel::selectLocalDownloadsSegment,
        opdsContent = if (opdsViewModel != null && opdsUiState != null) {
            {
                OpdsCatalogSection(
                    uiState = opdsUiState,
                    onSelectCatalog = opdsViewModel::selectCatalog,
                    onRefresh = opdsViewModel::refreshCurrentFeed,
                    onOpenNavigationEntry = opdsViewModel::openNavigationEntry,
                    onOpenFacet = opdsViewModel::openFacet,
                    onNavigateBack = opdsViewModel::navigateBack,
                    onNavigateToRoot = opdsViewModel::navigateToRoot,
                    onSearchQueryChange = opdsViewModel::updateSearchQuery,
                    onSubmitSearch = opdsViewModel::submitSearch,
                    onLoadNextPage = opdsViewModel::loadNextPage,
                    onSelectEntry = opdsViewModel::selectEntry,
                    onDownloadAndOpen = { entry, acquisition ->
                        runWithNotificationPrompt { opdsViewModel.downloadAndOpen(entry, acquisition) }
                    },
                    onOpenAddCatalogDialog = opdsViewModel::openAddCatalogDialog,
                    onDismissAddCatalogDialog = opdsViewModel::dismissAddCatalogDialog,
                    onSaveCatalog = opdsViewModel::saveCatalog,
                    showCatalogSwitcher = uiState.sources.size <= 1,
                )
            }
        } else {
            null
        },
        onCancelOpdsDownload = viewModel::cancelOpdsDownload,
        onDismissOpdsDownload = viewModel::dismissOpdsDownload,
        onSearchQueryChange = viewModel::updateSearchQuery,
        onSortFieldChange = viewModel::updateSortField,
        onToggleSortAscending = viewModel::toggleSortAscending,
        onReadFilterChange = viewModel::updateReadFilter,
        onRefresh = {
            viewModel.refreshLibraries()
            pagedSeries.refresh()
        },
        onImportCbzClick = launchCbzPicker,
        onOpenSeries = onOpenSeries,
        onQuickLaunchSeries = viewModel::quickLaunchSeries,
        onOpenLocalComic = onOpenLocalComic,
        onOpenSettings = onOpenSettings,
        onToggleWantToRead = viewModel::toggleWantToRead,
        onMarkSeriesRead = viewModel::markSeriesRead,
        onDownloadSeries = { serverId, seriesId ->
            runWithNotificationPrompt { viewModel.downloadSeries(serverId, seriesId) }
        },
        onRemoveSeriesDownload = viewModel::removeSeriesDownload,
        onResetSeriesProgress = viewModel::resetSeriesProgress,
        onDeleteLocalComic = viewModel::deleteLocalComic,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryContent(
    uiState: LibraryUiState,
    pagedSeries: LazyPagingItems<Series>?,
    snackbarHostState: SnackbarHostState,
    onSelectLibrary: (Int?) -> Unit,
    onSelectLocalDownloads: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSortFieldChange: (SeriesSortField) -> Unit,
    onToggleSortAscending: () -> Unit,
    onReadFilterChange: (ReadStatusFilter) -> Unit,
    onRefresh: () -> Unit,
    onImportCbzClick: () -> Unit,
    onOpenSeries: (serverId: String, seriesId: Int) -> Unit,
    onOpenLocalComic: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onToggleWantToRead: (Series) -> Unit,
    onMarkSeriesRead: (serverId: String, seriesId: Int, read: Boolean) -> Unit,
    onDownloadSeries: (serverId: String, seriesId: Int) -> Unit,
    onRemoveSeriesDownload: (serverId: String, seriesId: Int) -> Unit,
    onResetSeriesProgress: (serverId: String, seriesId: Int) -> Unit,
    onDeleteLocalComic: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onSelectSource: (ContentSource) -> Unit = {},
    onSwitchServer: (String) -> Unit = {},
    onAddServer: () -> Unit = onOpenSettings,
    onQuickLaunchSeries: (serverId: String, seriesId: Int) -> Unit = { _, _ -> },
    onSelectOpds: () -> Unit = {},
    opdsContent: (@Composable () -> Unit)? = null,
    onCancelOpdsDownload: (String) -> Unit = {},
    onDismissOpdsDownload: (String) -> Unit = {},
) {
    var sheetSeries by remember { mutableStateOf<Series?>(null) }
    var sheetLocalComic by remember { mutableStateOf<LocalComic?>(null) }
    var sheetDownloadedGroup by remember { mutableStateOf<DownloadedSeriesGroup?>(null) }
    var sourceMenuExpanded by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(Res.string.library_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                actions = {
                    if (uiState.sources.isNotEmpty() || uiState.serverProfiles.isNotEmpty()) {
                        val activeSource = uiState.activeSource
                        val activeLabel = when (activeSource) {
                            is ContentSource.Local -> "Local"
                            null -> if (uiState.selectedSegment == LibrarySegment.OPDS) {
                                "OPDS"
                            } else {
                                uiState.activeServerName ?: stringResource(Res.string.library_title)
                            }
                            else -> activeSource.displayName
                        }
                        val activeIcon = when {
                            activeSource is ContentSource.Opds || uiState.selectedSegment == LibrarySegment.OPDS -> Icons.Default.Public
                            activeSource is ContentSource.Local || uiState.selectedSegment == LibrarySegment.LOCAL_DOWNLOADS -> Icons.Default.Folder
                            else -> Icons.Default.Dns
                        }
                        Box(modifier = Modifier.padding(end = 4.dp)) {
                            FilterChip(
                                selected = true,
                                onClick = { sourceMenuExpanded = true },
                                modifier = Modifier.widthIn(max = 200.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                                    selectedLeadingIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                                leadingIcon = {
                                    Icon(
                                        imageVector = activeIcon,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = {
                                    Text(
                                        text = activeLabel,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.ArrowDropDown,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                            )
                            DropdownMenu(
                                expanded = sourceMenuExpanded,
                                onDismissRequest = { sourceMenuExpanded = false },
                            ) {
                                val sourcesToDisplay = uiState.sources.ifEmpty {
                                    uiState.serverProfiles.map { ContentSource.Kavita(it) } + ContentSource.Local
                                }
                                sourcesToDisplay.forEach { source ->
                                    val icon = when (source) {
                                        is ContentSource.Kavita -> Icons.Default.Dns
                                        is ContentSource.Opds -> Icons.Default.Public
                                        is ContentSource.Local -> Icons.Default.Folder
                                    }
                                    val isSelected = source.id == activeSource?.id
                                    DropdownMenuItem(
                                        leadingIcon = {
                                            Icon(
                                                imageVector = icon,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        },
                                        text = {
                                            Column {
                                                Text(
                                                    text = source.displayName,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                val subtitle = source.subtitle
                                                if (!subtitle.isNullOrBlank()) {
                                                    Text(
                                                        text = subtitle,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                        },
                                        trailingIcon = if (isSelected) {
                                            { Icon(Icons.Default.Check, contentDescription = null) }
                                        } else {
                                            null
                                        },
                                        onClick = {
                                            sourceMenuExpanded = false
                                            onSelectSource(source)
                                            if (source is ContentSource.Kavita) {
                                                onSwitchServer(source.serverId)
                                            }
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(Res.string.library_add_server)) },
                                    leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                                    onClick = {
                                        sourceMenuExpanded = false
                                        onAddServer()
                                    },
                                )
                            }
                        }
                    }
                    if (uiState.selectedSegment == LibrarySegment.LOCAL_DOWNLOADS) {
                        IconButton(onClick = onImportCbzClick) {
                            Icon(
                                painter = painterResource(Res.drawable.ic_add_book),
                                contentDescription = stringResource(Res.string.library_import_cbz),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (!uiState.isOnline) {
                StatusBanner(
                    title = stringResource(Res.string.library_offline_banner),
                    body = null,
                    actionLabel = null,
                    onAction = null,
                )
            }

            if (uiState.showConnectServerPrompt) {
                StatusBanner(
                    title = stringResource(Res.string.library_connect_server_title),
                    body = stringResource(Res.string.library_connect_server_body),
                    actionLabel = stringResource(Res.string.library_connect_server_cta),
                    onAction = onOpenSettings,
                )
            } else if (uiState.showSessionExpiredPrompt) {
                StatusBanner(
                    title = stringResource(Res.string.library_session_expired_title),
                    body = stringResource(Res.string.library_session_expired_body),
                    actionLabel = stringResource(Res.string.library_connect_server_cta),
                    onAction = onOpenSettings,
                )
            }

            if (
                uiState.selectedSegment == LibrarySegment.KAVITA &&
                !uiState.showConnectServerPrompt &&
                uiState.libraries.size > 1
            ) {
                LibrarySwitcherRow(
                    libraries = uiState.libraries,
                    selectedLibraryId = uiState.selectedLibraryId,
                    onSelectLibrary = onSelectLibrary,
                )
            }

            if (uiState.selectedSegment != LibrarySegment.OPDS) {
                SearchSortFilterBar(
                    searchQuery = uiState.searchQuery,
                    sortField = uiState.sortField,
                    sortAscending = uiState.sortAscending,
                    readFilter = uiState.readFilter,
                    isLocalMode = uiState.selectedSegment == LibrarySegment.LOCAL_DOWNLOADS,
                    onSearchQueryChange = onSearchQueryChange,
                    onSortFieldChange = onSortFieldChange,
                    onToggleSortAscending = onToggleSortAscending,
                    onReadFilterChange = onReadFilterChange,
                )
            }

            when (uiState.selectedSegment) {
                LibrarySegment.KAVITA -> {
                    if (pagedSeries != null) {
                        KavitaSeriesGrid(
                            pagedSeries = pagedSeries,
                            isRefreshing = uiState.isRefreshing,
                            quickLaunchingSeriesId = uiState.quickLaunchingSeriesId,
                            onRefresh = onRefresh,
                            onSeriesClick = onOpenSeries,
                            onQuickLaunchSeries = onQuickLaunchSeries,
                            onSeriesLongClick = { sheetSeries = it },
                        )
                    }
                }
                LibrarySegment.OPDS -> {
                    opdsContent?.invoke()
                }
                LibrarySegment.LOCAL_DOWNLOADS -> {
                    LocalAndDownloadsView(
                        localComics = uiState.localComics,
                        downloadedSeries = uiState.downloadedSeries,
                        activeOpdsDownloads = uiState.activeOpdsDownloads,
                        isImporting = uiState.isImporting,
                        quickLaunchingSeriesId = uiState.quickLaunchingSeriesId,
                        onImportCbzClick = onImportCbzClick,
                        onOpenLocalComic = onOpenLocalComic,
                        onLocalComicLongClick = { sheetLocalComic = it },
                        onOpenSeries = onOpenSeries,
                        onQuickLaunchSeries = onQuickLaunchSeries,
                        onDownloadedGroupLongClick = { sheetDownloadedGroup = it },
                        onCancelOpdsDownload = onCancelOpdsDownload,
                        onDismissOpdsDownload = onDismissOpdsDownload,
                    )
                }
            }
        }
    }

    sheetSeries?.let { series ->
        val isCompleted = series.pages > 0 && series.pagesRead >= series.pages
        val hasProgress = series.pagesRead > 0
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
                    onClick = { onMarkSeriesRead(series.serverId, series.id, !isCompleted) },
                ),
            )
            if (!isDownloaded) {
                add(
                    SheetActionItem(
                        label = stringResource(Res.string.action_sheet_download),
                        icon = Icons.Default.Download,
                        onClick = { onDownloadSeries(series.serverId, series.id) },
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
                        onClick = { onRemoveSeriesDownload(series.serverId, series.id) },
                    ),
                )
            }
            if (hasProgress) {
                add(
                    SheetActionItem(
                        label = stringResource(Res.string.action_sheet_reset_progress),
                        icon = Icons.Default.RestartAlt,
                        isDestructive = true,
                        onClick = { onResetSeriesProgress(series.serverId, series.id) },
                    ),
                )
            }
        }

        ItemActionBottomSheet(
            title = series.name,
            subtitle = series.libraryName ?: pluralStringResource(
                Res.plurals.library_pages_progress,
                series.pages,
                series.pagesRead,
                series.pages,
            ),
            actions = actions,
            onDismiss = { sheetSeries = null },
        )
    }

    sheetLocalComic?.let { comic ->
        val actions = listOf(
            SheetActionItem(
                label = stringResource(
                    if (comic.currentPage > 0) Res.string.action_sheet_continue_reading else Res.string.action_sheet_read,
                ),
                icon = Icons.AutoMirrored.Filled.MenuBook,
                isHighlighted = true,
                onClick = { onOpenLocalComic(comic.id) },
            ),
            SheetActionItem(
                label = stringResource(Res.string.action_sheet_delete_local),
                icon = Icons.Default.DeleteOutline,
                isDestructive = true,
                onClick = { onDeleteLocalComic(comic.id) },
            ),
        )
        ItemActionBottomSheet(
            title = comic.title,
            subtitle = pluralStringResource(Res.plurals.library_pages_count, comic.pageCount, comic.pageCount),
            actions = actions,
            onDismiss = { sheetLocalComic = null },
        )
    }

    sheetDownloadedGroup?.let { group ->
        val actions = listOf(
            SheetActionItem(
                label = stringResource(Res.string.action_sheet_open_series),
                icon = Icons.Default.Info,
                isHighlighted = true,
                onClick = { onOpenSeries(group.serverId, group.seriesId) },
            ),
            SheetActionItem(
                label = stringResource(Res.string.action_sheet_remove_download),
                icon = Icons.Default.DeleteOutline,
                isDestructive = true,
                onClick = { onRemoveSeriesDownload(group.serverId, group.seriesId) },
            ),
        )
        ItemActionBottomSheet(
            title = group.seriesName,
            subtitle = pluralStringResource(
                Res.plurals.library_downloaded_chapters_count,
                group.totalChapters,
                group.downloadedChapters,
                group.totalChapters,
            ),
            actions = actions,
            onDismiss = { sheetDownloadedGroup = null },
        )
    }
}

@Composable
private fun StatusBanner(
    title: String,
    body: String?,
    actionLabel: String?,
    onAction: (() -> Unit)?,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Default.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (!body.isNullOrBlank()) {
                    Text(
                        text = body,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                Spacer(modifier = Modifier.width(8.dp))
                TextButton(onClick = onAction) {
                    Text(
                        text = actionLabel,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun LibrarySwitcherRow(
    libraries: List<dev.vikingsen.runereader.core.model.Library>,
    selectedLibraryId: Int?,
    onSelectLibrary: (Int?) -> Unit,
) {
    val listState = rememberLazyListState()
    LazyRow(
        state = listState,
        modifier = Modifier
            .fillMaxWidth()
            .horizontalFadingEdge(
                showStart = listState.canScrollBackward,
                showEnd = listState.canScrollForward,
            ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "all_libraries", contentType = "library_chip") {
            FilterChip(
                selected = selectedLibraryId == null,
                onClick = { onSelectLibrary(null) },
                label = { Text(text = stringResource(Res.string.library_all_libraries)) },
                colors = chipColors(),
            )
        }
        items(
            items = libraries,
            key = { it.id },
            contentType = { "library_chip" },
        ) { library ->
            FilterChip(
                selected = selectedLibraryId == library.id,
                onClick = { onSelectLibrary(library.id) },
                label = { Text(text = library.name) },
                colors = chipColors(),
            )
        }
    }
}

private val LocalSortFields = listOf(
    SeriesSortField.SORT_NAME,
    SeriesSortField.CREATED_DATE,
    SeriesSortField.LAST_MODIFIED_DATE,
    SeriesSortField.READ_PROGRESS,
)

@Composable
private fun SearchSortFilterBar(
    searchQuery: String,
    sortField: SeriesSortField,
    sortAscending: Boolean,
    readFilter: ReadStatusFilter,
    isLocalMode: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onSortFieldChange: (SeriesSortField) -> Unit,
    onToggleSortAscending: () -> Unit,
    onReadFilterChange: (ReadStatusFilter) -> Unit,
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var searchFocused by remember { mutableStateOf(false) }
    val searchState = rememberReportingTextFieldState(searchQuery, onSearchQueryChange)
    val chipScrollState = rememberScrollState()
    val availableSortFields = if (isLocalMode) LocalSortFields else SeriesSortField.entries
    val effectiveSortField = if (sortField in availableSortFields) sortField else SeriesSortField.SORT_NAME
    val placeholderText = stringResource(
        if (isLocalMode) {
            Res.string.library_search_local_placeholder
        } else {
            Res.string.library_search_kavita_placeholder
        },
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 2.dp),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(42.dp),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                width = 1.dp,
                color = if (searchFocused) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (searchState.text.isEmpty()) {
                        Text(
                            text = placeholderText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        state = searchState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { searchFocused = it.isFocused },
                    )
                }
                if (searchState.text.isNotEmpty()) {
                    IconButton(
                        onClick = { searchState.clearText() },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = stringResource(Res.string.library_search_clear),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalFadingEdge(
                    showStart = chipScrollState.canScrollBackward,
                    showEnd = chipScrollState.canScrollForward,
                )
                .horizontalScroll(chipScrollState)
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                FilterChip(
                    selected = true,
                    onClick = { sortMenuExpanded = true },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Sort,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    label = {
                        Text(text = sortFieldLabel(effectiveSortField))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.primary,
                    ),
                )

                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false },
                ) {
                    availableSortFields.forEach { field ->
                        DropdownMenuItem(
                            text = { Text(text = sortFieldLabel(field)) },
                            onClick = {
                                sortMenuExpanded = false
                                onSortFieldChange(field)
                            },
                        )
                    }
                }
            }

            IconButton(
                onClick = onToggleSortAscending,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = if (sortAscending) {
                        Icons.Default.ArrowUpward
                    } else {
                        Icons.Default.ArrowDownward
                    },
                    contentDescription = stringResource(
                        if (sortAscending) {
                            Res.string.library_sort_ascending
                        } else {
                            Res.string.library_sort_descending
                        },
                    ),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }

            ReadStatusFilter.entries.forEach { filter ->
                FilterChip(
                    selected = readFilter == filter,
                    onClick = { onReadFilterChange(filter) },
                    label = { Text(text = readFilterLabel(filter)) },
                    colors = chipColors(),
                )
            }
        }
    }
}

private fun Modifier.horizontalFadingEdge(
    showStart: Boolean,
    showEnd: Boolean,
    edgeWidth: Dp = 24.dp,
): Modifier {
    if (!showStart && !showEnd) return this
    return this
        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithContent {
            drawContent()
            val edgePx = edgeWidth.toPx().coerceAtMost(size.width / 2f)
            if (showStart && edgePx > 0f) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, Color.Black),
                        startX = 0f,
                        endX = edgePx,
                    ),
                    topLeft = Offset.Zero,
                    size = Size(edgePx, size.height),
                    blendMode = BlendMode.DstIn,
                )
            }
            if (showEnd && edgePx > 0f) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.Black, Color.Transparent),
                        startX = size.width - edgePx,
                        endX = size.width,
                    ),
                    topLeft = Offset(size.width - edgePx, 0f),
                    size = Size(edgePx, size.height),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KavitaSeriesGrid(
    pagedSeries: LazyPagingItems<Series>,
    isRefreshing: Boolean,
    quickLaunchingSeriesId: Int?,
    onRefresh: () -> Unit,
    onSeriesClick: (serverId: String, seriesId: Int) -> Unit,
    onQuickLaunchSeries: (serverId: String, seriesId: Int) -> Unit,
    onSeriesLongClick: (Series) -> Unit,
) {
    val refreshState = pagedSeries.loadState.refresh
    val refreshing = isRefreshing || (refreshState is LoadState.Loading && pagedSeries.itemCount > 0)

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        when {
            refreshState is LoadState.Loading && pagedSeries.itemCount == 0 -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
            refreshState is LoadState.Error && pagedSeries.itemCount == 0 -> {
                EmptyOrErrorState(
                    title = stringResource(Res.string.library_error_load),
                    body = null,
                    actionLabel = stringResource(Res.string.library_retry),
                    onAction = { pagedSeries.retry() },
                )
            }
            refreshState is LoadState.NotLoading && pagedSeries.itemCount == 0 -> {
                EmptyOrErrorState(
                    title = stringResource(Res.string.library_kavita_empty_title),
                    body = stringResource(Res.string.library_kavita_empty_body),
                    actionLabel = null,
                    onAction = null,
                )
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
                        count = pagedSeries.itemCount,
                        key = { index ->
                            val item = pagedSeries.peek(index)
                            if (item != null) "${item.serverId}_${item.id}" else "placeholder_$index"
                        },
                        contentType = { index ->
                            if (pagedSeries.peek(index) != null) "series_card" else "series_placeholder"
                        },
                    ) { index ->
                        val series = pagedSeries[index]
                        if (series != null) {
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
                                onClick = { onSeriesClick(series.serverId, series.id) },
                                onLongClick = { onSeriesLongClick(series) },
                                onQuickLaunch = { onQuickLaunchSeries(series.serverId, series.id) },
                                isQuickLaunching = quickLaunchingSeriesId == series.id,
                            )
                        }
                    }

                    if (pagedSeries.loadState.append is LoadState.Loading) {
                        item(
                            key = "append_loading",
                            span = { GridItemSpan(maxLineSpan) },
                            contentType = "loading_spinner",
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(28.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalAndDownloadsView(
    localComics: List<LocalComic>,
    downloadedSeries: List<DownloadedSeriesGroup>,
    activeOpdsDownloads: List<SourceDownloadItem>,
    isImporting: Boolean,
    quickLaunchingSeriesId: Int?,
    onImportCbzClick: () -> Unit,
    onOpenLocalComic: (Long) -> Unit,
    onLocalComicLongClick: (LocalComic) -> Unit,
    onOpenSeries: (serverId: String, seriesId: Int) -> Unit,
    onQuickLaunchSeries: (serverId: String, seriesId: Int) -> Unit,
    onDownloadedGroupLongClick: (DownloadedSeriesGroup) -> Unit,
    onCancelOpdsDownload: (String) -> Unit,
    onDismissOpdsDownload: (String) -> Unit,
) {
    if (localComics.isEmpty() && downloadedSeries.isEmpty() && activeOpdsDownloads.isEmpty() && !isImporting) {
        EmptyOrErrorState(
            title = stringResource(Res.string.library_local_empty_title),
            body = stringResource(Res.string.library_local_empty_body),
            actionLabel = stringResource(Res.string.library_import_cbz),
            onAction = onImportCbzClick,
        )
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 136.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (isImporting) {
            item(
                key = "importing_spinner",
                span = { GridItemSpan(maxLineSpan) },
                contentType = "loading_spinner",
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        if (activeOpdsDownloads.isNotEmpty()) {
            item(
                key = "header_active_opds_downloads",
                span = { GridItemSpan(maxLineSpan) },
                contentType = "section_header",
            ) {
                Text(
                    text = stringResource(Res.string.library_active_downloads),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            items(
                items = activeOpdsDownloads,
                key = { "opds_dl_${it.id}" },
                span = { GridItemSpan(maxLineSpan) },
                contentType = { "opds_download_card" },
            ) { download ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Download,
                                contentDescription = null,
                                tint = if (download.status == DownloadStatus.FAILED) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = download.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val statusText = when (download.status) {
                                    DownloadStatus.QUEUED -> "${download.sourceName} • Queued"
                                    DownloadStatus.DOWNLOADING -> {
                                        val pct = download.progressFraction?.let { "${(it * 100).toInt()}%" }
                                        if (pct != null) "${download.sourceName} • Downloading $pct"
                                        else "${download.sourceName} • Downloading…"
                                    }
                                    DownloadStatus.FAILED -> download.errorMessage ?: "Download failed"
                                    else -> download.sourceName
                                }
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (download.status == DownloadStatus.FAILED) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (download.status == DownloadStatus.FAILED) {
                                        onDismissOpdsDownload(download.id)
                                    } else {
                                        onCancelOpdsDownload(download.id)
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = if (download.status == DownloadStatus.FAILED) "Dismiss" else "Cancel",
                                )
                            }
                        }
                        if (download.status == DownloadStatus.DOWNLOADING || download.status == DownloadStatus.QUEUED) {
                            val progress = download.progressFraction
                            if (progress != null) {
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }
        }

        if (localComics.isNotEmpty()) {
            item(
                key = "header_local_comics",
                span = { GridItemSpan(maxLineSpan) },
                contentType = "section_header",
            ) {
                Text(
                    text = stringResource(Res.string.library_local_comics_section),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            items(
                items = localComics,
                key = { it.id },
                contentType = { "local_comic_card" },
            ) { comic ->
                val pagesRead = if (comic.currentPage > 0) {
                    (comic.currentPage + 1).coerceAtMost(comic.pageCount)
                } else {
                    0
                }
                ComicCard(
                    title = comic.title,
                    subtitle = if (comic.currentPage > 0) {
                        pluralStringResource(Res.plurals.library_pages_progress, comic.pageCount, pagesRead, comic.pageCount)
                    } else {
                        pluralStringResource(Res.plurals.library_pages_count, comic.pageCount, comic.pageCount)
                    },
                    coverModel = comic.coverCachePath?.toPath(),
                    pages = comic.pageCount,
                    pagesRead = pagesRead,
                    downloadStatus = DownloadStatus.NOT_DOWNLOADED,
                    onClick = { onOpenLocalComic(comic.id) },
                    onLongClick = { onLocalComicLongClick(comic) },
                )
            }
        }

        if (downloadedSeries.isNotEmpty()) {
            item(
                key = "header_downloaded_series",
                span = { GridItemSpan(maxLineSpan) },
                contentType = "section_header",
            ) {
                Text(
                    text = stringResource(Res.string.library_downloaded_series_section),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(top = if (localComics.isNotEmpty()) 8.dp else 0.dp),
                )
            }
            items(
                items = downloadedSeries,
                span = { GridItemSpan(maxLineSpan) },
                key = { "dl_series_${it.serverId}_${it.seriesId}" },
                contentType = { "downloaded_series_row" },
            ) { group ->
                DownloadedSeriesRow(
                    group = group,
                    onClick = { onOpenSeries(group.serverId, group.seriesId) },
                    onQuickLaunch = { onQuickLaunchSeries(group.serverId, group.seriesId) },
                    isQuickLaunching = quickLaunchingSeriesId == group.seriesId,
                    onLongClick = { onDownloadedGroupLongClick(group) },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DownloadedSeriesRow(
    group: DownloadedSeriesGroup,
    onClick: () -> Unit,
    onQuickLaunch: () -> Unit,
    isQuickLaunching: Boolean,
    onLongClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverArtwork(
                model = KavitaImage.SeriesCover(group.seriesId, group.serverId),
                title = group.seriesName,
                contentDescription = group.seriesName,
                fallbackFontSize = 24.sp,
                modifier = Modifier
                    .size(width = 52.dp, height = 78.dp)
                    .clip(RoundedCornerShape(10.dp)),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = group.seriesName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = pluralStringResource(
                        Res.plurals.library_downloaded_chapters_count,
                        group.totalChapters,
                        group.downloadedChapters,
                        group.totalChapters,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(2.dp))
                val sizeMb = group.totalBytes / (1024f * 1024f)
                Text(
                    text = stringResource(
                        Res.string.library_size_mb,
                        formatOneDecimal(sizeMb.toDouble()),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = LibraryColors.TextMuted,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            when (group.status) {
                DownloadStatus.DOWNLOADED -> Icon(
                    imageVector = Icons.Default.OfflinePin,
                    contentDescription = stringResource(Res.string.library_downloaded_cd),
                    tint = LibraryColors.OfflineGreen,
                )
                DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
                else -> Unit
            }
            Spacer(modifier = Modifier.width(6.dp))
            val quickLaunchCd = stringResource(Res.string.library_quick_launch_cd, group.seriesName)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .semantics {
                        contentDescription = quickLaunchCd
                        role = Role.Button
                    }
                    .clickable(
                        enabled = !isQuickLaunching,
                        onClick = onQuickLaunch,
                    ),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isQuickLaunching) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyOrErrorState(
    title: String,
    body: String?,
    actionLabel: String?,
    onAction: (() -> Unit)?,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        if (!body.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onAction) {
                Text(text = actionLabel)
            }
        }
    }
}

@Composable
private fun chipColors() = FilterChipDefaults.filterChipColors(
    containerColor = MaterialTheme.colorScheme.surface,
    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
    selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
)

@Composable
private fun sortFieldLabel(field: SeriesSortField): String = when (field) {
    SeriesSortField.SORT_NAME -> stringResource(Res.string.library_sort_name)
    SeriesSortField.CREATED_DATE -> stringResource(Res.string.library_sort_created)
    SeriesSortField.LAST_MODIFIED_DATE -> stringResource(Res.string.library_sort_last_modified)
    SeriesSortField.LAST_CHAPTER_ADDED -> stringResource(Res.string.library_sort_last_chapter_added)
    SeriesSortField.TIME_TO_READ -> stringResource(Res.string.library_sort_time_to_read)
    SeriesSortField.RELEASE_YEAR -> stringResource(Res.string.library_sort_release_year)
    SeriesSortField.READ_PROGRESS -> stringResource(Res.string.library_sort_read_progress)
}

@Composable
private fun readFilterLabel(filter: ReadStatusFilter): String = when (filter) {
    ReadStatusFilter.ALL -> stringResource(Res.string.library_filter_all)
    ReadStatusFilter.UNREAD -> stringResource(Res.string.library_filter_unread)
    ReadStatusFilter.IN_PROGRESS -> stringResource(Res.string.library_filter_in_progress)
    ReadStatusFilter.COMPLETED -> stringResource(Res.string.library_filter_completed)
}

private fun formatOneDecimal(value: Double): String {
    val scaled = kotlin.math.round(value * 10.0).toLong()
    return "${scaled / 10L}.${scaled % 10L}"
}

/**
 * A [TextFieldState] seeded from [initialText] that reports every user edit through [onTextChange].
 * The field owns the text after that; the view model only echoes it back, so nothing is pushed in.
 */
@Composable
private fun rememberReportingTextFieldState(
    initialText: String,
    onTextChange: (String) -> Unit,
): TextFieldState {
    val state = rememberTextFieldState(initialText)
    val currentOnTextChange by rememberUpdatedState(onTextChange)
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }
            .drop(1)
            .collect { currentOnTextChange(it) }
    }
    return state
}
