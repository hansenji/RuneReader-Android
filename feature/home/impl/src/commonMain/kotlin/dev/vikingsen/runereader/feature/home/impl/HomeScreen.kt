package dev.vikingsen.runereader.feature.home.impl

import dev.vikingsen.runereader.feature.home.impl.resources.*

import org.jetbrains.compose.resources.StringResource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LockClock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.ContentSource
import dev.vikingsen.runereader.core.model.ContentSourceIds
import dev.vikingsen.runereader.core.model.ContinueReadingItem
import dev.vikingsen.runereader.feature.home.impl.components.CollectionCard
import dev.vikingsen.runereader.feature.home.impl.components.LocalComicCard
import dev.vikingsen.runereader.feature.home.impl.components.ReadingListCard
import dev.vikingsen.runereader.feature.home.impl.components.SeriesComicCard

@Composable
internal fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenSeries: (serverId: String, seriesId: Int) -> Unit,
    onOpenChapter: (serverId: String, chapterId: Int, seriesId: Int, volumeId: Int, libraryId: Int) -> Unit,
    onOpenLocalComic: (Long) -> Unit,
    onOpenCollection: (serverId: String, collectionId: Int, title: String) -> Unit,
    onOpenReadingList: (serverId: String, readingListId: Int, title: String) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is HomeEvent.OpenChapter -> onOpenChapter(
                    event.serverId,
                    event.chapterId,
                    event.seriesId,
                    event.volumeId,
                    event.libraryId,
                )
                HomeEvent.QuickLaunchFailed -> {
                    snackbarHostState.showSnackbar(getString(Res.string.home_quick_launch_failed))
                }
            }
        }
    }

    HomeScreenContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onRefresh = viewModel::refresh,
        onSelectSourceFilter = viewModel::selectSourceFilter,
        onOpenSeries = onOpenSeries,
        onQuickLaunchSeries = viewModel::quickLaunchSeries,
        onOpenLocalComic = onOpenLocalComic,
        onOpenCollection = onOpenCollection,
        onOpenReadingList = onOpenReadingList,
        onOpenSettings = onOpenSettings,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeScreenContent(
    uiState: HomeUiState,
    onRefresh: () -> Unit,
    onOpenSeries: (serverId: String, seriesId: Int) -> Unit,
    onOpenLocalComic: (Long) -> Unit,
    onOpenCollection: (serverId: String, collectionId: Int, title: String) -> Unit,
    onOpenReadingList: (serverId: String, readingListId: Int, title: String) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onSelectSourceFilter: (String?) -> Unit = {},
    onQuickLaunchSeries: (serverId: String, seriesId: Int) -> Unit = { _, _ -> },
) {
    var sourceFilterMenuExpanded by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(Res.string.home_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    )
                },
                actions = {
                    if (uiState.sources.size > 1) {
                        val activeSource = uiState.selectedSourceFilterId?.let { id ->
                            uiState.sources.firstOrNull { it.id == id }
                        }
                        val activeFilterName = activeSource?.let {
                            if (it is ContentSource.Local) "Local" else it.displayName
                        } ?: "All Sources"
                        val activeFilterIcon = when (activeSource) {
                            is ContentSource.Opds -> Icons.Default.Public
                            is ContentSource.Local -> Icons.Default.Folder
                            else -> Icons.Default.Dns
                        }
                        Box {
                            FilterChip(
                                selected = uiState.selectedSourceFilterId != null,
                                onClick = { sourceFilterMenuExpanded = true },
                                label = {
                                    Text(
                                        text = activeFilterName,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = activeFilterIcon,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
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
                                expanded = sourceFilterMenuExpanded,
                                onDismissRequest = { sourceFilterMenuExpanded = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("All Sources") },
                                    trailingIcon = if (uiState.selectedSourceFilterId == null) {
                                        { Icon(Icons.Default.Check, contentDescription = null) }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        sourceFilterMenuExpanded = false
                                        onSelectSourceFilter(null)
                                    },
                                )
                                uiState.sources.forEach { source ->
                                    val icon = when (source) {
                                        is ContentSource.Kavita -> Icons.Default.Dns
                                        is ContentSource.Opds -> Icons.Default.Public
                                        is ContentSource.Local -> Icons.Default.Folder
                                    }
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (source is ContentSource.Local) "Local" else source.displayName,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = icon,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        },
                                        trailingIcon = if (uiState.selectedSourceFilterId == source.id) {
                                            { Icon(Icons.Default.Check, contentDescription = null) }
                                        } else {
                                            null
                                        },
                                        onClick = {
                                            sourceFilterMenuExpanded = false
                                            onSelectSourceFilter(source.id)
                                        },
                                    )
                                }
                            }
                        }
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = stringResource(Res.string.home_settings_cd),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (uiState.authState) {
                AuthState.Loading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
                AuthState.LocalOnly,
                AuthState.Unauthenticated,
                -> {
                    LocalOnlyHomeContent(
                        uiState = uiState,
                        onOpenLocalComic = onOpenLocalComic,
                        onOpenSettings = onOpenSettings,
                    )
                }
                is AuthState.Authenticated -> {
                    ConnectedHomeContent(
                        uiState = uiState,
                        onRefresh = onRefresh,
                        onOpenSeries = onOpenSeries,
                        onQuickLaunchSeries = onQuickLaunchSeries,
                        onOpenLocalComic = onOpenLocalComic,
                        onOpenCollection = onOpenCollection,
                        onOpenReadingList = onOpenReadingList,
                        onOpenSettings = onOpenSettings,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConnectedHomeContent(
    uiState: HomeUiState,
    onRefresh: () -> Unit,
    onOpenSeries: (serverId: String, seriesId: Int) -> Unit,
    onQuickLaunchSeries: (serverId: String, seriesId: Int) -> Unit,
    onOpenLocalComic: (Long) -> Unit,
    onOpenCollection: (serverId: String, collectionId: Int, title: String) -> Unit,
    onOpenReadingList: (serverId: String, readingListId: Int, title: String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val serverNames = uiState.serverNamesById
    val showServerBadges = uiState.showServerBadges
    PullToRefreshBox(
        isRefreshing = uiState.isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        when {
            uiState.isLoading && !uiState.hasAnyContent -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
            uiState.hasError && !uiState.hasAnyContent -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (!uiState.isOnline) {
                        OfflineBanner(modifier = Modifier.padding(bottom = 16.dp))
                    }
                    Text(
                        text = stringResource(Res.string.home_error_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(Res.string.home_error_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(onClick = onRefresh) {
                        Text(text = stringResource(Res.string.home_retry))
                    }
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag(HOME_FEED_LIST_TAG),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    if (!uiState.isOnline) {
                        item(key = "offline_banner", contentType = "offline_banner") {
                            OfflineBanner(
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }

                    if (uiState.isSessionExpired) {
                        item(key = "session_expired_banner", contentType = "session_expired_banner") {
                            SessionExpiredBanner(
                                onSignInClick = onOpenSettings,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }

                    if (uiState.continueReading.isNotEmpty()) {
                        item(key = "section_on_deck", contentType = "carousel_section") {
                            CarouselSection(titleRes = Res.string.home_section_on_deck) {
                                items(
                                    items = uiState.continueReading,
                                    key = { "continue_${it.key}" },
                                    contentType = {
                                        when (it) {
                                            is ContinueReadingItem.KavitaSeries -> "series_card"
                                            is ContinueReadingItem.LocalBook -> "local_comic_card"
                                        }
                                    },
                                ) { item ->
                                    when (item) {
                                        is ContinueReadingItem.KavitaSeries -> {
                                            val series = item.series
                                            val key = series.serverId to series.id
                                            SeriesComicCard(
                                                series = series,
                                                isDownloaded = item.isDownloaded,
                                                onClick = { onOpenSeries(series.serverId, series.id) },
                                                onQuickLaunch = { onQuickLaunchSeries(series.serverId, series.id) },
                                                isQuickLaunching = uiState.quickLaunchingSeriesKey == key,
                                                serverLabel = item.sourceLabel,
                                            )
                                        }
                                        is ContinueReadingItem.LocalBook -> {
                                            LocalComicCard(
                                                comic = item.comic,
                                                sourceLabel = item.sourceLabel,
                                                onClick = { onOpenLocalComic(item.comic.id) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (uiState.recentlyUpdated.isNotEmpty()) {
                        item(key = "section_recently_updated", contentType = "carousel_section") {
                            CarouselSection(titleRes = Res.string.home_section_recently_updated) {
                                items(
                                    items = uiState.recentlyUpdated,
                                    key = { "updated_${it.serverId}_${it.id}" },
                                    contentType = { "series_card" },
                                ) { series ->
                                    val key = series.serverId to series.id
                                    SeriesComicCard(
                                        series = series,
                                        isDownloaded = key in uiState.downloadedSeriesKeys,
                                        onClick = { onOpenSeries(series.serverId, series.id) },
                                        onQuickLaunch = { onQuickLaunchSeries(series.serverId, series.id) },
                                        isQuickLaunching = uiState.quickLaunchingSeriesKey == key,
                                        serverLabel = if (showServerBadges) serverNames[series.serverId] else null,
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.recentlyAdded.isNotEmpty()) {
                        item(key = "section_recently_added", contentType = "carousel_section") {
                            CarouselSection(titleRes = Res.string.home_section_recently_added) {
                                items(
                                    items = uiState.recentlyAdded,
                                    key = { "added_${it.serverId}_${it.id}" },
                                    contentType = { "series_card" },
                                ) { series ->
                                    val key = series.serverId to series.id
                                    SeriesComicCard(
                                        series = series,
                                        isDownloaded = key in uiState.downloadedSeriesKeys,
                                        onClick = { onOpenSeries(series.serverId, series.id) },
                                        onQuickLaunch = { onQuickLaunchSeries(series.serverId, series.id) },
                                        isQuickLaunching = uiState.quickLaunchingSeriesKey == key,
                                        serverLabel = if (showServerBadges) serverNames[series.serverId] else null,
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.wantToRead.isNotEmpty()) {
                        item(key = "section_want_to_read", contentType = "carousel_section") {
                            CarouselSection(titleRes = Res.string.home_section_want_to_read) {
                                items(
                                    items = uiState.wantToRead,
                                    key = { "want_${it.serverId}_${it.id}" },
                                    contentType = { "series_card" },
                                ) { series ->
                                    val key = series.serverId to series.id
                                    SeriesComicCard(
                                        series = series,
                                        isDownloaded = key in uiState.downloadedSeriesKeys,
                                        onClick = { onOpenSeries(series.serverId, series.id) },
                                        onQuickLaunch = { onQuickLaunchSeries(series.serverId, series.id) },
                                        isQuickLaunching = uiState.quickLaunchingSeriesKey == key,
                                        serverLabel = if (showServerBadges) serverNames[series.serverId] else null,
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.readingLists.isNotEmpty()) {
                        item(key = "section_reading_lists", contentType = "carousel_section") {
                            CarouselSection(titleRes = Res.string.home_section_reading_lists) {
                                items(
                                    items = uiState.readingLists,
                                    key = { "rl_${it.serverId}_${it.id}" },
                                    contentType = { "reading_list_card" },
                                ) { readingList ->
                                    ReadingListCard(
                                        readingList = readingList,
                                        serverLabel = if (showServerBadges) serverNames[readingList.serverId] else null,
                                        onClick = { onOpenReadingList(readingList.serverId, readingList.id, readingList.title) },
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.collections.isNotEmpty()) {
                        item(key = "section_collections", contentType = "carousel_section") {
                            CarouselSection(titleRes = Res.string.home_section_collections) {
                                items(
                                    items = uiState.collections,
                                    key = { "col_${it.serverId}_${it.id}" },
                                    contentType = { "collection_card" },
                                ) { collection ->
                                    CollectionCard(
                                        collection = collection,
                                        serverLabel = if (showServerBadges) serverNames[collection.serverId] else null,
                                        onClick = { onOpenCollection(collection.serverId, collection.id, collection.title) },
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.localComics.isNotEmpty()) {
                        val sourceNames = uiState.sourceNamesById
                        val showSourceBadges = uiState.showSourceBadges
                        item(key = "section_local_comics", contentType = "carousel_section") {
                            CarouselSection(titleRes = Res.string.home_section_local_comics) {
                                items(
                                    items = uiState.localComics,
                                    key = { it.id },
                                    contentType = { "local_comic_card" },
                                ) { comic ->
                                    val badge = if (showSourceBadges) {
                                        val srcId = comic.sourceOpdsCatalogId
                                            ?.let(ContentSourceIds::opds)
                                            ?: ContentSourceIds.LOCAL
                                        sourceNames[srcId] ?: "Local"
                                    } else {
                                        null
                                    }
                                    LocalComicCard(
                                        comic = comic,
                                        sourceLabel = badge,
                                        onClick = { onOpenLocalComic(comic.id) },
                                    )
                                }
                            }
                        }
                    }

                    if (!uiState.hasAnyContent && !uiState.isLoading) {
                        item(key = "empty_connected", contentType = "empty_message") {
                            HomeEmptyMessage(
                                title = stringResource(Res.string.home_empty_connected_title),
                                subtitle = stringResource(Res.string.home_empty_connected_subtitle),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 48.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalOnlyHomeContent(
    uiState: HomeUiState,
    onOpenLocalComic: (Long) -> Unit,
    onOpenSettings: () -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 136.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(
            key = "local_only_banner",
            span = { GridItemSpan(maxLineSpan) },
            contentType = "local_only_banner",
        ) {
            LocalOnlyConnectBanner(onConnectClick = onOpenSettings)
        }

        if (uiState.localComics.isNotEmpty()) {
            item(
                key = "local_section_header",
                span = { GridItemSpan(maxLineSpan) },
                contentType = "section_header",
            ) {
                Text(
                    text = stringResource(Res.string.home_section_local_comics),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            items(
                items = uiState.localComics,
                key = { it.id },
                contentType = { "local_comic_card" },
            ) { comic ->
                LocalComicCard(
                    comic = comic,
                    onClick = { onOpenLocalComic(comic.id) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            item(
                key = "local_only_empty",
                span = { GridItemSpan(maxLineSpan) },
                contentType = "empty_message",
            ) {
                HomeEmptyMessage(
                    title = stringResource(Res.string.home_empty_local_title),
                    subtitle = stringResource(Res.string.home_empty_local_subtitle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 48.dp),
                )
            }
        }
    }
}

@Composable
private fun CarouselSection(
    titleRes: StringResource,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
private fun OfflineBanner(
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Default.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = stringResource(Res.string.home_offline_banner),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SessionExpiredBanner(
    onSignInClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Default.LockClock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = stringResource(Res.string.home_session_expired_banner),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onSignInClick) {
                Text(text = stringResource(Res.string.home_session_expired_action))
            }
        }
    }
}

@Composable
private fun LocalOnlyConnectBanner(
    onConnectClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Default.CloudQueue,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(Res.string.home_local_only_banner_title),
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(Res.string.home_local_only_banner_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onConnectClick) {
                Text(text = stringResource(Res.string.home_local_only_banner_action))
            }
        }
    }
}

@Composable
private fun HomeEmptyMessage(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

internal const val HOME_FEED_LIST_TAG = "home_feed_list"
