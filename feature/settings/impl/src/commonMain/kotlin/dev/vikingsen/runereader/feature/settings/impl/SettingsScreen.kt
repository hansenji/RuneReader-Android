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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.FitMode
import dev.vikingsen.runereader.core.model.PinnedChapterSummary
import dev.vikingsen.runereader.core.model.PrefetchScope
import dev.vikingsen.runereader.core.model.ReaderBackground
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.model.ReaderScreenTimeout

@Composable
fun SettingsRouteScreen(
    viewModel: SettingsViewModel,
    onOpenLogin: (isReauth: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.navigationEvents.collect { event ->
            when (event) {
                is SettingsNavigationEvent.OpenLogin -> onOpenLogin(event.isReauth)
            }
        }
    }

    SettingsScreen(
        uiState = uiState,
        onSyncProgressNow = viewModel::onSyncProgressNow,
        onReauthenticateClick = viewModel::onReauthenticateClick,
        onSwitchServerClick = viewModel::onSwitchServerClick,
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
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    onSyncProgressNow: () -> Unit,
    onReauthenticateClick: () -> Unit,
    onSwitchServerClick: () -> Unit,
    onConnectServerClick: () -> Unit,
    onRequestDisconnect: () -> Unit,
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
    onRemovePinnedChapter: (Int) -> Unit,
    onCancelChapterDownload: (Int) -> Unit,
    onStatusMessageConsumed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val statusMessageText = uiState.statusMessage?.let { statusMessageText(it) }

    LaunchedEffect(uiState.statusMessage, statusMessageText) {
        val text = statusMessageText ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(text)
        onStatusMessageConsumed()
    }

    if (uiState.showDisconnectConfirmDialog) {
        AlertDialog(
            onDismissRequest = onDismissDisconnectDialog,
            title = {
                Text(text = stringResource(Res.string.settings_disconnect_dialog_title))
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
                        onSwitchServerClick = onSwitchServerClick,
                        onConnectServerClick = onConnectServerClick,
                        onRequestDisconnect = onRequestDisconnect,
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
                    items(
                        items = uiState.pinnedChapters,
                        key = { "pinned_${it.chapterId}" },
                    ) { item ->
                        PinnedChapterRowCard(
                            item = item,
                            onRemove = { onRemovePinnedChapter(item.chapterId) },
                            onCancel = { onCancelChapterDownload(item.chapterId) },
                        )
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
    onReauthenticateClick: () -> Unit,
    onSwitchServerClick: () -> Unit,
    onConnectServerClick: () -> Unit,
    onRequestDisconnect: () -> Unit,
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
                                imageVector = if (authState.sessionExpired) {
                                    Icons.Outlined.WarningAmber
                                } else {
                                    Icons.Outlined.CloudDone
                                },
                                contentDescription = stringResource(
                                    if (authState.sessionExpired) {
                                        Res.string.settings_cd_warning_icon
                                    } else {
                                        Res.string.settings_cd_account_icon
                                    },
                                ),
                                tint = if (authState.sessionExpired) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                            )
                            Column {
                                Text(
                                    text = authState.username,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = authState.serverUrl,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        StatusBadge(
                            text = stringResource(
                                if (authState.sessionExpired) {
                                    Res.string.settings_account_session_expired
                                } else {
                                    Res.string.settings_account_connected
                                },
                            ),
                            containerColor = if (authState.sessionExpired) {
                                MaterialTheme.colorScheme.error.copy(alpha = 0.18f)
                            } else {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                            },
                            contentColor = if (authState.sessionExpired) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        )
                    }

                    if (authState.sessionExpired) {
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
                        if (authState.sessionExpired) {
                            Button(onClick = onReauthenticateClick) {
                                Text(text = stringResource(Res.string.settings_action_reauthenticate))
                            }
                        }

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

                        if (!authState.sessionExpired) {
                            OutlinedButton(onClick = onReauthenticateClick) {
                                Text(text = stringResource(Res.string.settings_action_reauthenticate))
                            }
                        }

                        OutlinedButton(onClick = onSwitchServerClick) {
                            Text(text = stringResource(Res.string.settings_action_switch_server))
                        }

                        OutlinedButton(
                            onClick = onRequestDisconnect,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                        ) {
                            Text(text = stringResource(Res.string.settings_action_disconnect))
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
