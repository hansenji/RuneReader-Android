package dev.vikingsen.runereader.feature.library.impl.ui.components

import androidx.compose.runtime.Composable

@Composable
internal expect fun rememberCbzFilePicker(
    onFileSelected: (String) -> Unit,
): () -> Unit
