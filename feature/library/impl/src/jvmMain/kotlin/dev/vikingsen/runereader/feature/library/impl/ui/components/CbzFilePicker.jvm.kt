package dev.vikingsen.runereader.feature.library.impl.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

@Composable
internal actual fun rememberCbzFilePicker(
    onFileSelected: (String) -> Unit,
): () -> Unit {
    val latestOnFileSelected by rememberUpdatedState(onFileSelected)
    val scope = rememberCoroutineScope()
    return remember(scope) {
        {
            scope.launch {
                val selectedUri = withContext(Dispatchers.IO) {
                    val dialog = FileDialog(null as Frame?, "Select CBZ, PDF, or EPUB", FileDialog.LOAD).apply {
                        setFilenameFilter { _, name ->
                            val lower = name.lowercase()
                            lower.endsWith(".cbz") ||
                                lower.endsWith(".zip") ||
                                lower.endsWith(".pdf") ||
                                lower.endsWith(".epub")
                        }
                        isVisible = true
                    }
                    val dir = dialog.directory
                    val file = dialog.file
                    dialog.dispose()
                    if (dir != null && file != null) {
                        File(dir, file).toURI().toString()
                    } else {
                        null
                    }
                }
                if (selectedUri != null) {
                    latestOnFileSelected(selectedUri)
                }
            }
        }
    }
}
