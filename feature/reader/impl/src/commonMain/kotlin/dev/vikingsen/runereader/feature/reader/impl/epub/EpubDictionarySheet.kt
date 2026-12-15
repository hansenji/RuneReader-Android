package dev.vikingsen.runereader.feature.reader.impl.epub

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.vikingsen.runereader.core.model.DictionaryLookupResult
import dev.vikingsen.runereader.feature.reader.impl.EpubDictionaryLookupState
import dev.vikingsen.runereader.feature.reader.impl.rememberExternalDictionaryLauncher
import dev.vikingsen.runereader.feature.reader.impl.resources.Res
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_dictionary_close_cd
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_dictionary_copy_cd
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_dictionary_external_app
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_dictionary_matched_from
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_dictionary_no_match
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_dictionary_none_installed
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_dictionary_online_error
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_dictionary_search_wiktionary
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_dictionary_searching
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_dictionary_wiktionary_no_match
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EpubDictionarySheet(
    lookup: EpubDictionaryLookupState,
    styleConfig: EpubStyleConfig,
    onSelectResultIndex: (Int) -> Unit,
    onSearchWiktionary: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val palette = styleConfig.palette
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val externalLauncher = rememberExternalDictionaryLauncher()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.surface,
        contentColor = palette.text,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(modifier = Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .background(
                            color = palette.divider,
                            shape = RoundedCornerShape(50),
                        )
                        .height(4.dp)
                        .fillMaxWidth(0.12f),
                )
            }
        },
    ) {
        val activeResult = lookup.activeResult
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header row: headword + actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeResult?.matchedHeadword ?: lookup.queryWord,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.text,
                    )
                    if (activeResult != null &&
                        !activeResult.matchedHeadword.equals(lookup.queryWord, ignoreCase = true)
                    ) {
                        Text(
                            text = stringResource(Res.string.epub_dictionary_matched_from, lookup.queryWord),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.secondary,
                        )
                    }
                    if (activeResult != null) {
                        Text(
                            text = activeResult.dictionaryName,
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.link,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (activeResult != null) {
                        IconButton(
                            onClick = {
                                val textToCopy = buildString {
                                    appendLine(activeResult.matchedHeadword)
                                    append(activeResult.rawText)
                                }
                                clipboard.setText(AnnotatedString(textToCopy))
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = stringResource(Res.string.epub_dictionary_copy_cd),
                                tint = palette.secondary,
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(Res.string.epub_dictionary_close_cd),
                            tint = palette.secondary,
                        )
                    }
                }
            }

            // Switcher chips when multiple offline dictionaries returned matches
            if (lookup.offlineResults.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    lookup.offlineResults.forEachIndexed { idx, res ->
                        FilterChip(
                            selected = idx == lookup.selectedResultIndex,
                            onClick = { onSelectResultIndex(idx) },
                            label = {
                                Text(
                                    text = "${res.dictionaryName} (${res.matchedHeadword})",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.link.copy(alpha = 0.18f),
                                selectedLabelColor = palette.text,
                                labelColor = palette.secondary,
                            ),
                        )
                    }
                }
            }

            HorizontalDivider(color = palette.divider)

            // Body
            when {
                lookup.isLoadingOffline || lookup.isLoadingOnline -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = palette.link,
                        )
                        Text(
                            text = stringResource(Res.string.epub_dictionary_searching, lookup.queryWord),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.secondary,
                        )
                    }
                }
                activeResult != null -> {
                    DictionaryDefinitionBody(
                        result = activeResult,
                        palette = palette,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState()),
                    )
                }
                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = if (!lookup.hasInstalledDictionaries) {
                                stringResource(Res.string.epub_dictionary_none_installed)
                            } else {
                                stringResource(Res.string.epub_dictionary_no_match, lookup.queryWord)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.secondary,
                        )
                        if (lookup.onlineNotFound) {
                            Text(
                                text = stringResource(Res.string.epub_dictionary_wiktionary_no_match, lookup.queryWord),
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.secondary,
                            )
                        }
                        if (!lookup.onlineError.isNullOrBlank()) {
                            Text(
                                text = stringResource(Res.string.epub_dictionary_online_error, lookup.onlineError),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }

            // Fallback action row (shown when no offline hit, or always as secondary option)
            if (lookup.offlineResults.isEmpty() && !lookup.isLoadingOffline) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (lookup.onlineResult == null && !lookup.isLoadingOnline) {
                        OutlinedButton(onClick = onSearchWiktionary) {
                            Icon(
                                imageVector = Icons.Default.Public,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = palette.link,
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = stringResource(Res.string.epub_dictionary_search_wiktionary),
                                color = palette.link,
                            )
                        }
                    }
                    if (externalLauncher != null) {
                        OutlinedButton(onClick = { externalLauncher(lookup.queryWord) }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = palette.link,
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = stringResource(Res.string.epub_dictionary_external_app),
                                color = palette.link,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DictionaryDefinitionBody(
    result: DictionaryLookupResult,
    palette: EpubThemePalette,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (result.definitions.isEmpty()) {
            Text(
                text = result.rawText,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.text,
            )
            return
        }

        val grouped = result.definitions.groupBy { it.partOfSpeech }
        for ((pos, defs) in grouped) {
            if (!pos.isNullOrBlank()) {
                Surface(
                    color = palette.link.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Text(
                        text = pos,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = palette.link,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            defs.forEachIndexed { idx, def ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val prefix = if (defs.size > 1) "${idx + 1}. " else ""
                    Text(
                        text = "$prefix${def.text}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.text,
                    )
                    val example = def.example?.takeIf { it.isNotBlank() }
                    if (example != null) {
                        Text(
                            text = "“$example”",
                            style = MaterialTheme.typography.bodySmall,
                            fontStyle = FontStyle.Italic,
                            color = palette.secondary,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }
            }
        }
    }
}
