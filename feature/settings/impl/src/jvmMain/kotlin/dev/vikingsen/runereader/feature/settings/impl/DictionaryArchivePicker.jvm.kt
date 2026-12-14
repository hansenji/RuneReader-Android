package dev.vikingsen.runereader.feature.settings.impl

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

@Composable
internal actual fun rememberDictionaryArchivePicker(
    onArchivePicked: (uri: String) -> Unit,
): () -> Unit {
    return remember(onArchivePicked) {
        {
            val dialog = FileDialog(null as Frame?, "Import StarDict Dictionary (.zip)", FileDialog.LOAD).apply {
                setFilenameFilter { _, name -> name.endsWith(".zip", ignoreCase = true) }
                isVisible = true
            }
            val file = dialog.file
            val dir = dialog.directory
            if (file != null && dir != null) {
                onArchivePicked(File(dir, file).toURI().toString())
            }
        }
    }
}
