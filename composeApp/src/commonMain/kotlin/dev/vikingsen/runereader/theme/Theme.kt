package dev.vikingsen.runereader.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

internal val RuneReaderDarkColorScheme = darkColorScheme(
    primary = RuneCyan,
    onPrimary = Color(0xFF082F49),
    primaryContainer = Color(0xFF0E3A54),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = ElectricPurple,
    onSecondary = Color(0xFF1E1B4B),
    secondaryContainer = Color(0xFF16364E),
    onSecondaryContainer = RuneCyan,
    tertiary = SoftPink,
    onTertiary = Color(0xFF4A044E),
    tertiaryContainer = Color(0xFF4A183B),
    onTertiaryContainer = Color(0xFFFFD8EC),
    background = DarkBg,
    onBackground = TextPrimary,
    surface = DarkSurface,
    onSurface = TextPrimary,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = TextSecondary,
    surfaceContainer = DarkSurface,
    surfaceContainerLow = DarkBg,
    surfaceContainerHigh = DarkSurfaceVariant,
    surfaceContainerHighest = DarkSurfaceVariant,
    error = SoftPink,
    onError = Color(0xFF4A044E),
    errorContainer = Color(0xFF4A183B),
    onErrorContainer = Color(0xFFFFD8EC),
    outline = DarkSurfaceVariant,
    outlineVariant = DarkSurfaceVariant,
)

@Composable
fun RuneReaderTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = RuneReaderDarkColorScheme,
        typography = RuneReaderTypography,
        content = content,
    )
}
