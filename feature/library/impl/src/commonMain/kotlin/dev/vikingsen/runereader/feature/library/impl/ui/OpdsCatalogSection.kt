package dev.vikingsen.runereader.feature.library.impl.ui

import dev.vikingsen.runereader.feature.library.impl.resources.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.vikingsen.runereader.core.model.OpdsAcquisition
import dev.vikingsen.runereader.core.model.OpdsCatalogProfile
import dev.vikingsen.runereader.core.model.OpdsEntry
import dev.vikingsen.runereader.core.model.OpdsImage
import dev.vikingsen.runereader.core.model.OpdsServerType
import dev.vikingsen.runereader.feature.library.impl.ui.components.CoverArtwork

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpdsCatalogSection(
    uiState: OpdsCatalogUiState,
    onSelectCatalog: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenNavigationEntry: (OpdsEntry) -> Unit,
    onOpenFacet: (href: String, title: String) -> Unit,
    onNavigateBack: () -> Unit,
    onNavigateToRoot: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onLoadNextPage: () -> Unit,
    onSelectEntry: (OpdsEntry?) -> Unit,
    onDownloadAndOpen: (OpdsEntry, OpdsAcquisition) -> Unit,
    onOpenAddCatalogDialog: (OpdsCatalogProfile?) -> Unit,
    onDismissAddCatalogDialog: () -> Unit,
    onSaveCatalog: (
        name: String,
        url: String,
        username: String,
        password: String,
        serverType: OpdsServerType,
        kosyncEnabled: Boolean,
    ) -> Unit,
    modifier: Modifier = Modifier,
    showCatalogSwitcher: Boolean = true,
) {
    val activeCatalog = uiState.activeCatalog

    Column(modifier = modifier.fillMaxSize()) {
        if (uiState.catalogs.isEmpty()) {
            OpdsEmptyCatalogsState(
                onAddCatalog = { onOpenAddCatalogDialog(null) },
            )
        } else {
            if (showCatalogSwitcher) {
                OpdsCatalogHeaderBar(
                    catalogs = uiState.catalogs,
                    activeCatalog = activeCatalog,
                    isLoading = uiState.isLoadingFeed,
                    onSelectCatalog = onSelectCatalog,
                    onAddCatalog = { onOpenAddCatalogDialog(null) },
                    onRefresh = onRefresh,
                )
            }

            if (uiState.canNavigateBack) {
                OpdsBreadcrumbBar(
                    title = uiState.feedStack.lastOrNull()?.title.orEmpty(),
                    showRootButton = uiState.feedStack.size > 2,
                    onBack = onNavigateBack,
                    onRoot = onNavigateToRoot,
                )
            }

            if (uiState.rootSearchLink != null) {
                OpdsSearchBar(
                    query = uiState.searchQuery,
                    onQueryChange = onSearchQueryChange,
                    onSubmit = onSubmitSearch,
                )
            }

            val currentFeed = uiState.currentFeed
            if (currentFeed != null && currentFeed.facets.isNotEmpty()) {
                OpdsFacetBar(
                    feed = currentFeed,
                    onFacetClick = onOpenFacet,
                )
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    uiState.isLoadingFeed && currentFeed == null -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    uiState.errorMessage != null && currentFeed == null -> {
                        OpdsErrorState(
                            message = uiState.errorMessage,
                            onRetry = onRefresh,
                        )
                    }
                    currentFeed != null && currentFeed.entries.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(Res.string.opds_feed_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    currentFeed != null && activeCatalog != null -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (uiState.isLoadingFeed) {
                                item(key = "loading_bar", contentType = "loading_bar") {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                            }
                            if (uiState.errorMessage != null) {
                                item(key = "inline_error", contentType = "inline_error") {
                                    Text(
                                        text = uiState.errorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.padding(vertical = 4.dp),
                                    )
                                }
                            }
                            items(
                                items = currentFeed.entries,
                                key = { entry -> "${entry.id}_${entry.navigationHref}_${entry.title}" },
                                contentType = { if (it.isNavigation) "opds_nav" else "opds_pub" },
                            ) { entry ->
                                if (entry.isNavigation) {
                                    OpdsNavigationRow(
                                        catalogId = activeCatalog.id,
                                        entry = entry,
                                        onClick = { onOpenNavigationEntry(entry) },
                                    )
                                } else {
                                    OpdsPublicationRow(
                                        catalogId = activeCatalog.id,
                                        entry = entry,
                                        onClick = { onSelectEntry(entry) },
                                    )
                                }
                            }
                            if (currentFeed.hasMorePages) {
                                item(key = "load_more", contentType = "load_more") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 12.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (uiState.isLoadingMore) {
                                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                        } else {
                                            OutlinedButton(onClick = onLoadNextPage) {
                                                Text(stringResource(Res.string.opds_load_more))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    uiState.selectedEntry?.let { entry ->
        if (activeCatalog != null) {
            OpdsEntryDetailSheet(
                catalogId = activeCatalog.id,
                entry = entry,
                downloadingHref = uiState.downloadingAcquisitionHref,
                downloadProgress = uiState.downloadProgress,
                downloadError = uiState.downloadError,
                onDownloadAndOpen = { acq -> onDownloadAndOpen(entry, acq) },
                onDismiss = {
                    if (uiState.downloadingAcquisitionHref == null) {
                        onSelectEntry(null)
                    }
                },
            )
        }
    }

    if (uiState.showAddCatalogDialog) {
        OpdsAddCatalogDialog(
            editing = uiState.editingCatalog,
            isSaving = uiState.isSavingCatalog,
            errorMessage = uiState.catalogDialogError,
            onDismiss = onDismissAddCatalogDialog,
            onSave = onSaveCatalog,
        )
    }
}

@Composable
private fun OpdsEmptyCatalogsState(
    onAddCatalog: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Default.Public,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(48.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(Res.string.opds_empty_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(Res.string.opds_empty_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = onAddCatalog) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(Res.string.opds_add_catalog))
        }
    }
}

@Composable
private fun OpdsCatalogHeaderBar(
    catalogs: List<OpdsCatalogProfile>,
    activeCatalog: OpdsCatalogProfile?,
    isLoading: Boolean,
    onSelectCatalog: (String) -> Unit,
    onAddCatalog: () -> Unit,
    onRefresh: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(modifier = Modifier.weight(1f)) {
            FilterChip(
                selected = true,
                onClick = { expanded = true },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Public,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                label = {
                    Text(
                        text = activeCatalog?.name ?: stringResource(Res.string.opds_select_catalog),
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
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                catalogs.forEach { catalog ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(
                                    text = catalog.name,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = catalog.catalogUrl,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        },
                        trailingIcon = if (catalog.id == activeCatalog?.id) {
                            { Icon(Icons.Default.Check, contentDescription = null) }
                        } else {
                            null
                        },
                        onClick = {
                            expanded = false
                            onSelectCatalog(catalog.id)
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.opds_add_catalog)) },
                    leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                    onClick = {
                        expanded = false
                        onAddCatalog()
                    },
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onAddCatalog) {
                Icon(Icons.Default.Add, contentDescription = stringResource(Res.string.opds_add_catalog_cd))
            }
            IconButton(onClick = onRefresh, enabled = !isLoading) {
                Icon(Icons.Default.Refresh, contentDescription = stringResource(Res.string.opds_refresh_cd))
            }
        }
    }
}

@Composable
private fun OpdsBreadcrumbBar(
    title: String,
    showRootButton: Boolean,
    onBack: () -> Unit,
    onRoot: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.opds_back_cd))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (showRootButton) {
            IconButton(onClick = onRoot) {
                Icon(Icons.Default.Home, contentDescription = stringResource(Res.string.opds_root_cd))
            }
        }
    }
}

@Composable
private fun OpdsSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        placeholder = { Text(stringResource(Res.string.opds_search_placeholder)) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Default.Clear, contentDescription = stringResource(Res.string.opds_clear_search_cd))
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

@Composable
private fun OpdsFacetBar(
    feed: dev.vikingsen.runereader.core.model.OpdsFeed,
    onFacetClick: (href: String, title: String) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        feed.facets.forEach { group ->
            items(
                items = group.facets,
                key = { "${group.title}_${it.href}_${it.title}" },
                contentType = { "opds_facet" },
            ) { facet ->
                FilterChip(
                    selected = facet.isActive,
                    onClick = { onFacetClick(facet.href, facet.title) },
                    label = {
                        val label = if (facet.count != null) "${facet.title} (${facet.count})" else facet.title
                        Text(label, maxLines = 1)
                    },
                )
            }
        }
    }
}

@Composable
private fun OpdsNavigationRow(
    catalogId: String,
    entry: OpdsEntry,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            entry.preferredImageUrl?.let { imgUrl ->
                CoverArtwork(
                    model = OpdsImage(catalogId = catalogId, url = imgUrl),
                    title = entry.title,
                    contentDescription = entry.title,
                    fallbackFontSize = 18.sp,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
                Spacer(modifier = Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = entry.subtitle ?: entry.summary
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            entry.navigationCount?.let { count ->
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun OpdsPublicationRow(
    catalogId: String,
    entry: OpdsEntry,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            CoverArtwork(
                model = entry.preferredImageUrl?.let { OpdsImage(catalogId = catalogId, url = it) },
                title = entry.title,
                contentDescription = entry.title,
                fallbackFontSize = 22.sp,
                modifier = Modifier
                    .width(64.dp)
                    .aspectRatio(0.67f)
                    .clip(RoundedCornerShape(8.dp)),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.authors.isNotEmpty()) {
                    Text(
                        text = entry.authors.joinToString(", "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!entry.summary.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = entry.summary.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    entry.acquisitions
                        .map { it.formatLabel to it.isSupported }
                        .distinctBy { it.first }
                        .take(4)
                        .forEach { (label, supported) ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (supported) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (supported) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                }
            }
        }
    }
}

@Composable
private fun OpdsErrorState(
    message: String,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(onClick = onRetry) {
            Text(stringResource(Res.string.opds_retry))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OpdsEntryDetailSheet(
    catalogId: String,
    entry: OpdsEntry,
    downloadingHref: String?,
    downloadProgress: Float?,
    downloadError: OpdsDownloadError?,
    onDownloadAndOpen: (OpdsAcquisition) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                CoverArtwork(
                    model = (entry.coverUrl ?: entry.thumbnailUrl)?.let {
                        OpdsImage(catalogId = catalogId, url = it)
                    },
                    title = entry.title,
                    contentDescription = entry.title,
                    fallbackFontSize = 26.sp,
                    modifier = Modifier
                        .width(84.dp)
                        .aspectRatio(0.67f)
                        .clip(RoundedCornerShape(10.dp)),
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    if (entry.authors.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = entry.authors.joinToString(", "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!entry.publisher.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = entry.publisher.orEmpty(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            HorizontalDivider()

            Text(
                text = stringResource(Res.string.opds_available_formats),
                style = MaterialTheme.typography.titleSmall,
            )

            entry.acquisitions.forEach { acq ->
                val isDownloadingThis = downloadingHref == acq.href
                val isAnyDownloading = downloadingHref != null
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val displayTitle = acq.title
                                ?.takeIf { it.isNotBlank() }
                                ?.replace("%20", " ")
                                ?: acq.formatLabel
                            Text(
                                text = displayTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val meta = buildList {
                                add(acq.formatLabel)
                                acq.lengthBytes?.let { bytes ->
                                    val mb = bytes / (1024.0 * 1024.0)
                                    add(if (mb >= 0.1) "${((mb * 10).toInt() / 10.0)} MB" else "${bytes / 1024} KB")
                                }
                                if (!acq.isSupported) add(stringResource(Res.string.opds_unsupported))
                            }.joinToString(" • ")
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { onDownloadAndOpen(acq) },
                            enabled = acq.isSupported && !isAnyDownloading,
                        ) {
                            if (isDownloadingThis) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(Res.string.opds_downloading))
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(if (acq.isSupported) Res.string.opds_download_and_read else Res.string.opds_unsupported))
                            }
                        }
                    }
                    if (isDownloadingThis) {
                        if (downloadProgress != null) {
                            LinearProgressIndicator(
                                progress = { downloadProgress },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                    if (downloadError?.acquisitionHref == acq.href) {
                        Text(
                            text = downloadError.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
            }

            if (!entry.summary.isNullOrBlank()) {
                HorizontalDivider()
                Text(
                    text = entry.summary.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OpdsAddCatalogDialog(
    editing: OpdsCatalogProfile?,
    isSaving: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        url: String,
        username: String,
        password: String,
        serverType: OpdsServerType,
        kosyncEnabled: Boolean,
    ) -> Unit,
) {
    var name by remember(editing?.id) { mutableStateOf(editing?.name.orEmpty()) }
    var url by remember(editing?.id) { mutableStateOf(editing?.catalogUrl.orEmpty()) }
    var username by remember(editing?.id) { mutableStateOf(editing?.username.orEmpty()) }
    val passwordState = remember(editing?.id) { TextFieldState() }
    var serverType by remember(editing?.id) { mutableStateOf(editing?.serverType ?: OpdsServerType.GENERIC) }
    var kosyncEnabled by remember(editing?.id) { mutableStateOf(editing?.kosyncEnabled ?: false) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text(stringResource(if (editing != null) Res.string.opds_edit_catalog else Res.string.opds_add_catalog)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(Res.string.opds_server_type_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OpdsServerType.entries.forEach { option ->
                        val label = when (option) {
                            OpdsServerType.GENERIC -> stringResource(Res.string.opds_server_type_generic)
                            OpdsServerType.CALIBRE_WEB_AUTOMATED -> stringResource(Res.string.opds_server_type_cwa)
                            OpdsServerType.KAVITA -> stringResource(Res.string.opds_server_type_kavita)
                        }
                        FilterChip(
                            selected = serverType == option,
                            onClick = {
                                serverType = option
                                kosyncEnabled = option != OpdsServerType.GENERIC
                            },
                            enabled = !isSaving,
                            label = { Text(label) },
                        )
                    }
                }
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(Res.string.opds_catalog_url_label)) },
                    placeholder = {
                        Text(
                            when (serverType) {
                                OpdsServerType.CALIBRE_WEB_AUTOMATED -> "https://cwa.example.com/opds"
                                OpdsServerType.KAVITA -> "https://kavita.example.com/api/opds/<AuthKey>"
                                OpdsServerType.GENERIC -> "https://example.com/opds"
                            },
                        )
                    },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(Res.string.opds_name_label)) },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(Res.string.opds_username_label)) },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedSecureTextField(
                    state = passwordState,
                    label = {
                        Text(
                            stringResource(
                                if (editing != null && editing.requiresAuth) {
                                    Res.string.opds_password_keep_label
                                } else {
                                    Res.string.opds_password_label
                                },
                            ),
                        )
                    },
                    textObfuscationMode = TextObfuscationMode.Hidden,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (serverType != OpdsServerType.GENERIC) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = stringResource(Res.string.opds_kosync_title),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = when (serverType) {
                                    OpdsServerType.CALIBRE_WEB_AUTOMATED -> stringResource(Res.string.opds_kosync_cwa_subtitle)
                                    OpdsServerType.KAVITA -> stringResource(Res.string.opds_kosync_kavita_subtitle)
                                    OpdsServerType.GENERIC -> ""
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = kosyncEnabled,
                            onCheckedChange = { kosyncEnabled = it },
                            enabled = !isSaving,
                        )
                    }
                }
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, url, username, passwordState.text.toString(), serverType, kosyncEnabled) },
                enabled = url.trim().isNotEmpty() && !isSaving,
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(stringResource(Res.string.opds_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text(stringResource(Res.string.opds_cancel))
            }
        },
    )
}
