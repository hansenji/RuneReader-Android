package dev.vikingsen.runereader.feature.settings.impl

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.vikingsen.runereader.core.model.DictionaryCatalogEntry
import dev.vikingsen.runereader.core.model.DictionaryDownloadPhase
import dev.vikingsen.runereader.core.model.DictionaryDownloadProgress
import dev.vikingsen.runereader.core.model.InstalledDictionary
import dev.vikingsen.runereader.feature.settings.impl.resources.Res
import dev.vikingsen.runereader.feature.settings.impl.resources.settings_dict_cancel
import dev.vikingsen.runereader.feature.settings.impl.resources.settings_dict_close
import dev.vikingsen.runereader.feature.settings.impl.resources.settings_dict_catalog_search
import dev.vikingsen.runereader.feature.settings.impl.resources.settings_dict_catalog_subtitle
import dev.vikingsen.runereader.feature.settings.impl.resources.settings_dict_catalog_title
import dev.vikingsen.runereader.feature.settings.impl.resources.settings_dict_delete_cd
import dev.vikingsen.runereader.feature.settings.impl.resources.settings_dict_delete_confirm
import dev.vikingsen.runereader.feature.settings.impl.resources.settings_dict_delete_message
import dev.vikingsen.runereader.feature.settings.impl.resources.settings_dict_delete_title
import dev.vikingsen.runereader.feature.settings.impl.resources.settings_dict_entries
import dev.vikingsen.runereader.feature.settings.impl.resources.settings_dict_download_btn
import dev.vikingsen.runereader.feature.settings.impl.resources.settings_dict_empty
import dev.vikingsen.runereader.feature.settings.impl.resources.settings_dict_import_btn
import dev.vikingsen.runereader.feature.settings.impl.resources.settings_dict_installed_badge
import dev.vikingsen.runereader.feature.settings.impl.resources.settings_dict_online_fallback
import dev.vikingsen.runereader.feature.settings.impl.resources.settings_dict_online_fallback_desc
import dev.vikingsen.runereader.feature.settings.impl.resources.settings_dict_phase_downloading
import dev.vikingsen.runereader.feature.settings.impl.resources.settings_dict_phase_extracting
import dev.vikingsen.runereader.feature.settings.impl.resources.settings_dict_phase_indexing
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun DictionariesSettingsCard(
    installedDictionaries: List<InstalledDictionary>,
    downloadProgress: Map<String, DictionaryDownloadProgress>,
    onlineFallbackEnabled: Boolean,
    onOpenCatalog: () -> Unit,
    onImportArchiveClick: () -> Unit,
    onSetDictionaryEnabled: (String, Boolean) -> Unit,
    onRequestDeleteDictionary: (InstalledDictionary) -> Unit,
    onCancelDownload: (String) -> Unit,
    onOnlineFallbackChanged: (Boolean) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (installedDictionaries.isEmpty()) {
                Text(
                    text = stringResource(Res.string.settings_dict_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                installedDictionaries.forEachIndexed { idx, dict ->
                    if (idx > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    InstalledDictionaryRow(
                        dictionary = dict,
                        onEnabledChanged = { enabled -> onSetDictionaryEnabled(dict.id, enabled) },
                        onDeleteClick = { onRequestDeleteDictionary(dict) },
                    )
                }
            }

            if (downloadProgress.isNotEmpty()) {
                downloadProgress.values.forEach { prog ->
                    DictionaryProgressBanner(
                        progress = prog,
                        onCancel = { onCancelDownload(prog.catalogId) },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onOpenCatalog,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(Res.string.settings_dict_download_btn))
                }
                OutlinedButton(
                    onClick = onImportArchiveClick,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(Res.string.settings_dict_import_btn))
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(Res.string.settings_dict_online_fallback),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = stringResource(Res.string.settings_dict_online_fallback_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = onlineFallbackEnabled,
                    onCheckedChange = onOnlineFallbackChanged,
                )
            }
        }
    }
}

@Composable
private fun InstalledDictionaryRow(
    dictionary: InstalledDictionary,
    onEnabledChanged: (Boolean) -> Unit,
    onDeleteClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = RoundedCornerShape(6.dp),
        ) {
            Text(
                text = dictionary.languageCode.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = dictionary.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = pluralStringResource(
                    Res.plurals.settings_dict_entries,
                    dictionary.wordCount,
                    dictionary.wordCount,
                    formatDictSize(dictionary.sizeBytes),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = dictionary.isEnabled,
            onCheckedChange = onEnabledChanged,
        )
        IconButton(onClick = onDeleteClick) {
            Icon(
                imageVector = Icons.Default.Delete,
                contentDescription = stringResource(Res.string.settings_dict_delete_cd),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DictionaryProgressBanner(
    progress: DictionaryDownloadProgress,
    onCancel: () -> Unit,
) {
    val phaseLabel = when (progress.phase) {
        DictionaryDownloadPhase.DOWNLOADING -> stringResource(Res.string.settings_dict_phase_downloading)
        DictionaryDownloadPhase.EXTRACTING -> stringResource(Res.string.settings_dict_phase_extracting)
        DictionaryDownloadPhase.INDEXING -> stringResource(Res.string.settings_dict_phase_indexing)
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = phaseLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            IconButton(
                onClick = onCancel,
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(Res.string.settings_dict_cancel),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        val fraction = progress.progressFraction
        if (fraction != null) {
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun DictionaryCatalogDialog(
    catalog: List<DictionaryCatalogEntry>,
    installedIds: Set<String>,
    downloadProgress: Map<String, DictionaryDownloadProgress>,
    downloadErrors: Map<String, String>,
    onDownload: (DictionaryCatalogEntry) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var filter by remember { mutableStateOf("") }
    val filtered = remember(catalog, filter) {
        val q = filter.trim().lowercase()
        if (q.isEmpty()) catalog
        else catalog.filter {
            it.name.lowercase().contains(q) || it.languageCode.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(text = stringResource(Res.string.settings_dict_catalog_title))
                Text(
                    text = stringResource(Res.string.settings_dict_catalog_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    placeholder = { Text(stringResource(Res.string.settings_dict_catalog_search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filtered, key = { it.id }) { entry ->
                        val isInstalled = entry.id in installedIds
                        val activeProgress = downloadProgress[entry.id]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = entry.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                downloadErrors[entry.id]?.let { error ->
                                    Text(
                                        text = error,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                    )
                                }
                            }
                            when {
                                activeProgress != null -> {
                                    TextButton(onClick = { onCancelDownload(entry.id) }) {
                                        Text(stringResource(Res.string.settings_dict_cancel))
                                    }
                                }
                                isInstalled -> {
                                    Text(
                                        text = stringResource(Res.string.settings_dict_installed_badge),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 8.dp),
                                    )
                                }
                                else -> {
                                    TextButton(onClick = { onDownload(entry) }) {
                                        Text(stringResource(Res.string.settings_dict_download_btn))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.settings_dict_close))
            }
        },
    )
}

@Composable
internal fun DictionaryDeleteConfirmDialog(
    dictionary: InstalledDictionary,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.settings_dict_delete_title)) },
        text = {
            Text(stringResource(Res.string.settings_dict_delete_message, dictionary.name))
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(Res.string.settings_dict_delete_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.settings_dict_cancel))
            }
        },
    )
}

private fun formatDictSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return "${kb.toInt()} KB"
    val mb = kb / 1024.0
    val rounded = (mb * 10.0).toInt() / 10.0
    return "$rounded MB"
}
