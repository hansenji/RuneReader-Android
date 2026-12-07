package dev.vikingsen.runereader.feature.library.impl.ui.components

import androidx.compose.runtime.Composable

@Composable
internal expect fun rememberDownloadWithNotificationPrompt(
    hasPrompted: Boolean?,
    onMarkPrompted: () -> Unit,
): (startDownload: () -> Unit) -> Unit
