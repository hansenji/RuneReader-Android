package dev.vikingsen.runereader.feature.settings.impl

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable

@Composable
internal actual fun rememberDictionaryArchivePicker(
    onArchivePicked: (uri: String) -> Unit,
): () -> Unit {
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            onArchivePicked(uri.toString())
        }
    }
    return {
        launcher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
    }
}
