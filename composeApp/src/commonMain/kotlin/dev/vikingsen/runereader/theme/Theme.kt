package dev.vikingsen.runereader.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val RuneReaderDarkColorScheme = darkColorScheme(
    primary = RuneCyan,
    secondary = ElectricPurple,
    tertiary = SoftPink,
    background = DarkBg,
    surface = DarkSurface,
    surfaceVariant = DarkSurfaceVariant,
    surfaceContainer = DarkSurface,
    surfaceContainerLow = DarkBg,
    surfaceContainerHigh = DarkSurfaceVariant,
    onPrimary = Color(0xFF082F49),
    onSecondary = Color(0xFF1E1B4B),
    onTertiary = Color(0xFF4A044E),
    onBackground = TextPrimary,
    onSurface = TextPrimary,
    onSurfaceVariant = TextSecondary,
    error = SoftPink,
    onError = Color(0xFF4A044E),
    outline = DarkSurfaceVariant,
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
