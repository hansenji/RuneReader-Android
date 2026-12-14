package dev.vikingsen.runereader.feature.reader.impl

import androidx.compose.runtime.Composable
import dev.vikingsen.runereader.core.model.ReaderScreenTimeout
import kotlinx.coroutines.flow.Flow

@Composable
internal actual fun ReaderBackHandler(
    enabled: Boolean,
    onBack: () -> Unit,
) {
    // Desktop handles back navigation via Escape key in ReaderScreen and top-bar Back button.
}

@Composable
internal actual fun ReaderSystemBarsEffect(
    hideSystemBars: Boolean,
    useLightSystemBars: Boolean,
) = Unit

@Composable
internal actual fun ReaderScreenTimeoutEffect(
    timeout: ReaderScreenTimeout,
    interactionEvents: Flow<Unit>,
) = Unit

internal actual val isHardwareBrightnessSupported: Boolean = false

@Composable
internal actual fun ReaderBrightnessEffect(
    enabled: Boolean,
    brightness: Float,
) = Unit

@Composable
internal actual fun rememberExternalDictionaryLauncher(): ((word: String) -> Unit)? = null
