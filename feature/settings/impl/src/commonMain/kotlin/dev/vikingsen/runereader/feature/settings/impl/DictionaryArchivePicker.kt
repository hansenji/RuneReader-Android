package dev.vikingsen.runereader.feature.settings.impl

import androidx.compose.runtime.Composable

@Composable
internal expect fun rememberDictionaryArchivePicker(
    onArchivePicked: (uri: String) -> Unit,
): () -> Unit
