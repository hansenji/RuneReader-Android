package dev.vikingsen.runereader.feature.reader.impl

import androidx.compose.runtime.Composable
import dev.vikingsen.runereader.core.model.ReaderScreenTimeout
import kotlinx.coroutines.flow.Flow

@Composable
internal expect fun ReaderBackHandler(
    enabled: Boolean,
    onBack: () -> Unit,
)

@Composable
internal expect fun ReaderSystemBarsEffect(
    hideSystemBars: Boolean,
    useLightSystemBars: Boolean = false,
)

@Composable
internal expect fun ReaderScreenTimeoutEffect(
    timeout: ReaderScreenTimeout,
    interactionEvents: Flow<Unit>,
)

internal expect val isHardwareBrightnessSupported: Boolean

@Composable
internal expect fun ReaderBrightnessEffect(
    enabled: Boolean,
    brightness: Float,
)

@Composable
internal expect fun rememberExternalDictionaryLauncher(): ((word: String) -> Unit)?
