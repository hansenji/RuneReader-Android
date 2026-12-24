package dev.vikingsen.runereader.feature.settings.impl

import dev.vikingsen.runereader.feature.settings.impl.resources.*

import org.jetbrains.compose.resources.StringResource
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.DictionaryCatalogEntry
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.FitMode
import dev.vikingsen.runereader.core.model.GuidedViewMode
import dev.vikingsen.runereader.core.model.InstalledDictionary
import dev.vikingsen.runereader.core.model.ReaderColorFilter
import dev.vikingsen.runereader.core.model.TapZoneLayout
import kotlin.math.roundToInt
import dev.vikingsen.runereader.core.model.OpdsCatalogProfile
import dev.vikingsen.runereader.core.model.OpdsServerType
import dev.vikingsen.runereader.core.model.PinnedChapterSummary
import dev.vikingsen.runereader.core.model.PrefetchScope
import dev.vikingsen.runereader.core.model.ReaderBackground
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.model.ReaderScreenTimeout
import dev.vikingsen.runereader.core.model.ServerProfile

@Composable
fun SettingsRouteScreen(
    viewModel: SettingsViewModel,
    onOpenLogin: (isReauth: Boolean, reauthServerId: String?, isAddingServer: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val latestOnOpenLogin by rememberUpdatedState(onOpenLogin)

    LaunchedEffect(viewModel) {
        viewModel.navigationEvents.collect { event ->
            when (event) {
                is SettingsNavigationEvent.OpenLogin -> latestOnOpenLogin(
                    event.isReauth,
                    event.reauthServerId,
                    event.isAddingServer,
                )
            }
        }
    }

    SettingsScreen(
        uiState = uiState,
        onSyncProgressNow = viewModel::onSyncProgressNow,
        onReauthenticateClick = viewModel::onReauthenticateClick,
        onAddServerClick = viewModel::onAddServerClick,
        onSelectActiveServer = viewModel::onSelectActiveServer,
        onRequestRenameServer = viewModel::onRequestRenameServer,
        onDismissRenameDialog = viewModel::onDismissRenameDialog,
        onConfirmRenameServer = viewModel::onConfirmRenameServer,
        onConfirmEditKavitaServer = viewModel::onConfirmEditKavitaServer,
        onConnectServerClick = viewModel::onConnectServerClick,
        onRequestDisconnect = viewModel::onRequestDisconnect,
        onDismissDisconnectDialog = viewModel::onDismissDisconnectDialog,
        onConfirmDisconnect = viewModel::onConfirmDisconnect,
        onReaderModeSelected = viewModel::onReaderModeSelected,
        onFitModeSelected = viewModel::onFitModeSelected,
        onDoublePageModeSelected = viewModel::onDoublePageModeSelected,
        onGuidedViewModeSelected = viewModel::onGuidedViewModeSelected,
        onGuidedSpotlightChanged = viewModel::onGuidedSpotlightChanged,
        onCoverOffsetChanged = viewModel::onCoverOffsetChanged,
        onVolumeKeysChanged = viewModel::onVolumeKeysChanged,
        onReaderBackgroundSelected = viewModel::onReaderBackgroundSelected,
        onReaderScreenTimeoutSelected = viewModel::onReaderScreenTimeoutSelected,
        onShowPageCounterChanged = viewModel::onShowPageCounterChanged,
        onAutoCropMarginsChanged = viewModel::onAutoCropMarginsChanged,
        onCustomBrightnessEnabledChanged = viewModel::onCustomBrightnessEnabledChanged,
        onCustomBrightnessChanged = viewModel::onCustomBrightnessChanged,
        onReaderColorFilterSelected = viewModel::onReaderColorFilterSelected,
        onReaderContrastChanged = viewModel::onReaderContrastChanged,
        onTapZoneLayoutSelected = viewModel::onTapZoneLayoutSelected,
        onInvertTapZonesChanged = viewModel::onInvertTapZonesChanged,
        onPrefetchScopeSelected = viewModel::onPrefetchScopeSelected,
        onPrefetchWifiOnlyChanged = viewModel::onPrefetchWifiOnlyChanged,
        onDownloadsWifiOnlyChanged = viewModel::onDownloadsWifiOnlyChanged,
        onPrefetchCacheLimitSelected = viewModel::onPrefetchCacheLimitSelected,
        onClearPrefetchCache = viewModel::onClearPrefetchCache,
        onRemovePinnedChapter = viewModel::onRemovePinnedChapter,
        onCancelChapterDownload = viewModel::onCancelChapterDownload,
        onStatusMessageConsumed = viewModel::onStatusMessageConsumed,
        onOpenAddOpdsCatalog = viewModel::onOpenAddOpdsCatalog,
        onDismissOpdsCatalogDialog = viewModel::onDismissOpdsCatalogDialog,
        onSaveOpdsCatalog = viewModel::onSaveOpdsCatalog,
        onRequestRemoveOpdsCatalog = viewModel::onRequestRemoveOpdsCatalog,
        onDismissRemoveOpdsCatalogDialog = viewModel::onDismissRemoveOpdsCatalogDialog,
        onConfirmRemoveOpdsCatalog = viewModel::onConfirmRemoveOpdsCatalog,
        onCancelOpdsDownload = viewModel::onCancelOpdsDownload,
        onDismissOpdsDownload = viewModel::onDismissOpdsDownload,
        onOpenDictionaryCatalog = { viewModel.onSetShowDictionaryCatalogDialog(true) },
        onDismissDictionaryCatalog = { viewModel.onSetShowDictionaryCatalogDialog(false) },
        onDownloadDictionary = viewModel::onDownloadDictionary,
        onCancelDictionaryDownload = viewModel::onCancelDictionaryDownload,
        onImportDictionaryArchive = viewModel::onImportDictionaryArchive,
        onSetDictionaryEnabled = viewModel::onSetDictionaryEnabled,
        onRequestDeleteDictionary = viewModel::onRequestDeleteDictionary,
        onDismissDeleteDictionaryDialog = viewModel::onDismissDeleteDictionaryDialog,
        onConfirmDeleteDictionary = viewModel::onConfirmDeleteDictionary,
        onDictionaryOnlineFallbackChanged = viewModel::onDictionaryOnlineFallbackChanged,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    onSyncProgressNow: () -> Unit,
    onReauthenticateClick: (serverId: String?) -> Unit,
    onAddServerClick: () -> Unit,
    onConnectServerClick: () -> Unit,
    onRequestDisconnect: (serverId: String?) -> Unit,
    onDismissDisconnectDialog: () -> Unit,
    onConfirmDisconnect: () -> Unit,
    onReaderModeSelected: (ReaderMode) -> Unit,
    onFitModeSelected: (FitMode) -> Unit,
    onDoublePageModeSelected: (DoublePageMode) -> Unit,
    onGuidedViewModeSelected: (GuidedViewMode) -> Unit = {},
    onGuidedSpotlightChanged: (Boolean) -> Unit = {},
    onCoverOffsetChanged: (Boolean) -> Unit,
    onVolumeKeysChanged: (Boolean) -> Unit,
    onReaderBackgroundSelected: (ReaderBackground) -> Unit,
    onReaderScreenTimeoutSelected: (ReaderScreenTimeout) -> Unit = {},
    onShowPageCounterChanged: (Boolean) -> Unit,
    onPrefetchScopeSelected: (PrefetchScope) -> Unit,
    onPrefetchWifiOnlyChanged: (Boolean) -> Unit,
    onDownloadsWifiOnlyChanged: (Boolean) -> Unit = {},
    onPrefetchCacheLimitSelected: (Int) -> Unit,
    onClearPrefetchCache: () -> Unit,
    onRemovePinnedChapter: (serverId: String, chapterId: Int) -> Unit,
    onCancelChapterDownload: (serverId: String, chapterId: Int) -> Unit,
    onStatusMessageConsumed: () -> Unit,
    modifier: Modifier = Modifier,
    onSelectActiveServer: (String) -> Unit = {},
    onRequestRenameServer: (ServerProfile) -> Unit = {},
    onDismissRenameDialog: () -> Unit = {},
    onConfirmRenameServer: (serverId: String, newName: String) -> Unit = { _, _ -> },
    onConfirmEditKavitaServer: (serverId: String, newName: String, kosyncEnabled: Boolean) -> Unit = { id, name, _ ->
        onConfirmRenameServer(id, name)
    },
    onOpenAddOpdsCatalog: (OpdsCatalogProfile?) -> Unit = {},
    onDismissOpdsCatalogDialog: () -> Unit = {},
    onSaveOpdsCatalog: (
        name: String,
        url: String,
        username: String,
        password: String,
        serverType: OpdsServerType,
        kosyncEnabled: Boolean,
        kosyncUrlOverride: String?,
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    onRequestRemoveOpdsCatalog: (OpdsCatalogProfile) -> Unit = {},
    onDismissRemoveOpdsCatalogDialog: () -> Unit = {},
    onConfirmRemoveOpdsCatalog: () -> Unit = {},
    onCancelOpdsDownload: (String) -> Unit = {},
    onDismissOpdsDownload: (String) -> Unit = {},
    onAutoCropMarginsChanged: (Boolean) -> Unit = {},
    onCustomBrightnessEnabledChanged: (Boolean) -> Unit = {},
    onCustomBrightnessChanged: (Float) -> Unit = {},
    onReaderColorFilterSelected: (ReaderColorFilter) -> Unit = {},
    onReaderContrastChanged: (Float) -> Unit = {},
    onTapZoneLayoutSelected: (TapZoneLayout) -> Unit = {},
    onInvertTapZonesChanged: (Boolean) -> Unit = {},
    onOpenDictionaryCatalog: () -> Unit = {},
    onDismissDictionaryCatalog: () -> Unit = {},
    onDownloadDictionary: (DictionaryCatalogEntry) -> Unit = {},
    onCancelDictionaryDownload: (String) -> Unit = {},
    onImportDictionaryArchive: (String) -> Unit = {},
    onSetDictionaryEnabled: (String, Boolean) -> Unit = { _, _ -> },
    onRequestDeleteDictionary: (InstalledDictionary) -> Unit = {},
    onDismissDeleteDictionaryDialog: () -> Unit = {},
    onConfirmDeleteDictionary: () -> Unit = {},
    onDictionaryOnlineFallbackChanged: (Boolean) -> Unit = {},
) {
    val launchDictionaryPicker = rememberDictionaryArchivePicker(onArchivePicked = onImportDictionaryArchive)
    val snackbarHostState = remember { SnackbarHostState() }
    val statusMessageText = uiState.statusMessage?.let { statusMessageText(it) }

    LaunchedEffect(uiState.statusMessage, statusMessageText) {
        val text = statusMessageText ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(text)
        onStatusMessageConsumed()
    }

    uiState.renameTargetProfile?.let { profile ->
        var draftName by remember(profile.id) { mutableStateOf(profile.name) }
        var draftKosyncEnabled by remember(profile.id) { mutableStateOf(profile.kosyncEnabled) }
        AlertDialog(
            onDismissRequest = onDismissRenameDialog,
            title = { Text(text = stringResource(Res.string.settings_edit_server_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = draftName,
                        onValueChange = { draftName = it },
                        singleLine = true,
                        label = { Text(stringResource(Res.string.settings_server_name_label)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    SwitchSettingRow(
                        title = stringResource(Res.string.settings_kosync_toggle_title),
                        subtitle = stringResource(Res.string.settings_kavita_kosync_toggle_subtitle),
                        checked = draftKosyncEnabled,
                        onCheckedChange = { draftKosyncEnabled = it },
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { onConfirmEditKavitaServer(profile.id, draftName, draftKosyncEnabled) },
                    enabled = draftName.trim().isNotEmpty(),
                ) {
                    Text(stringResource(Res.string.settings_action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissRenameDialog) {
                    Text(text = stringResource(Res.string.settings_action_cancel))
                }
            },
        )
    }

    if (uiState.showOpdsCatalogDialog) {
        SettingsOpdsCatalogDialog(
            editing = uiState.editingOpdsCatalog,
            isSaving = uiState.isSavingOpdsCatalog,
            errorMessage = uiState.opdsCatalogDialogError,
            onDismiss = onDismissOpdsCatalogDialog,
            onSave = onSaveOpdsCatalog,
        )
    }

    if (uiState.showDictionaryCatalogDialog) {
        DictionaryCatalogDialog(
            catalog = uiState.dictionaryCatalog,
            installedIds = uiState.installedDictionaries.mapTo(HashSet()) { it.id },
            downloadProgress = uiState.dictionaryDownloadProgress,
            downloadErrors = uiState.dictionaryDownloadErrors,
            onDownload = onDownloadDictionary,
            onCancelDownload = onCancelDictionaryDownload,
            onDismiss = onDismissDictionaryCatalog,
        )
    }

    uiState.removeTargetDictionary?.let { targetDict ->
        DictionaryDeleteConfirmDialog(
            dictionary = targetDict,
            onConfirm = onConfirmDeleteDictionary,
            onDismiss = onDismissDeleteDictionaryDialog,
        )
    }

    uiState.removeTargetOpdsCatalog?.let { target ->
        AlertDialog(
            onDismissRequest = onDismissRemoveOpdsCatalogDialog,
            title = { Text(stringResource(Res.string.settings_remove_named_title, target.name)) },
            text = {
                Text(stringResource(Res.string.settings_remove_catalog_message))
            },
            confirmButton = {
                Button(
                    onClick = onConfirmRemoveOpdsCatalog,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(Res.string.settings_action_remove))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissRemoveOpdsCatalogDialog) {
                    Text(stringResource(Res.string.settings_action_cancel))
                }
            },
        )
    }

    if (uiState.showDisconnectConfirmDialog) {
        val targetName = (uiState.authState as? AuthState.Authenticated)
            ?.profileFor(uiState.disconnectTargetServerId.orEmpty())
            ?.name
        AlertDialog(
            onDismissRequest = onDismissDisconnectDialog,
            title = {
                Text(
                    text = if (targetName != null) {
                        stringResource(Res.string.settings_remove_named_title, targetName)
                    } else {
                        stringResource(Res.string.settings_disconnect_dialog_title)
                    },
                )
            },
            text = {
                Text(text = stringResource(Res.string.settings_disconnect_dialog_message))
            },
            confirmButton = {
                Button(
                    onClick = onConfirmDisconnect,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(text = stringResource(Res.string.settings_disconnect_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissDisconnectDialog) {
                    Text(text = stringResource(Res.string.settings_disconnect_dialog_cancel))
                }
            },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(Res.string.settings_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        val layoutDirection = LocalLayoutDirection.current
        val listPadding = PaddingValues(
            start = innerPadding.calculateStartPadding(layoutDirection) + 16.dp,
            top = innerPadding.calculateTopPadding() + 8.dp,
            end = innerPadding.calculateEndPadding(layoutDirection) + 16.dp,
            bottom = innerPadding.calculateBottomPadding() + 24.dp,
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp),
                contentPadding = listPadding,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item(key = "section_account", contentType = "section_account") {
                    SectionHeader(title = stringResource(Res.string.settings_section_account))
                    Spacer(modifier = Modifier.height(8.dp))
                    AccountServerCard(
                        authState = uiState.authState,
                        opdsCatalogs = uiState.preferences.opdsCatalogs,
                        isSyncing = uiState.isSyncing,
                        onSyncProgressNow = onSyncProgressNow,
                        onReauthenticateClick = onReauthenticateClick,
                        onAddServerClick = onAddServerClick,
                        onSelectActiveServer = onSelectActiveServer,
                        onRequestRenameServer = onRequestRenameServer,
                        onConnectServerClick = onConnectServerClick,
                        onRequestDisconnect = onRequestDisconnect,
                        onEditOpdsCatalog = { onOpenAddOpdsCatalog(it) },
                        onRemoveOpdsCatalog = onRequestRemoveOpdsCatalog,
                    )
                }

                item(key = "section_reader_defaults", contentType = "section_reader_defaults") {
                    SectionHeader(title = stringResource(Res.string.settings_section_reader_defaults))
                    Spacer(modifier = Modifier.height(8.dp))
                    ReaderDefaultsCard(
                        uiState = uiState,
                        onReaderModeSelected = onReaderModeSelected,
                        onFitModeSelected = onFitModeSelected,
                        onDoublePageModeSelected = onDoublePageModeSelected,
                        onGuidedViewModeSelected = onGuidedViewModeSelected,
                        onGuidedSpotlightChanged = onGuidedSpotlightChanged,
                        onCoverOffsetChanged = onCoverOffsetChanged,
                        onVolumeKeysChanged = onVolumeKeysChanged,
                        onReaderBackgroundSelected = onReaderBackgroundSelected,
                        onReaderScreenTimeoutSelected = onReaderScreenTimeoutSelected,
                        onShowPageCounterChanged = onShowPageCounterChanged,
                        onAutoCropMarginsChanged = onAutoCropMarginsChanged,
                        onCustomBrightnessEnabledChanged = onCustomBrightnessEnabledChanged,
                        onCustomBrightnessChanged = onCustomBrightnessChanged,
                        onReaderColorFilterSelected = onReaderColorFilterSelected,
                        onReaderContrastChanged = onReaderContrastChanged,
                        onTapZoneLayoutSelected = onTapZoneLayoutSelected,
                        onInvertTapZonesChanged = onInvertTapZonesChanged,
                    )
                }

                item(key = "section_dictionaries", contentType = "section_dictionaries") {
                    SectionHeader(title = stringResource(Res.string.settings_section_dictionaries))
                    Spacer(modifier = Modifier.height(8.dp))
                    DictionariesSettingsCard(
                        installedDictionaries = uiState.installedDictionaries,
                        downloadProgress = uiState.dictionaryDownloadProgress,
                        onlineFallbackEnabled = uiState.preferences.dictionaryOnlineFallbackEnabled,
                        onOpenCatalog = onOpenDictionaryCatalog,
                        onImportArchiveClick = launchDictionaryPicker,
                        onSetDictionaryEnabled = onSetDictionaryEnabled,
                        onRequestDeleteDictionary = onRequestDeleteDictionary,
                        onCancelDownload = onCancelDictionaryDownload,
                        onOnlineFallbackChanged = onDictionaryOnlineFallbackChanged,
                    )
                }

                item(key = "section_offline_storage", contentType = "section_offline_storage") {
                    SectionHeader(title = stringResource(Res.string.settings_section_offline_storage))
                    Spacer(modifier = Modifier.height(8.dp))
                    OfflineStorageCard(
                        uiState = uiState,
                        onPrefetchScopeSelected = onPrefetchScopeSelected,
                        onPrefetchWifiOnlyChanged = onPrefetchWifiOnlyChanged,
                        onDownloadsWifiOnlyChanged = onDownloadsWifiOnlyChanged,
                        onPrefetchCacheLimitSelected = onPrefetchCacheLimitSelected,
                        onClearPrefetchCache = onClearPrefetchCache,
                    )
                }

                item(key = "section_pinned_downloads_header", contentType = "section_header") {
                    val totalSizeText = formatBytes(uiState.storageStats.pinnedBytes)
                    val summaryText = pluralStringResource(
            resource = Res.plurals.settings_pinned_total_summary,
                        quantity = uiState.storageStats.pinnedChapterCount,
                        uiState.storageStats.pinnedChapterCount,
                        totalSizeText,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SectionHeader(title = stringResource(Res.string.settings_section_pinned_downloads))
                        Text(
                            text = summaryText,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (uiState.activeOpdsDownloads.isNotEmpty()) {
                    item(key = "opds_downloads_header", contentType = "pinned_group_header") {
                        Text(
                            text = stringResource(Res.string.settings_opds_downloads_header),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    items(
                        items = uiState.activeOpdsDownloads,
                        key = { "settings_opds_dl_${it.id}" },
                        contentType = { "pinned_chapter_row" },
                    ) { download ->
                        SettingsCard {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = download.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val statusLabel = when (download.status) {
                                            DownloadStatus.QUEUED -> stringResource(
                                                Res.string.settings_opds_download_queued,
                                                download.sourceName,
                                            )
                                            DownloadStatus.DOWNLOADING -> {
                                                val pct = download.progressFraction?.let { "${(it * 100).toInt()}%" }
                                                if (pct != null) {
                                                    stringResource(Res.string.settings_opds_download_progress, download.sourceName, pct)
                                                } else {
                                                    stringResource(Res.string.settings_opds_download_indeterminate, download.sourceName)
                                                }
                                            }
                                            DownloadStatus.FAILED -> download.errorMessage
                                                ?: stringResource(Res.string.settings_opds_download_failed)
                                            else -> download.sourceName
                                        }
                                        Text(
                                            text = statusLabel,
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
                                    TextButton(
                                        onClick = {
                                            if (download.status == DownloadStatus.FAILED) {
                                                onDismissOpdsDownload(download.id)
                                            } else {
                                                onCancelOpdsDownload(download.id)
                                            }
                                        },
                                    ) {
                                        Text(
                                            stringResource(
                                                if (download.status == DownloadStatus.FAILED) {
                                                    Res.string.settings_action_dismiss
                                                } else {
                                                    Res.string.settings_action_cancel
                                                },
                                            ),
                                        )
                                    }
                                }
                                if (download.status == DownloadStatus.DOWNLOADING || download.status == DownloadStatus.QUEUED) {
                                    val progress = download.progressFraction
                                    if (progress != null) {
                                        androidx.compose.material3.LinearProgressIndicator(
                                            progress = { progress },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    } else {
                                        androidx.compose.material3.LinearProgressIndicator(
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (uiState.pinnedChapters.isEmpty() && uiState.activeOpdsDownloads.isEmpty()) {
                    item(key = "pinned_empty", contentType = "pinned_empty") {
                        SettingsCard {
                            Text(
                                text = stringResource(Res.string.settings_pinned_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                } else {
                    val serverNames = (uiState.authState as? AuthState.Authenticated)
                        ?.profiles
                        ?.associate { it.id to it.name }
                        .orEmpty()
                    val grouped = uiState.pinnedChapters.groupBy { it.serverId }
                    val showGroupHeaders = grouped.size > 1 || serverNames.size > 1

                    grouped.forEach { (serverId, chapters) ->
                        if (showGroupHeaders) {
                            item(key = "pinned_group_$serverId", contentType = "pinned_group_header") {
                                Text(
                                    text = serverNames[serverId] ?: serverId,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                        items(
                            items = chapters,
                            key = { "pinned_${it.serverId}_${it.chapterId}" },
                            contentType = { "pinned_chapter_row" },
                        ) { item ->
                            PinnedChapterRowCard(
                                item = item,
                                onRemove = { onRemovePinnedChapter(item.serverId, item.chapterId) },
                                onCancel = { onCancelChapterDownload(item.serverId, item.chapterId) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun SettingsCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountServerCard(
    authState: AuthState,
    opdsCatalogs: List<OpdsCatalogProfile>,
    isSyncing: Boolean,
    onSyncProgressNow: () -> Unit,
    onReauthenticateClick: (serverId: String?) -> Unit,
    onAddServerClick: () -> Unit,
    onSelectActiveServer: (String) -> Unit,
    onRequestRenameServer: (ServerProfile) -> Unit,
    onConnectServerClick: () -> Unit,
    onRequestDisconnect: (serverId: String?) -> Unit,
    onEditOpdsCatalog: (OpdsCatalogProfile) -> Unit,
    onRemoveOpdsCatalog: (OpdsCatalogProfile) -> Unit,
) {
    SettingsCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (authState is AuthState.Loading) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                    )
                    Text(
                        text = stringResource(Res.string.settings_account_loading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                return@Column
            }

            val kavitaProfiles = (authState as? AuthState.Authenticated)?.profiles.orEmpty()
            val hasAnyServer = kavitaProfiles.isNotEmpty() || opdsCatalogs.isNotEmpty()

            if (!hasAnyServer) {
                when (authState) {
                    AuthState.LocalOnly -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.FolderOpen,
                                    contentDescription = stringResource(Res.string.settings_cd_account_icon),
                                    tint = MaterialTheme.colorScheme.secondary,
                                )
                                Text(
                                    text = stringResource(Res.string.settings_account_local_only),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            StatusBadge(
                                text = stringResource(Res.string.settings_account_local_only),
                                containerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f),
                                contentColor = MaterialTheme.colorScheme.secondary,
                            )
                        }
                        Text(
                            text = stringResource(Res.string.settings_account_local_only_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(onClick = onConnectServerClick) {
                            Text(text = stringResource(Res.string.settings_action_connect_server))
                        }
                    }

                    else -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CloudOff,
                                contentDescription = stringResource(Res.string.settings_cd_account_icon),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = stringResource(Res.string.settings_account_unauthenticated),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Text(
                            text = stringResource(Res.string.settings_account_unauthenticated_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(onClick = onConnectServerClick) {
                            Text(text = stringResource(Res.string.settings_action_connect_server))
                        }
                    }
                }
                return@Column
            }

            val authenticatedState = authState as? AuthState.Authenticated
            kavitaProfiles.forEachIndexed { index, profile ->
                if (index > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                }
                val isExpired = authenticatedState?.isExpired(profile.id) == true
                val isActive = authenticatedState?.activeServerId == profile.id

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = if (isExpired) {
                                Icons.Outlined.WarningAmber
                            } else {
                                Icons.Outlined.CloudDone
                            },
                            contentDescription = stringResource(
                                if (isExpired) {
                                    Res.string.settings_cd_warning_icon
                                } else {
                                    Res.string.settings_cd_account_icon
                                },
                            ),
                            tint = if (isExpired) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        )
                        Column {
                            Text(
                                text = profile.name,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${profile.username} · ${profile.serverUrl}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val badges = buildList {
                                add(stringResource(Res.string.settings_badge_kavita))
                                if (profile.kosyncEnabled) add(stringResource(Res.string.settings_badge_kosync))
                            }
                            Row(
                                modifier = Modifier.padding(top = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = badges.joinToString(" • "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                StatusBadge(
                                    text = when {
                                        isExpired -> stringResource(Res.string.settings_account_session_expired)
                                        kavitaProfiles.size > 1 && isActive -> stringResource(Res.string.settings_account_active)
                                        else -> stringResource(Res.string.settings_account_connected)
                                    },
                                    containerColor = if (isExpired) {
                                        MaterialTheme.colorScheme.error.copy(alpha = 0.18f)
                                    } else {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                    },
                                    contentColor = if (isExpired) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                )
                            }
                        }
                    }

                    IconButton(onClick = { onRequestRenameServer(profile) }) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = stringResource(Res.string.settings_cd_edit_server, profile.name),
                        )
                    }
                    IconButton(onClick = { onRequestDisconnect(profile.id) }) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = stringResource(Res.string.settings_cd_disconnect_server, profile.name),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }

                if (isExpired) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                    ) {
                        Text(
                            text = stringResource(Res.string.settings_account_session_expired_warning),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (isExpired) {
                        Button(onClick = { onReauthenticateClick(profile.id) }) {
                            Text(text = stringResource(Res.string.settings_action_reauthenticate))
                        }
                    } else {
                        if (kavitaProfiles.size > 1 && !isActive) {
                            OutlinedButton(onClick = { onSelectActiveServer(profile.id) }) {
                                Text(text = stringResource(Res.string.settings_action_set_active))
                            }
                        }
                        OutlinedButton(onClick = { onReauthenticateClick(profile.id) }) {
                            Text(text = stringResource(Res.string.settings_action_reauthenticate))
                        }
                    }
                }
            }

            opdsCatalogs.forEachIndexed { index, catalog ->
                if (kavitaProfiles.isNotEmpty() || index > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = catalog.name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = catalog.catalogUrl,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val badgeParts = buildList {
                            when (catalog.serverType) {
                                OpdsServerType.CALIBRE_WEB_AUTOMATED -> add(stringResource(Res.string.settings_badge_calibre_web))
                                OpdsServerType.KAVITA -> add(stringResource(Res.string.settings_badge_kavita_opds))
                                OpdsServerType.GENERIC -> add(stringResource(Res.string.settings_badge_generic_opds))
                            }
                            if (catalog.kosyncEnabled && catalog.resolvedKosyncUrl() != null) {
                                add(stringResource(Res.string.settings_badge_kosync))
                            }
                            if (!catalog.username.isNullOrBlank()) {
                                add(stringResource(Res.string.settings_badge_basic_auth, catalog.username.orEmpty()))
                            }
                        }
                        Text(
                            text = badgeParts.joinToString(" • "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    IconButton(onClick = { onEditOpdsCatalog(catalog) }) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = stringResource(Res.string.settings_cd_edit_server, catalog.name),
                        )
                    }
                    IconButton(onClick = { onRemoveOpdsCatalog(catalog) }) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = stringResource(Res.string.settings_cd_remove_server, catalog.name),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

            val canSyncProgress = kavitaProfiles.isNotEmpty() ||
                opdsCatalogs.any { it.kosyncEnabled && it.resolvedKosyncUrl() != null }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (canSyncProgress) {
                    Button(
                        onClick = onSyncProgressNow,
                        enabled = !isSyncing,
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = stringResource(Res.string.settings_action_syncing))
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(Res.string.settings_action_sync_progress))
                        }
                    }
                }

                OutlinedButton(onClick = onAddServerClick) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(Res.string.settings_action_add_server))
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun ReaderDefaultsCard(
    uiState: SettingsUiState,
    onReaderModeSelected: (ReaderMode) -> Unit,
    onFitModeSelected: (FitMode) -> Unit,
    onDoublePageModeSelected: (DoublePageMode) -> Unit,
    onGuidedViewModeSelected: (GuidedViewMode) -> Unit = {},
    onGuidedSpotlightChanged: (Boolean) -> Unit = {},
    onCoverOffsetChanged: (Boolean) -> Unit,
    onVolumeKeysChanged: (Boolean) -> Unit,
    onReaderBackgroundSelected: (ReaderBackground) -> Unit,
    onReaderScreenTimeoutSelected: (ReaderScreenTimeout) -> Unit,
    onShowPageCounterChanged: (Boolean) -> Unit,
    onAutoCropMarginsChanged: (Boolean) -> Unit = {},
    onCustomBrightnessEnabledChanged: (Boolean) -> Unit = {},
    onCustomBrightnessChanged: (Float) -> Unit = {},
    onReaderColorFilterSelected: (ReaderColorFilter) -> Unit = {},
    onReaderContrastChanged: (Float) -> Unit = {},
    onTapZoneLayoutSelected: (TapZoneLayout) -> Unit = {},
    onInvertTapZonesChanged: (Boolean) -> Unit = {},
) {
    val prefs = uiState.preferences
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsGroupCard(title = stringResource(Res.string.settings_reader_group_layout)) {
            SegmentedOptionGroup(
                label = stringResource(Res.string.settings_reader_direction_label),
                options = ReaderMode.entries,
                selected = prefs.defaultReaderMode,
                onSelected = onReaderModeSelected,
                labelProvider = { mode ->
                    when (mode) {
                        ReaderMode.LTR -> stringResource(Res.string.settings_reader_direction_ltr)
                        ReaderMode.RTL -> stringResource(Res.string.settings_reader_direction_rtl)
                        ReaderMode.VERTICAL -> stringResource(Res.string.settings_reader_direction_vertical)
                    }
                },
            )

            SegmentedOptionGroup(
                label = stringResource(Res.string.settings_reader_fit_mode_label),
                options = FitMode.entries,
                selected = prefs.defaultFitMode,
                onSelected = onFitModeSelected,
                labelProvider = { fitMode ->
                    when (fitMode) {
                        FitMode.SCREEN -> stringResource(Res.string.settings_reader_fit_screen)
                        FitMode.WIDTH -> stringResource(Res.string.settings_reader_fit_width)
                        FitMode.HEIGHT -> stringResource(Res.string.settings_reader_fit_height)
                    }
                },
            )

            SegmentedOptionGroup(
                label = stringResource(Res.string.settings_reader_double_page_label),
                options = DoublePageMode.entries,
                selected = prefs.defaultDoublePageMode,
                onSelected = onDoublePageModeSelected,
                labelProvider = { doublePageMode ->
                    when (doublePageMode) {
                        DoublePageMode.AUTO -> stringResource(Res.string.settings_reader_double_page_auto)
                        DoublePageMode.ALWAYS -> stringResource(Res.string.settings_reader_double_page_always)
                        DoublePageMode.OFF -> stringResource(Res.string.settings_reader_double_page_off)
                    }
                },
            )

            SwitchSettingRow(
                title = stringResource(Res.string.settings_reader_cover_offset_title),
                subtitle = stringResource(Res.string.settings_reader_cover_offset_subtitle),
                checked = prefs.coverOffsetEnabled,
                onCheckedChange = onCoverOffsetChanged,
            )

            SegmentedOptionGroup(
                label = stringResource(Res.string.settings_reader_guided_view_label),
                options = GuidedViewMode.entries,
                selected = prefs.defaultGuidedViewMode,
                onSelected = onGuidedViewModeSelected,
                labelProvider = { mode ->
                    when (mode) {
                        GuidedViewMode.OFF -> stringResource(Res.string.settings_reader_guided_view_off)
                        GuidedViewMode.PANEL -> stringResource(Res.string.settings_reader_guided_view_panel)
                    }
                },
            )

            SwitchSettingRow(
                title = stringResource(Res.string.settings_reader_guided_spotlight_title),
                subtitle = stringResource(Res.string.settings_reader_guided_spotlight_subtitle),
                checked = prefs.guidedSpotlight,
                onCheckedChange = onGuidedSpotlightChanged,
            )
        }

        SettingsGroupCard(title = stringResource(Res.string.settings_reader_group_display)) {
            SegmentedOptionGroup(
                label = stringResource(Res.string.settings_reader_background_label),
                options = ReaderBackground.entries,
                selected = prefs.readerBackground,
                onSelected = onReaderBackgroundSelected,
                labelProvider = { bg ->
                    when (bg) {
                        ReaderBackground.PURE_BLACK -> stringResource(Res.string.settings_reader_background_pure_black)
                        ReaderBackground.DARK_BG -> stringResource(Res.string.settings_reader_background_dark_bg)
                    }
                },
            )

            ChipOptionGroup(
                label = stringResource(Res.string.settings_reader_screen_timeout_label),
                options = ReaderScreenTimeout.entries,
                selected = prefs.readerScreenTimeout,
                onSelected = onReaderScreenTimeoutSelected,
                labelProvider = { option ->
                    when (option) {
                        ReaderScreenTimeout.SYSTEM_DEFAULT -> stringResource(Res.string.settings_reader_screen_timeout_system)
                        ReaderScreenTimeout.TWO_MINUTES -> stringResource(Res.string.settings_reader_screen_timeout_2m)
                        ReaderScreenTimeout.FIVE_MINUTES -> stringResource(Res.string.settings_reader_screen_timeout_5m)
                        ReaderScreenTimeout.TEN_MINUTES -> stringResource(Res.string.settings_reader_screen_timeout_10m)
                        ReaderScreenTimeout.NEVER -> stringResource(Res.string.settings_reader_screen_timeout_never)
                    }
                },
            )

            SwitchSettingRow(
                title = stringResource(Res.string.settings_reader_page_counter_title),
                subtitle = stringResource(Res.string.settings_reader_page_counter_subtitle),
                checked = prefs.showPageCounterWhenHudHidden,
                onCheckedChange = onShowPageCounterChanged,
            )

            SwitchSettingRow(
                title = stringResource(Res.string.settings_reader_auto_crop),
                subtitle = stringResource(Res.string.settings_reader_auto_crop_desc),
                checked = prefs.autoCropMargins,
                onCheckedChange = onAutoCropMarginsChanged,
            )

            SwitchSettingRow(
                title = stringResource(Res.string.settings_reader_custom_brightness),
                subtitle = stringResource(Res.string.settings_reader_custom_brightness_desc),
                checked = prefs.customBrightnessEnabled,
                onCheckedChange = onCustomBrightnessEnabledChanged,
            )

            if (prefs.customBrightnessEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(Res.string.settings_reader_custom_brightness),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${(prefs.customBrightness * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    ValueSlider(
                        value = prefs.customBrightness,
                        onValueChange = onCustomBrightnessChanged,
                        valueRange = -0.75f..1.0f,
                    )
                }
            }

            ChipOptionGroup(
                label = stringResource(Res.string.settings_reader_color_filter),
                options = ReaderColorFilter.entries,
                selected = prefs.readerColorFilter,
                onSelected = onReaderColorFilterSelected,
                labelProvider = { filter ->
                    when (filter) {
                        ReaderColorFilter.NONE -> stringResource(Res.string.settings_reader_color_filter_none)
                        ReaderColorFilter.GRAYSCALE -> stringResource(Res.string.settings_reader_color_filter_grayscale)
                        ReaderColorFilter.E_INK_HIGH_CONTRAST -> stringResource(Res.string.settings_reader_color_filter_eink)
                        ReaderColorFilter.INVERT -> stringResource(Res.string.settings_reader_color_filter_invert)
                        ReaderColorFilter.SEPIA -> stringResource(Res.string.settings_reader_color_filter_sepia)
                    }
                },
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(Res.string.settings_reader_contrast),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${(prefs.readerContrast * 100f).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                ValueSlider(
                    value = prefs.readerContrast,
                    onValueChange = onReaderContrastChanged,
                    valueRange = 0.5f..2.0f,
                )
            }
        }

        SettingsGroupCard(title = stringResource(Res.string.settings_reader_group_controls)) {
            ChipOptionGroup(
                label = stringResource(Res.string.settings_reader_tap_zones),
                options = TapZoneLayout.entries,
                selected = prefs.tapZoneLayout,
                onSelected = onTapZoneLayoutSelected,
                labelProvider = { layout ->
                    when (layout) {
                        TapZoneLayout.DEFAULT -> stringResource(Res.string.settings_reader_tap_zone_default)
                        TapZoneLayout.L_SHAPED -> stringResource(Res.string.settings_reader_tap_zone_l_shaped)
                        TapZoneLayout.KINDLE -> stringResource(Res.string.settings_reader_tap_zone_kindle)
                        TapZoneLayout.EDGE -> stringResource(Res.string.settings_reader_tap_zone_edge)
                        TapZoneLayout.DISABLED -> stringResource(Res.string.settings_reader_tap_zone_disabled)
                    }
                },
            )

            SwitchSettingRow(
                title = stringResource(Res.string.settings_reader_invert_tap_zones),
                subtitle = stringResource(Res.string.settings_reader_invert_tap_zones_desc),
                checked = prefs.invertTapZones,
                onCheckedChange = onInvertTapZonesChanged,
            )

            SwitchSettingRow(
                title = stringResource(Res.string.settings_reader_volume_keys_title),
                subtitle = stringResource(Res.string.settings_reader_volume_keys_subtitle),
                checked = prefs.volumeKeysEnabled,
                onCheckedChange = onVolumeKeysChanged,
            )
        }
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    content: @Composable () -> Unit,
) {
    SettingsCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            content()
        }
    }
}

@Composable
private fun OfflineStorageCard(
    uiState: SettingsUiState,
    onPrefetchScopeSelected: (PrefetchScope) -> Unit,
    onPrefetchWifiOnlyChanged: (Boolean) -> Unit,
    onDownloadsWifiOnlyChanged: (Boolean) -> Unit,
    onPrefetchCacheLimitSelected: (Int) -> Unit,
    onClearPrefetchCache: () -> Unit,
) {
    val prefs = uiState.preferences
    val stats = uiState.storageStats

    SettingsCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ChipOptionGroup(
                label = stringResource(Res.string.settings_prefetch_scope_label),
                options = PrefetchScope.entries,
                selected = prefs.prefetchScope,
                onSelected = onPrefetchScopeSelected,
                labelProvider = { scope ->
                    when (scope) {
                        PrefetchScope.ACTIVE_CHAPTER -> stringResource(Res.string.settings_prefetch_scope_active_chapter)
                        PrefetchScope.NEXT_CHAPTER -> stringResource(Res.string.settings_prefetch_scope_next_chapter)
                        PrefetchScope.CURRENT_VOLUME -> stringResource(Res.string.settings_prefetch_scope_current_volume)
                    }
                },
            )

            SwitchSettingRow(
                title = stringResource(Res.string.settings_prefetch_wifi_only_title),
                subtitle = stringResource(Res.string.settings_prefetch_wifi_only_subtitle),
                checked = prefs.prefetchWifiOnly,
                onCheckedChange = onPrefetchWifiOnlyChanged,
            )

            SwitchSettingRow(
                title = stringResource(Res.string.settings_downloads_wifi_only_title),
                subtitle = stringResource(Res.string.settings_downloads_wifi_only_subtitle),
                checked = prefs.downloadsWifiOnly,
                onCheckedChange = onDownloadsWifiOnlyChanged,
            )

            SegmentedOptionGroup(
                label = stringResource(Res.string.settings_prefetch_limit_label),
                options = SettingsViewModel.PREFETCH_CACHE_LIMIT_OPTIONS_MB,
                selected = prefs.prefetchCacheLimitMb,
                onSelected = onPrefetchCacheLimitSelected,
                labelProvider = { limitMb ->
                    stringResource(Res.string.settings_prefetch_limit_option, limitMb)
                },
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Storage,
                        contentDescription = stringResource(Res.string.settings_cd_storage_icon),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(
                            Res.string.settings_prefetch_cache_usage,
                            formatBytes(stats.prefetchBytes),
                            stats.prefetchCacheLimitMb,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                OutlinedButton(
                    onClick = onClearPrefetchCache,
                    enabled = !uiState.isClearingCache,
                ) {
                    if (uiState.isClearingCache) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = stringResource(Res.string.settings_action_clearing_cache))
                    } else {
                        Text(text = stringResource(Res.string.settings_action_clear_prefetch_cache))
                    }
                }
            }
        }
    }
}

@Composable
private fun PinnedChapterRowCard(
    item: PinnedChapterSummary,
    onRemove: () -> Unit,
    onCancel: () -> Unit,
) {
    val isInProgress = item.status == DownloadStatus.QUEUED || item.status == DownloadStatus.DOWNLOADING
    val sizeText = formatBytes(item.totalBytes)

    SettingsCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    if (item.seriesName.isNotBlank()) {
                        Text(
                            text = item.seriesName,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = item.chapterTitle,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = pluralStringResource(
            resource = Res.plurals.settings_pinned_pages_progress,
                                quantity = item.totalPages,
                                item.downloadedPages,
                                item.totalPages,
                                sizeText,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        StatusBadge(
                            text = stringResource(downloadStatusStringRes(item.status)),
                            containerColor = when (item.status) {
                                DownloadStatus.FAILED -> MaterialTheme.colorScheme.error.copy(alpha = 0.18f)
                                DownloadStatus.DOWNLOADED -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            },
                            contentColor = when (item.status) {
                                DownloadStatus.FAILED -> MaterialTheme.colorScheme.error
                                DownloadStatus.DOWNLOADED -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }

                if (isInProgress) {
                    IconButton(onClick = onCancel) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(Res.string.settings_cd_cancel_download),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                } else {
                    IconButton(onClick = onRemove) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = stringResource(Res.string.settings_cd_remove_download),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            if (isInProgress && item.totalPages > 0) {
                LinearProgressIndicator(
                    progress = {
                        (item.downloadedPages.toFloat() / item.totalPages.toFloat()).coerceIn(0f, 1f)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun <T> SegmentedOptionGroup(
    label: String,
    options: List<T>,
    selected: T,
    onSelected: (T) -> Unit,
    labelProvider: @Composable (T) -> String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = option == selected,
                    onClick = { onSelected(option) },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = options.size,
                    ),
                    // No checkmark: it squeezes labels like "512 MB" on phones; the selected fill shows the choice.
                    icon = {},
                ) {
                    Text(
                        text = labelProvider(option),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Single-choice chips laid out as an even grid: every cell has the same width (sized to the
 * widest label) and rows are balanced, so wrapping never leaves a stray chip on its own row.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChipOptionGroup(
    label: String,
    options: List<T>,
    selected: T,
    onSelected: (T) -> Unit,
    labelProvider: @Composable (T) -> String,
) {
    val labels = options.map { labelProvider(it) }
    val labelStyle = MaterialTheme.typography.labelLarge
    val textMeasurer = rememberTextMeasurer()
    val widestLabelPx = remember(labels, labelStyle) {
        labels.maxOfOrNull { textMeasurer.measure(it, labelStyle).size.width } ?: 0
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val density = LocalDensity.current
            val spacing = 8.dp
            val spacingPx = with(density) { spacing.roundToPx() }
            val minCellPx = widestLabelPx + with(density) { ChipCellHorizontalPadding.roundToPx() }
            val availablePx = constraints.maxWidth
            val maxColumns = ((availablePx + spacingPx) / (minCellPx + spacingPx)).coerceIn(1, options.size.coerceAtLeast(1))
            val rows = (options.size + maxColumns - 1) / maxColumns
            val columns = (options.size + rows - 1) / rows.coerceAtLeast(1)
            val cellWidth = with(density) { ((availablePx - spacingPx * (columns - 1)) / columns).toDp() }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing),
                // Chips already reserve a 48dp touch target around their 32dp body, which leaves a visual row gap.
                maxItemsInEachRow = columns,
            ) {
                options.forEachIndexed { index, option ->
                    FilterChip(
                        selected = option == selected,
                        onClick = { onSelected(option) },
                        label = {
                            Text(
                                text = labels[index],
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                        modifier = Modifier.width(cellWidth),
                    )
                }
            }
        }
    }
}

/** FilterChip's 16dp label padding on each side, plus slack so labels never ellipsize. */
private val ChipCellHorizontalPadding = 40.dp

/**
 * Value-driven wrapper over the state-based Material 3 [Slider], which replaces the deprecated
 * `Slider(value, onValueChange, ...)` overload. [value] stays the source of truth.
 */
@Composable
private fun ValueSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
) {
    val state = remember(valueRange) { SliderState(value = value, trackRange = valueRange) }
    // With an onValueChange callback the state no longer updates itself, so mirror the caller's value.
    SideEffect {
        if (state.value != value) state.value = value
    }
    Slider(
        state = state,
        onValueChange = { next ->
            state.value = next
            onValueChange(next)
        },
    )
}

@Composable
private fun SwitchSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.semantics { contentDescription = title },
        )
    }
}

@Composable
private fun statusMessageText(statusMessage: SettingsStatusMessage): String = when (statusMessage) {
    is SettingsStatusMessage.SyncSuccess -> pluralStringResource(
            resource = Res.plurals.settings_msg_sync_success_count,
        quantity = statusMessage.flushedCount,
        statusMessage.flushedCount,
    )
    SettingsStatusMessage.SyncUpToDate -> stringResource(Res.string.settings_msg_sync_up_to_date)
    SettingsStatusMessage.SyncFailed -> stringResource(Res.string.settings_msg_sync_failed)
    SettingsStatusMessage.PrefetchCacheCleared -> stringResource(Res.string.settings_msg_cache_cleared)
    SettingsStatusMessage.PinnedDownloadRemoved -> stringResource(Res.string.settings_msg_pinned_removed)
    SettingsStatusMessage.DownloadCancelled -> stringResource(Res.string.settings_msg_download_cancelled)
    SettingsStatusMessage.Disconnected -> stringResource(Res.string.settings_msg_disconnected)
    is SettingsStatusMessage.DictionaryInstalled -> stringResource(
        Res.string.settings_dict_msg_installed,
        statusMessage.name,
    )
    is SettingsStatusMessage.DictionaryInstallFailed -> stringResource(
        Res.string.settings_dict_msg_failed,
        statusMessage.reason,
    )
    SettingsStatusMessage.DictionaryRemoved -> stringResource(Res.string.settings_dict_msg_removed)
}

private fun downloadStatusStringRes(status: DownloadStatus): StringResource = when (status) {
    DownloadStatus.NOT_DOWNLOADED -> Res.string.settings_download_status_not_downloaded
    DownloadStatus.QUEUED -> Res.string.settings_download_status_queued
    DownloadStatus.DOWNLOADING -> Res.string.settings_download_status_downloading
    DownloadStatus.DOWNLOADED -> Res.string.settings_download_status_downloaded
    DownloadStatus.FAILED -> Res.string.settings_download_status_failed
}

@Composable
private fun formatBytes(bytes: Long): String {
    val safeBytes = bytes.coerceAtLeast(0L)
    return when {
        safeBytes < 1024L -> stringResource(Res.string.settings_size_bytes, safeBytes)
        safeBytes < 1024L * 1024L -> stringResource(
            Res.string.settings_size_kb,
            formatDecimal(safeBytes / 1024.0, decimals = 1),
        )
        safeBytes < 1024L * 1024L * 1024L -> stringResource(
            Res.string.settings_size_mb,
            formatDecimal(safeBytes / (1024.0 * 1024.0), decimals = 1),
        )
        else -> stringResource(
            Res.string.settings_size_gb,
            formatDecimal(safeBytes / (1024.0 * 1024.0 * 1024.0), decimals = 2),
        )
    }
}

private fun formatDecimal(value: Double, decimals: Int): String {
    var factor = 1L
    repeat(decimals) { factor *= 10L }
    val scaled = kotlin.math.round(value * factor).toLong()
    val whole = scaled / factor
    val frac = (scaled % factor).toString().padStart(decimals, '0')
    return "$whole.$frac"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsOpdsCatalogDialog(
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
        kosyncUrlOverride: String?,
    ) -> Unit,
) {
    var name by remember(editing?.id) { mutableStateOf(editing?.name.orEmpty()) }
    var url by remember(editing?.id) { mutableStateOf(editing?.catalogUrl.orEmpty()) }
    var username by remember(editing?.id) { mutableStateOf(editing?.username.orEmpty()) }
    val passwordState = remember(editing?.id) { TextFieldState() }
    var serverType by remember(editing?.id) { mutableStateOf(editing?.serverType ?: OpdsServerType.GENERIC) }
    var kosyncEnabled by remember(editing?.id) { mutableStateOf(editing?.kosyncEnabled ?: false) }
    var kosyncUrlOverride by remember(editing?.id) { mutableStateOf(editing?.kosyncUrlOverride.orEmpty()) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = {
            Text(
                stringResource(
                    if (editing != null) Res.string.settings_edit_server_title else Res.string.settings_opds_add_title,
                ),
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(Res.string.settings_opds_server_type_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OpdsServerType.entries.forEach { option ->
                        val label = when (option) {
                            OpdsServerType.GENERIC -> stringResource(Res.string.settings_badge_generic_opds)
                            OpdsServerType.CALIBRE_WEB_AUTOMATED -> stringResource(Res.string.settings_badge_calibre_web)
                            OpdsServerType.KAVITA -> stringResource(Res.string.settings_badge_kavita_opds)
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
                    label = { Text(stringResource(Res.string.settings_opds_catalog_url_label)) },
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
                    label = { Text(stringResource(Res.string.settings_opds_name_label)) },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(Res.string.settings_opds_username_label)) },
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
                                    Res.string.settings_opds_password_keep_label
                                } else {
                                    Res.string.settings_opds_password_label
                                },
                            ),
                        )
                    },
                    textObfuscationMode = TextObfuscationMode.Hidden,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (serverType != OpdsServerType.GENERIC) {
                    SwitchSettingRow(
                        title = stringResource(Res.string.settings_kosync_toggle_title),
                        subtitle = when (serverType) {
                            OpdsServerType.CALIBRE_WEB_AUTOMATED ->
                                stringResource(Res.string.settings_opds_kosync_cwa_subtitle)
                            OpdsServerType.KAVITA ->
                                stringResource(Res.string.settings_opds_kosync_kavita_subtitle)
                            OpdsServerType.GENERIC -> ""
                        },
                        checked = kosyncEnabled,
                        onCheckedChange = { kosyncEnabled = it },
                    )
                    if (kosyncEnabled) {
                        OutlinedTextField(
                            value = kosyncUrlOverride,
                            onValueChange = { kosyncUrlOverride = it },
                            label = { Text(stringResource(Res.string.settings_opds_kosync_override_label)) },
                            placeholder = {
                                Text(
                                    when (serverType) {
                                        OpdsServerType.CALIBRE_WEB_AUTOMATED -> stringResource(Res.string.settings_opds_kosync_auto_cwa)
                                        OpdsServerType.KAVITA -> stringResource(Res.string.settings_opds_kosync_auto_kavita)
                                        OpdsServerType.GENERIC -> ""
                                    },
                                )
                            },
                            singleLine = true,
                            enabled = !isSaving,
                            modifier = Modifier.fillMaxWidth(),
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
                onClick = {
                    onSave(
                        name,
                        url,
                        username,
                        passwordState.text.toString(),
                        serverType,
                        kosyncEnabled,
                        kosyncUrlOverride.trim().ifBlank { null },
                    )
                },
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
                Text(stringResource(Res.string.settings_action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text(stringResource(Res.string.settings_action_cancel))
            }
        },
    )
}
