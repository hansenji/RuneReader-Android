package dev.vikingsen.runereader.feature.reader.impl.epub

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import dev.vikingsen.runereader.core.model.EpubFontFamily
import dev.vikingsen.runereader.core.model.EpubTextAlign
import dev.vikingsen.runereader.core.model.EpubTheme

@Immutable
internal data class EpubThemePalette(
    val background: Color,
    val text: Color,
    val secondary: Color,
    val link: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val divider: Color,
    val isDark: Boolean,
)

internal fun EpubTheme.toPalette(): EpubThemePalette = when (this) {
    EpubTheme.LIGHT -> EpubThemePalette(
        background = Color(0xFFFAF8F5),
        text = Color(0xFF1E1E1E),
        secondary = Color(0xFF5C5C5C),
        link = Color(0xFF2563EB),
        surface = Color(0xFFF0ECE4),
        surfaceVariant = Color(0xFFE4DDD1),
        divider = Color(0x24000000),
        isDark = false,
    )
    EpubTheme.SEPIA -> EpubThemePalette(
        background = Color(0xFFF4ECD8),
        text = Color(0xFF3B2F23),
        secondary = Color(0xFF6E5B47),
        link = Color(0xFF8B4513),
        surface = Color(0xFFE9DEC5),
        surfaceVariant = Color(0xFFDCCEB0),
        divider = Color(0x283B2F23),
        isDark = false,
    )
    EpubTheme.DARK -> EpubThemePalette(
        background = Color(0xFF1A1B1E),
        text = Color(0xFFE2E2E6),
        secondary = Color(0xFF9A9AA6),
        link = Color(0xFF7AA2F7),
        surface = Color(0xFF24262B),
        surfaceVariant = Color(0xFF32353D),
        divider = Color(0x26FFFFFF),
        isDark = true,
    )
    EpubTheme.OLED_BLACK -> EpubThemePalette(
        background = Color(0xFF000000),
        text = Color(0xFFDCDCE0),
        secondary = Color(0xFF8C8C96),
        link = Color(0xFF7AA2F7),
        surface = Color(0xFF111215),
        surfaceVariant = Color(0xFF202227),
        divider = Color(0x24FFFFFF),
        isDark = true,
    )
}

internal fun EpubFontFamily.toComposeFontFamily(): FontFamily = when (this) {
    EpubFontFamily.SERIF -> FontFamily.Serif
    EpubFontFamily.SANS_SERIF -> FontFamily.SansSerif
    EpubFontFamily.MONOSPACE -> FontFamily.Monospace
}

internal fun EpubTextAlign.toComposeTextAlign(): TextAlign = when (this) {
    EpubTextAlign.START -> TextAlign.Start
    EpubTextAlign.JUSTIFY -> TextAlign.Justify
}
