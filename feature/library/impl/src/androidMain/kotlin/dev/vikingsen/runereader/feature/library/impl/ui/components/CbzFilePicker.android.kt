package dev.vikingsen.runereader.feature.library.impl.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

private val CBZ_MIME_TYPES = arrayOf(
    "application/vnd.comicbook+zip",
    "application/x-cbz",
    "application/zip",
    "application/pdf",
    "application/epub+zip",
    "application/octet-stream",
)

@Composable
internal actual fun rememberCbzFilePicker(
    onFileSelected: (String) -> Unit,
): () -> Unit {
    val latestOnFileSelected by rememberUpdatedState(onFileSelected)
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            latestOnFileSelected(uri.toString())
        }
    }
    return remember(launcher) {
        { launcher.launch(CBZ_MIME_TYPES) }
    }
}
