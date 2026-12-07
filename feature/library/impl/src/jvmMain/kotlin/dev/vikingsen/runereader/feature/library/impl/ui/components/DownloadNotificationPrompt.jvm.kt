package dev.vikingsen.runereader.feature.library.impl.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

@Composable
internal actual fun rememberDownloadWithNotificationPrompt(
    hasPrompted: Boolean?,
    onMarkPrompted: () -> Unit,
): (startDownload: () -> Unit) -> Unit = remember {
    { startDownload: () -> Unit -> startDownload() }
}
