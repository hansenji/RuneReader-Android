package dev.vikingsen.runereader.feature.settings.impl

import dev.vikingsen.runereader.feature.settings.impl.resources.*

import org.jetbrains.compose.resources.StringResource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.FitMode
import dev.vikingsen.runereader.core.model.KosyncConfig
import dev.vikingsen.runereader.core.model.KosyncDocumentMatchMode
import dev.vikingsen.runereader.core.model.KosyncServerType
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

    LaunchedEffect(viewModel) {
        viewModel.navigationEvents.collect { event ->
            when (event) {
                is SettingsNavigationEvent.OpenLogin -> onOpenLogin(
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
        onConnectServerClick = viewModel::onConnectServerClick,
        onRequestDisconnect = viewModel::onRequestDisconnect,
        onDismissDisconnectDialog = viewModel::onDismissDisconnectDialog,
        onConfirmDisconnect = viewModel::onConfirmDisconnect,
        onReaderModeSelected = viewModel::onReaderModeSelected,
        onFitModeSelected = viewModel::onFitModeSelected,
        onDoublePageModeSelected = viewModel::onDoublePageModeSelected,
        onCoverOffsetChanged = viewModel::onCoverOffsetChanged,
        onVolumeKeysChanged = viewModel::onVolumeKeysChanged,
        onReaderBackgroundSelected = viewModel::onReaderBackgroundSelected,
        onReaderScreenTimeoutSelected = viewModel::onReaderScreenTimeoutSelected,
        onShowPageCounterChanged = viewModel::onShowPageCounterChanged,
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
        onToggleKosyncEnabled = viewModel::onToggleKosyncEnabled,
        onOpenKosyncDialog = viewModel::onOpenKosyncDialog,
        onDismissKosyncDialog = viewModel::onDismissKosyncDialog,
        onTestKosyncConnection = viewModel::onTestKosyncConnection,
        onRegisterKosyncAccount = viewModel::onRegisterKosyncAccount,
        onSaveKosyncConfig = viewModel::onSaveKosyncConfig,
        onClearKosyncConfig = viewModel::onClearKosyncConfig,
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
    onOpenAddOpdsCatalog: (OpdsCatalogProfile?) -> Unit = {},
    onDismissOpdsCatalogDialog: () -> Unit = {},
    onSaveOpdsCatalog: (
        name: String,
        url: String,
        username: String,
        password: String,
        serverType: OpdsServerType,
        kosyncEnabled: Boolean,
    ) -> Unit = { _, _, _, _, _, _ -> },
    onRequestRemoveOpdsCatalog: (OpdsCatalogProfile) -> Unit = {},
    onDismissRemoveOpdsCatalogDialog: () -> Unit = {},
    onConfirmRemoveOpdsCatalog: () -> Unit = {},
    onToggleKosyncEnabled: (Boolean) -> Unit = {},
    onOpenKosyncDialog: () -> Unit = {},
    onDismissKosyncDialog: () -> Unit = {},
    onTestKosyncConnection: (
        serverType: KosyncServerType,
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String,
        matchMode: KosyncDocumentMatchMode,
    ) -> Unit = { _, _, _, _, _, _ -> },
    onRegisterKosyncAccount: (
        serverType: KosyncServerType,
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String,
        matchMode: KosyncDocumentMatchMode,
    ) -> Unit = { _, _, _, _, _, _ -> },
    onSaveKosyncConfig: (
        serverType: KosyncServerType,
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String,
        matchMode: KosyncDocumentMatchMode,
    ) -> Unit = { _, _, _, _, _, _ -> },
    onClearKosyncConfig: () -> Unit = {},
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val statusMessageText = uiState.statusMessage?.let { statusMessageText(it) }

    LaunchedEffect(uiState.statusMessage, statusMessageText) {
        val text = statusMessageText ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(text)
        onStatusMessageConsumed()
    }

    uiState.renameTargetProfile?.let { profile ->
        var draftName by remember(profile.id) { mutableStateOf(profile.name) }
        AlertDialog(
            onDismissRequest = onDismissRenameDialog,
            title = { Text(text = "Rename Server") },
            text = {
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    singleLine = true,
                    label = { Text("Server Name") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = { onConfirmRenameServer(profile.id, draftName) },
                    enabled = draftName.trim().isNotEmpty(),
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissRenameDialog) {
                    Text(text = stringResource(Res.string.settings_disconnect_dialog_cancel))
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

    if (uiState.showKosyncDialog) {
        SettingsKosyncDialog(
            initialConfig = uiState.preferences.kosyncConfig,
            hasStoredPassword = uiState.kosyncHasStoredPassword,
            isTesting = uiState.isTestingKosync,
            isSaving = uiState.isSavingKosync,
            errorMessage = uiState.kosyncDialogError,
            infoMessage = uiState.kosyncDialogInfo,
            onDismiss = onDismissKosyncDialog,
            onTest = onTestKosyncConnection,
            onRegister = onRegisterKosyncAccount,
            onSave = onSaveKosyncConfig,
        )
    }

    uiState.removeTargetOpdsCatalog?.let { target ->
        AlertDialog(
            onDismissRequest = onDismissRemoveOpdsCatalogDialog,
            title = { Text("Remove ${target.name}?") },
            text = {
                Text("This removes the OPDS catalog and its saved credentials. Books you already downloaded remain in your Local Library.")
            },
            confirmButton = {
                Button(
                    onClick = onConfirmRemoveOpdsCatalog,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissRemoveOpdsCatalogDialog) {
                    Text("Cancel")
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
                        "Remove $targetName?"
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
                item(key = "section_account") {
                    SectionHeader(title = stringResource(Res.string.settings_section_account))
                    Spacer(modifier = Modifier.height(8.dp))
                    AccountServerCard(
                        authState = uiState.authState,
                        isSyncing = uiState.isSyncing,
                        onSyncProgressNow = onSyncProgressNow,
                        onReauthenticateClick = onReauthenticateClick,
                        onAddServerClick = onAddServerClick,
                        onSelectActiveServer = onSelectActiveServer,
                        onRequestRenameServer = onRequestRenameServer,
                        onConnectServerClick = onConnectServerClick,
                        onRequestDisconnect = onRequestDisconnect,
                    )
                }

                item(key = "section_opds") {
                    SectionHeader(title = "OPDS Catalogs")
                    Spacer(modifier = Modifier.height(8.dp))
                    OpdsCatalogsCard(
                        catalogs = uiState.preferences.opdsCatalogs,
                        onAddCatalog = { onOpenAddOpdsCatalog(null) },
                        onEditCatalog = { onOpenAddOpdsCatalog(it) },
                        onRemoveCatalog = onRequestRemoveOpdsCatalog,
                    )
                }

                item(key = "section_kosync") {
                    SectionHeader(title = stringResource(Res.string.settings_section_kosync))
                    Spacer(modifier = Modifier.height(8.dp))
                    KosyncCard(
                        config = uiState.preferences.kosyncConfig,
                        onToggleEnabled = onToggleKosyncEnabled,
                        onConfigureClick = onOpenKosyncDialog,
                        onClearClick = onClearKosyncConfig,
                    )
                }

                item(key = "section_reader_defaults") {
                    SectionHeader(title = stringResource(Res.string.settings_section_reader_defaults))
                    Spacer(modifier = Modifier.height(8.dp))
                    ReaderDefaultsCard(
                        uiState = uiState,
                        onReaderModeSelected = onReaderModeSelected,
                        onFitModeSelected = onFitModeSelected,
                        onDoublePageModeSelected = onDoublePageModeSelected,
                        onCoverOffsetChanged = onCoverOffsetChanged,
                        onVolumeKeysChanged = onVolumeKeysChanged,
                        onReaderBackgroundSelected = onReaderBackgroundSelected,
                        onReaderScreenTimeoutSelected = onReaderScreenTimeoutSelected,
                        onShowPageCounterChanged = onShowPageCounterChanged,
                    )
                }

                item(key = "section_offline_storage") {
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

                item(key = "section_pinned_downloads_header") {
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

                if (uiState.pinnedChapters.isEmpty()) {
                    item(key = "pinned_empty") {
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
                            item(key = "pinned_group_$serverId") {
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
    isSyncing: Boolean,
    onSyncProgressNow: () -> Unit,
    onReauthenticateClick: (serverId: String?) -> Unit,
    onAddServerClick: () -> Unit,
    onSelectActiveServer: (String) -> Unit,
    onRequestRenameServer: (ServerProfile) -> Unit,
    onConnectServerClick: () -> Unit,
    onRequestDisconnect: (serverId: String?) -> Unit,
) {
    SettingsCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (authState) {
                AuthState.Loading -> {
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
                }

                is AuthState.Authenticated -> {
                    authState.profiles.forEachIndexed { index, profile ->
                        if (index > 0) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                        }
                        val isExpired = authState.isExpired(profile.id)
                        val isActive = authState.activeServerId == profile.id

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
                                }
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            StatusBadge(
                                text = when {
                                    isExpired -> stringResource(Res.string.settings_account_session_expired)
                                    authState.profiles.size > 1 && isActive -> "Active"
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
                                if (authState.profiles.size > 1 && !isActive) {
                                    OutlinedButton(onClick = { onSelectActiveServer(profile.id) }) {
                                        Text(text = "Set Active")
                                    }
                                }
                                OutlinedButton(onClick = { onReauthenticateClick(profile.id) }) {
                                    Text(text = stringResource(Res.string.settings_action_reauthenticate))
                                }
                            }

                            OutlinedButton(onClick = { onRequestRenameServer(profile) }) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(text = "Rename")
                            }

                            OutlinedButton(
                                onClick = { onRequestDisconnect(profile.id) },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error,
                                ),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                            ) {
                                Text(text = stringResource(Res.string.settings_action_disconnect))
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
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

                        OutlinedButton(onClick = onAddServerClick) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "Add Server")
                        }
                    }
                }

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

                AuthState.Unauthenticated -> {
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReaderDefaultsCard(
    uiState: SettingsUiState,
    onReaderModeSelected: (ReaderMode) -> Unit,
    onFitModeSelected: (FitMode) -> Unit,
    onDoublePageModeSelected: (DoublePageMode) -> Unit,
    onCoverOffsetChanged: (Boolean) -> Unit,
    onVolumeKeysChanged: (Boolean) -> Unit,
    onReaderBackgroundSelected: (ReaderBackground) -> Unit,
    onReaderScreenTimeoutSelected: (ReaderScreenTimeout) -> Unit,
    onShowPageCounterChanged: (Boolean) -> Unit,
) {
    val prefs = uiState.preferences
    SettingsCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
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

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(Res.string.settings_reader_screen_timeout_label),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ReaderScreenTimeout.entries.forEach { option ->
                        val label = when (option) {
                            ReaderScreenTimeout.SYSTEM_DEFAULT -> stringResource(Res.string.settings_reader_screen_timeout_system)
                            ReaderScreenTimeout.TWO_MINUTES -> stringResource(Res.string.settings_reader_screen_timeout_2m)
                            ReaderScreenTimeout.FIVE_MINUTES -> stringResource(Res.string.settings_reader_screen_timeout_5m)
                            ReaderScreenTimeout.TEN_MINUTES -> stringResource(Res.string.settings_reader_screen_timeout_10m)
                            ReaderScreenTimeout.NEVER -> stringResource(Res.string.settings_reader_screen_timeout_never)
                        }
                        FilterChip(
                            selected = prefs.readerScreenTimeout == option,
                            onClick = { onReaderScreenTimeoutSelected(option) },
                            label = { Text(text = label) },
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            SwitchSettingRow(
                title = stringResource(Res.string.settings_reader_cover_offset_title),
                subtitle = stringResource(Res.string.settings_reader_cover_offset_subtitle),
                checked = prefs.coverOffsetEnabled,
                onCheckedChange = onCoverOffsetChanged,
            )

            SwitchSettingRow(
                title = stringResource(Res.string.settings_reader_volume_keys_title),
                subtitle = stringResource(Res.string.settings_reader_volume_keys_subtitle),
                checked = prefs.volumeKeysEnabled,
                onCheckedChange = onVolumeKeysChanged,
            )

            SwitchSettingRow(
                title = stringResource(Res.string.settings_reader_page_counter_title),
                subtitle = stringResource(Res.string.settings_reader_page_counter_subtitle),
                checked = prefs.showPageCounterWhenHudHidden,
                onCheckedChange = onShowPageCounterChanged,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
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
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(Res.string.settings_prefetch_scope_label),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PrefetchScope.entries.forEach { scope ->
                        val label = when (scope) {
                            PrefetchScope.ACTIVE_CHAPTER -> stringResource(Res.string.settings_prefetch_scope_active_chapter)
                            PrefetchScope.NEXT_CHAPTER -> stringResource(Res.string.settings_prefetch_scope_next_chapter)
                            PrefetchScope.CURRENT_VOLUME -> stringResource(Res.string.settings_prefetch_scope_current_volume)
                        }
                        FilterChip(
                            selected = prefs.prefetchScope == scope,
                            onClick = { onPrefetchScopeSelected(scope) },
                            label = { Text(text = label) },
                        )
                    }
                }
            }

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
    SettingsStatusMessage.KosyncSaved -> stringResource(Res.string.settings_msg_kosync_saved)
    SettingsStatusMessage.KosyncCleared -> stringResource(Res.string.settings_msg_kosync_cleared)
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

@Composable
private fun OpdsCatalogsCard(
    catalogs: List<OpdsCatalogProfile>,
    onAddCatalog: () -> Unit,
    onEditCatalog: (OpdsCatalogProfile) -> Unit,
    onRemoveCatalog: (OpdsCatalogProfile) -> Unit,
) {
    SettingsCard {
        Column(modifier = Modifier.padding(16.dp)) {
            if (catalogs.isEmpty()) {
                Text(
                    text = "No OPDS catalogs configured yet. Add an OPDS 1.2 or 2.0 catalog to browse and download books.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(12.dp))
            } else {
                catalogs.forEachIndexed { index, catalog ->
                    if (index > 0) {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = catalog.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = catalog.catalogUrl,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val badgeParts = buildList {
                                when (catalog.serverType) {
                                    OpdsServerType.CALIBRE_WEB_AUTOMATED -> add("Calibre-Web-Automated")
                                    OpdsServerType.KAVITA -> add("Kavita")
                                    OpdsServerType.GENERIC -> Unit
                                }
                                if (catalog.kosyncEnabled && catalog.resolvedKosyncUrl() != null) {
                                    add("KOSync")
                                }
                                if (!catalog.username.isNullOrBlank()) {
                                    add("Basic Auth (${catalog.username})")
                                }
                            }
                            if (badgeParts.isNotEmpty()) {
                                Text(
                                    text = badgeParts.joinToString(" • "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        IconButton(onClick = { onEditCatalog(catalog) }) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = "Edit ${catalog.name}",
                            )
                        }
                        IconButton(onClick = { onRemoveCatalog(catalog) }) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Remove ${catalog.name}",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            OutlinedButton(
                onClick = onAddCatalog,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add OPDS Catalog")
            }
        }
    }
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
    ) -> Unit,
) {
    var name by remember(editing?.id) { mutableStateOf(editing?.name.orEmpty()) }
    var url by remember(editing?.id) { mutableStateOf(editing?.catalogUrl.orEmpty()) }
    var username by remember(editing?.id) { mutableStateOf(editing?.username.orEmpty()) }
    var password by remember(editing?.id) { mutableStateOf("") }
    var serverType by remember(editing?.id) { mutableStateOf(editing?.serverType ?: OpdsServerType.GENERIC) }
    var kosyncEnabled by remember(editing?.id) { mutableStateOf(editing?.kosyncEnabled ?: false) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text(if (editing != null) "Edit OPDS Catalog" else "Add OPDS Catalog") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Server Type",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OpdsServerType.entries.forEach { option ->
                        val label = when (option) {
                            OpdsServerType.GENERIC -> "Generic OPDS"
                            OpdsServerType.CALIBRE_WEB_AUTOMATED -> "Calibre-Web-Automated"
                            OpdsServerType.KAVITA -> "Kavita"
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
                    label = { Text("Catalog URL") },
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
                    label = { Text("Name (optional)") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username (optional)") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = {
                        Text(
                            if (editing != null && editing.requiresAuth) {
                                "Password (leave blank to keep existing)"
                            } else {
                                "Password (optional)"
                            },
                        )
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (serverType != OpdsServerType.GENERIC) {
                    SwitchSettingRow(
                        title = "Sync progress via KOSync",
                        subtitle = when (serverType) {
                            OpdsServerType.CALIBRE_WEB_AUTOMATED ->
                                "Syncs books from this catalog to /kosync using your CWA credentials."
                            OpdsServerType.KAVITA ->
                                "Syncs books from this catalog to /api/koreader/<AuthKey>."
                            OpdsServerType.GENERIC -> ""
                        },
                        checked = kosyncEnabled,
                        onCheckedChange = { kosyncEnabled = it },
                    )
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
                onClick = { onSave(name, url, username, password, serverType, kosyncEnabled) },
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
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun KosyncCard(
    config: KosyncConfig,
    onToggleEnabled: (Boolean) -> Unit,
    onConfigureClick: () -> Unit,
    onClearClick: () -> Unit,
) {
    SettingsCard {
        Column(modifier = Modifier.padding(16.dp)) {
            if (!config.isConfigured) {
                Text(
                    text = stringResource(Res.string.settings_kosync_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onConfigureClick,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(Res.string.settings_kosync_configure))
                }
            } else {
                SwitchSettingRow(
                    title = stringResource(Res.string.settings_kosync_enable_title),
                    subtitle = stringResource(Res.string.settings_kosync_enable_subtitle),
                    checked = config.enabled,
                    onCheckedChange = onToggleEnabled,
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Text(
                    text = kosyncServerTypeLabel(config.serverType),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = config.serverUrl,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (config.username.isNotBlank()) {
                    Text(
                        text = "${config.username} • ${config.deviceName.ifBlank { "Rune Reader" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onConfigureClick,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(Res.string.settings_kosync_edit))
                    }
                    TextButton(onClick = onClearClick) {
                        Text(
                            text = stringResource(Res.string.settings_kosync_clear),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun kosyncServerTypeLabel(serverType: KosyncServerType): String = when (serverType) {
    KosyncServerType.STANDARD -> stringResource(Res.string.settings_kosync_server_type_standard)
    KosyncServerType.CALIBRE_WEB_AUTOMATED -> stringResource(Res.string.settings_kosync_server_type_cwa)
    KosyncServerType.KAVITA -> stringResource(Res.string.settings_kosync_server_type_kavita)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsKosyncDialog(
    initialConfig: KosyncConfig,
    hasStoredPassword: Boolean,
    isTesting: Boolean,
    isSaving: Boolean,
    errorMessage: String?,
    infoMessage: String?,
    onDismiss: () -> Unit,
    onTest: (
        serverType: KosyncServerType,
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String,
        matchMode: KosyncDocumentMatchMode,
    ) -> Unit,
    onRegister: (
        serverType: KosyncServerType,
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String,
        matchMode: KosyncDocumentMatchMode,
    ) -> Unit,
    onSave: (
        serverType: KosyncServerType,
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String,
        matchMode: KosyncDocumentMatchMode,
    ) -> Unit,
) {
    var serverType by remember(initialConfig) { mutableStateOf(initialConfig.serverType) }
    var serverUrl by remember(initialConfig) { mutableStateOf(initialConfig.serverUrl) }
    var username by remember(initialConfig) { mutableStateOf(initialConfig.username) }
    var password by remember(initialConfig) { mutableStateOf("") }
    var deviceName by remember(initialConfig) {
        mutableStateOf(initialConfig.deviceName.ifBlank { "Rune Reader" })
    }
    var matchMode by remember(initialConfig) { mutableStateOf(initialConfig.matchMode) }

    val busy = isTesting || isSaving
    val urlPlaceholder = when (serverType) {
        KosyncServerType.STANDARD -> "https://sync.koreader.rocks"
        KosyncServerType.CALIBRE_WEB_AUTOMATED -> "https://cwa.example.com/kosync"
        KosyncServerType.KAVITA -> "https://kavita.example.com/api/koreader/<AuthKey>"
    }
    val serverTypeHint = when (serverType) {
        KosyncServerType.STANDARD -> stringResource(Res.string.settings_kosync_server_type_standard_hint)
        KosyncServerType.CALIBRE_WEB_AUTOMATED -> stringResource(Res.string.settings_kosync_server_type_cwa_hint)
        KosyncServerType.KAVITA -> stringResource(Res.string.settings_kosync_server_type_kavita_hint)
    }
    val canSubmit = serverUrl.trim().isNotEmpty() &&
        (serverType == KosyncServerType.KAVITA || username.trim().isNotEmpty())

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(Res.string.settings_kosync_dialog_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(Res.string.settings_kosync_server_type_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    KosyncServerType.entries.forEach { option ->
                        FilterChip(
                            selected = serverType == option,
                            onClick = { serverType = option },
                            enabled = !busy,
                            label = { Text(kosyncServerTypeLabel(option)) },
                        )
                    }
                }
                Text(
                    text = serverTypeHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = { Text(stringResource(Res.string.settings_kosync_server_url_label)) },
                    placeholder = { Text(urlPlaceholder) },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = {
                        Text(
                            if (serverType == KosyncServerType.KAVITA) {
                                stringResource(Res.string.settings_kosync_username_optional_label)
                            } else {
                                stringResource(Res.string.settings_kosync_username_label)
                            },
                        )
                    },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = {
                        Text(
                            when {
                                hasStoredPassword -> stringResource(Res.string.settings_kosync_password_keep_label)
                                serverType == KosyncServerType.KAVITA ->
                                    stringResource(Res.string.settings_kosync_password_optional_label)
                                else -> stringResource(Res.string.settings_kosync_password_label)
                            },
                        )
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = deviceName,
                    onValueChange = { deviceName = it },
                    label = { Text(stringResource(Res.string.settings_kosync_device_name_label)) },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = stringResource(Res.string.settings_kosync_match_mode_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = matchMode == KosyncDocumentMatchMode.PARTIAL_MD5,
                        onClick = { matchMode = KosyncDocumentMatchMode.PARTIAL_MD5 },
                        enabled = !busy,
                        label = { Text(stringResource(Res.string.settings_kosync_match_partial_md5)) },
                    )
                    FilterChip(
                        selected = matchMode == KosyncDocumentMatchMode.FILENAME,
                        onClick = { matchMode = KosyncDocumentMatchMode.FILENAME },
                        enabled = !busy,
                        label = { Text(stringResource(Res.string.settings_kosync_match_filename)) },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            onTest(serverType, serverUrl, username, password, deviceName, matchMode)
                        },
                        enabled = canSubmit && !busy,
                        modifier = Modifier.weight(1f),
                    ) {
                        if (isTesting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(stringResource(Res.string.settings_kosync_test_connection))
                    }
                    if (serverType == KosyncServerType.STANDARD) {
                        OutlinedButton(
                            onClick = {
                                onRegister(serverType, serverUrl, username, password, deviceName, matchMode)
                            },
                            enabled = canSubmit && password.isNotEmpty() && !busy,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(Res.string.settings_kosync_register))
                        }
                    }
                }

                if (!infoMessage.isNullOrBlank()) {
                    Text(
                        text = infoMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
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
                    onSave(serverType, serverUrl, username, password, deviceName, matchMode)
                },
                enabled = canSubmit && !busy,
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(stringResource(Res.string.settings_kosync_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text(stringResource(Res.string.settings_kosync_cancel))
            }
        },
    )
}
