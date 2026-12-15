package dev.vikingsen.runereader.feature.reader.impl.epub

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.EpubFontFamily
import dev.vikingsen.runereader.core.model.EpubLayoutMode
import dev.vikingsen.runereader.core.model.EpubTextAlign
import dev.vikingsen.runereader.core.model.EpubTheme
import dev.vikingsen.runereader.core.model.ReaderColorFilter
import dev.vikingsen.runereader.core.model.ReaderScreenTimeout
import dev.vikingsen.runereader.core.model.TapZoneLayout
import dev.vikingsen.runereader.feature.reader.impl.MAX_CUSTOM_BRIGHTNESS
import dev.vikingsen.runereader.feature.reader.impl.MAX_READER_CONTRAST
import dev.vikingsen.runereader.feature.reader.impl.MIN_CUSTOM_BRIGHTNESS
import dev.vikingsen.runereader.feature.reader.impl.MIN_READER_CONTRAST
import dev.vikingsen.runereader.feature.reader.impl.ValueSlider
import dev.vikingsen.runereader.feature.reader.impl.resources.Res
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_color_filter_eink
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_color_filter_grayscale
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_color_filter_invert
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_color_filter_none
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_color_filter_sepia
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_setting_brightness_value
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_setting_color_filter
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_setting_contrast
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_setting_contrast_value
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_setting_custom_brightness
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_setting_custom_brightness_desc
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_setting_invert_tap_zones
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_setting_invert_tap_zones_desc
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_setting_tap_zones
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_tap_zone_default
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_tap_zone_disabled
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_tap_zone_edge
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_tap_zone_kindle
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_tap_zone_l_shaped
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_align_justify
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_align_start
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_decrease_font_cd
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_decrease_line_height_cd
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_font_mono
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_font_sans
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_font_serif
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_font_size_value
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_increase_font_cd
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_increase_line_height_cd
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_layout_paginated
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_layout_scroll
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_margin_medium
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_margin_narrow
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_margin_wide
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_setting_font_family
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_setting_font_size
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_setting_layout
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_setting_line_height
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_setting_margins
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_setting_spread
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_setting_text_align
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_setting_theme
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_settings_title
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_theme_dark
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_theme_light
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_theme_oled
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_theme_sepia
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_double_page_always
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_double_page_auto
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_double_page_off
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_screen_timeout_10m
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_screen_timeout_2m
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_screen_timeout_5m
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_screen_timeout_never
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_screen_timeout_system
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_setting_screen_timeout
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_setting_volume_keys
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_setting_volume_keys_desc
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EpubSettingsSheet(
    preferences: AppPreferences,
    screenTimeout: ReaderScreenTimeout,
    volumeKeysEnabled: Boolean,
    palette: EpubThemePalette,
    onDismiss: () -> Unit,
    onThemeChange: (EpubTheme) -> Unit,
    onLayoutModeChange: (EpubLayoutMode) -> Unit,
    onSpreadModeChange: (DoublePageMode) -> Unit,
    onFontFamilyChange: (EpubFontFamily) -> Unit,
    onFontSizeChange: (Int) -> Unit,
    onLineHeightChange: (Float) -> Unit,
    onMarginChange: (Int) -> Unit,
    onTextAlignChange: (EpubTextAlign) -> Unit,
    onScreenTimeoutChange: (ReaderScreenTimeout) -> Unit,
    onVolumeKeysChange: (Boolean) -> Unit,
    onCustomBrightnessEnabledChange: (Boolean) -> Unit = {},
    onCustomBrightnessChange: (Float) -> Unit = {},
    onColorFilterChange: (ReaderColorFilter) -> Unit = {},
    onContrastChange: (Float) -> Unit = {},
    onTapZoneLayoutChange: (TapZoneLayout) -> Unit = {},
    onInvertTapZonesChange: (Boolean) -> Unit = {},
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val isScroll = preferences.epubLayoutMode == EpubLayoutMode.SCROLL

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.surface,
        contentColor = palette.text,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(modifier = Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .background(
                            color = palette.divider,
                            shape = RoundedCornerShape(50),
                        )
                        .height(4.dp)
                        .fillMaxWidth(0.12f),
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(Res.string.epub_settings_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = palette.text,
            )

            // Theme swatches
            EpubSectionTitle(text = stringResource(Res.string.epub_setting_theme), palette = palette)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                EpubTheme.entries.forEach { theme ->
                    val swatchPalette = theme.toPalette()
                    val selected = preferences.epubTheme == theme
                    val label = stringResource(
                        when (theme) {
                            EpubTheme.LIGHT -> Res.string.epub_theme_light
                            EpubTheme.SEPIA -> Res.string.epub_theme_sepia
                            EpubTheme.DARK -> Res.string.epub_theme_dark
                            EpubTheme.OLED_BLACK -> Res.string.epub_theme_oled
                        },
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(swatchPalette.background)
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) palette.link else palette.divider,
                                shape = RoundedCornerShape(14.dp),
                            )
                            .clickable { onThemeChange(theme) }
                            .padding(vertical = 10.dp, horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(swatchPalette.text),
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = swatchPalette.text,
                        )
                    }
                }
            }

            // Layout mode
            EpubSectionTitle(text = stringResource(Res.string.epub_setting_layout), palette = palette)
            EpubChipRow {
                EpubSettingChip(
                    selected = preferences.epubLayoutMode == EpubLayoutMode.PAGINATED,
                    label = stringResource(Res.string.epub_layout_paginated),
                    palette = palette,
                    onClick = { onLayoutModeChange(EpubLayoutMode.PAGINATED) },
                )
                EpubSettingChip(
                    selected = preferences.epubLayoutMode == EpubLayoutMode.SCROLL,
                    label = stringResource(Res.string.epub_layout_scroll),
                    palette = palette,
                    onClick = { onLayoutModeChange(EpubLayoutMode.SCROLL) },
                )
            }

            // 2-Page Spread
            EpubSectionTitle(text = stringResource(Res.string.epub_setting_spread), palette = palette)
            EpubChipRow {
                EpubSettingChip(
                    selected = preferences.epubSpreadMode == DoublePageMode.AUTO,
                    enabled = !isScroll,
                    label = stringResource(Res.string.reader_double_page_auto),
                    palette = palette,
                    onClick = { onSpreadModeChange(DoublePageMode.AUTO) },
                )
                EpubSettingChip(
                    selected = preferences.epubSpreadMode == DoublePageMode.ALWAYS,
                    enabled = !isScroll,
                    label = stringResource(Res.string.reader_double_page_always),
                    palette = palette,
                    onClick = { onSpreadModeChange(DoublePageMode.ALWAYS) },
                )
                EpubSettingChip(
                    selected = preferences.epubSpreadMode == DoublePageMode.OFF,
                    enabled = !isScroll,
                    label = stringResource(Res.string.reader_double_page_off),
                    palette = palette,
                    onClick = { onSpreadModeChange(DoublePageMode.OFF) },
                )
            }

            HorizontalDivider(color = palette.divider)

            // Font family
            EpubSectionTitle(text = stringResource(Res.string.epub_setting_font_family), palette = palette)
            EpubChipRow {
                EpubSettingChip(
                    selected = preferences.epubFontFamily == EpubFontFamily.SERIF,
                    label = stringResource(Res.string.epub_font_serif),
                    palette = palette,
                    onClick = { onFontFamilyChange(EpubFontFamily.SERIF) },
                )
                EpubSettingChip(
                    selected = preferences.epubFontFamily == EpubFontFamily.SANS_SERIF,
                    label = stringResource(Res.string.epub_font_sans),
                    palette = palette,
                    onClick = { onFontFamilyChange(EpubFontFamily.SANS_SERIF) },
                )
                EpubSettingChip(
                    selected = preferences.epubFontFamily == EpubFontFamily.MONOSPACE,
                    label = stringResource(Res.string.epub_font_mono),
                    palette = palette,
                    onClick = { onFontFamilyChange(EpubFontFamily.MONOSPACE) },
                )
            }

            // Font size stepper
            EpubStepperRow(
                label = stringResource(Res.string.epub_setting_font_size),
                valueText = stringResource(Res.string.epub_font_size_value, preferences.epubFontSizeSp),
                decreaseCd = stringResource(Res.string.epub_decrease_font_cd),
                increaseCd = stringResource(Res.string.epub_increase_font_cd),
                canDecrease = preferences.epubFontSizeSp > 12,
                canIncrease = preferences.epubFontSizeSp < 32,
                palette = palette,
                onDecrease = { onFontSizeChange(preferences.epubFontSizeSp - 1) },
                onIncrease = { onFontSizeChange(preferences.epubFontSizeSp + 1) },
            )

            // Line height stepper
            val roundedLineHeight = (preferences.epubLineHeightMultiplier * 10f).roundToInt() / 10f
            val lineHeightLabel = "${roundedLineHeight}x"
            EpubStepperRow(
                label = stringResource(Res.string.epub_setting_line_height),
                valueText = lineHeightLabel,
                decreaseCd = stringResource(Res.string.epub_decrease_line_height_cd),
                increaseCd = stringResource(Res.string.epub_increase_line_height_cd),
                canDecrease = roundedLineHeight > 1.21f,
                canIncrease = roundedLineHeight < 1.99f,
                palette = palette,
                onDecrease = { onLineHeightChange(roundedLineHeight - 0.1f) },
                onIncrease = { onLineHeightChange(roundedLineHeight + 0.1f) },
            )

            // Margins
            EpubSectionTitle(text = stringResource(Res.string.epub_setting_margins), palette = palette)
            EpubChipRow {
                EpubSettingChip(
                    selected = preferences.epubHorizontalMarginDp <= 14,
                    label = stringResource(Res.string.epub_margin_narrow),
                    palette = palette,
                    onClick = { onMarginChange(12) },
                )
                EpubSettingChip(
                    selected = preferences.epubHorizontalMarginDp in 15..26,
                    label = stringResource(Res.string.epub_margin_medium),
                    palette = palette,
                    onClick = { onMarginChange(20) },
                )
                EpubSettingChip(
                    selected = preferences.epubHorizontalMarginDp >= 27,
                    label = stringResource(Res.string.epub_margin_wide),
                    palette = palette,
                    onClick = { onMarginChange(32) },
                )
            }

            // Text align
            EpubSectionTitle(text = stringResource(Res.string.epub_setting_text_align), palette = palette)
            EpubChipRow {
                EpubSettingChip(
                    selected = preferences.epubTextAlign == EpubTextAlign.START,
                    label = stringResource(Res.string.epub_align_start),
                    palette = palette,
                    onClick = { onTextAlignChange(EpubTextAlign.START) },
                )
                EpubSettingChip(
                    selected = preferences.epubTextAlign == EpubTextAlign.JUSTIFY,
                    label = stringResource(Res.string.epub_align_justify),
                    palette = palette,
                    onClick = { onTextAlignChange(EpubTextAlign.JUSTIFY) },
                )
            }

            HorizontalDivider(color = palette.divider)

            // Screen timeout
            EpubSectionTitle(text = stringResource(Res.string.reader_setting_screen_timeout), palette = palette)
            EpubChipRow {
                ReaderScreenTimeout.entries.forEach { option ->
                    EpubSettingChip(
                        selected = screenTimeout == option,
                        label = stringResource(
                            when (option) {
                                ReaderScreenTimeout.SYSTEM_DEFAULT -> Res.string.reader_screen_timeout_system
                                ReaderScreenTimeout.TWO_MINUTES -> Res.string.reader_screen_timeout_2m
                                ReaderScreenTimeout.FIVE_MINUTES -> Res.string.reader_screen_timeout_5m
                                ReaderScreenTimeout.TEN_MINUTES -> Res.string.reader_screen_timeout_10m
                                ReaderScreenTimeout.NEVER -> Res.string.reader_screen_timeout_never
                            },
                        ),
                        palette = palette,
                        onClick = { onScreenTimeoutChange(option) },
                    )
                }
            }

            // Volume keys
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.reader_setting_volume_keys),
                        style = MaterialTheme.typography.bodyLarge,
                        color = palette.text,
                    )
                    Text(
                        text = stringResource(Res.string.reader_setting_volume_keys_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondary,
                    )
                }
                Switch(
                    checked = volumeKeysEnabled,
                    onCheckedChange = onVolumeKeysChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = palette.background,
                        checkedTrackColor = palette.link,
                        uncheckedThumbColor = palette.secondary,
                        uncheckedTrackColor = palette.surfaceVariant,
                    ),
                )
            }

            HorizontalDivider(color = palette.divider)

            // Custom brightness
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.reader_setting_custom_brightness),
                        style = MaterialTheme.typography.bodyLarge,
                        color = palette.text,
                    )
                    Text(
                        text = stringResource(Res.string.reader_setting_custom_brightness_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondary,
                    )
                }
                Switch(
                    checked = preferences.customBrightnessEnabled,
                    onCheckedChange = onCustomBrightnessEnabledChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = palette.background,
                        checkedTrackColor = palette.link,
                        uncheckedThumbColor = palette.secondary,
                        uncheckedTrackColor = palette.surfaceVariant,
                    ),
                )
            }

            if (preferences.customBrightnessEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        EpubSectionTitle(
                            text = stringResource(Res.string.reader_setting_custom_brightness),
                            palette = palette,
                        )
                        Text(
                            text = stringResource(
                                Res.string.reader_setting_brightness_value,
                                (preferences.customBrightness * 100f).roundToInt(),
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.link,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    ValueSlider(
                        value = preferences.customBrightness,
                        onValueChange = onCustomBrightnessChange,
                        valueRange = MIN_CUSTOM_BRIGHTNESS..MAX_CUSTOM_BRIGHTNESS,
                        colors = SliderDefaults.colors(
                            thumbColor = palette.link,
                            activeTrackColor = palette.link,
                            inactiveTrackColor = palette.surfaceVariant,
                        ),
                    )
                }
            }

            // Color & E-Ink filter
            EpubSectionTitle(
                text = stringResource(Res.string.reader_setting_color_filter),
                palette = palette,
            )
            EpubChipRow {
                ReaderColorFilter.entries.forEach { filter ->
                    EpubSettingChip(
                        selected = preferences.readerColorFilter == filter,
                        label = stringResource(
                            when (filter) {
                                ReaderColorFilter.NONE -> Res.string.reader_color_filter_none
                                ReaderColorFilter.GRAYSCALE -> Res.string.reader_color_filter_grayscale
                                ReaderColorFilter.E_INK_HIGH_CONTRAST -> Res.string.reader_color_filter_eink
                                ReaderColorFilter.INVERT -> Res.string.reader_color_filter_invert
                                ReaderColorFilter.SEPIA -> Res.string.reader_color_filter_sepia
                            },
                        ),
                        palette = palette,
                        onClick = { onColorFilterChange(filter) },
                    )
                }
            }

            // Contrast slider
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EpubSectionTitle(
                        text = stringResource(Res.string.reader_setting_contrast),
                        palette = palette,
                    )
                    Text(
                        text = stringResource(
                            Res.string.reader_setting_contrast_value,
                            (preferences.readerContrast * 100f).roundToInt(),
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.link,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                ValueSlider(
                    value = preferences.readerContrast,
                    onValueChange = onContrastChange,
                    valueRange = MIN_READER_CONTRAST..MAX_READER_CONTRAST,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.link,
                        activeTrackColor = palette.link,
                        inactiveTrackColor = palette.surfaceVariant,
                    ),
                )
            }

            HorizontalDivider(color = palette.divider)

            // Tap zones
            EpubSectionTitle(
                text = stringResource(Res.string.reader_setting_tap_zones),
                palette = palette,
            )
            EpubChipRow {
                TapZoneLayout.entries.forEach { layout ->
                    EpubSettingChip(
                        selected = preferences.tapZoneLayout == layout,
                        enabled = !isScroll,
                        label = stringResource(
                            when (layout) {
                                TapZoneLayout.DEFAULT -> Res.string.reader_tap_zone_default
                                TapZoneLayout.L_SHAPED -> Res.string.reader_tap_zone_l_shaped
                                TapZoneLayout.KINDLE -> Res.string.reader_tap_zone_kindle
                                TapZoneLayout.EDGE -> Res.string.reader_tap_zone_edge
                                TapZoneLayout.DISABLED -> Res.string.reader_tap_zone_disabled
                            },
                        ),
                        palette = palette,
                        onClick = { onTapZoneLayoutChange(layout) },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val invertEnabled = !isScroll && preferences.tapZoneLayout != TapZoneLayout.DISABLED
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.reader_setting_invert_tap_zones),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (invertEnabled) palette.text else palette.secondary.copy(alpha = 0.5f),
                    )
                    Text(
                        text = stringResource(Res.string.reader_setting_invert_tap_zones_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (invertEnabled) palette.secondary else palette.secondary.copy(alpha = 0.5f),
                    )
                }
                Switch(
                    checked = preferences.invertTapZones,
                    enabled = invertEnabled,
                    onCheckedChange = onInvertTapZonesChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = palette.background,
                        checkedTrackColor = palette.link,
                        uncheckedThumbColor = palette.secondary,
                        uncheckedTrackColor = palette.surfaceVariant,
                    ),
                )
            }
        }
    }
}

@Composable
private fun EpubSectionTitle(
    text: String,
    palette: EpubThemePalette,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = palette.secondary,
    )
}

@Composable
private fun EpubChipRow(
    content: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        content()
    }
}

@Composable
private fun EpubSettingChip(
    selected: Boolean,
    label: String,
    palette: EpubThemePalette,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        label = { Text(text = label) },
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) palette.link else palette.divider,
        ),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = palette.background,
            labelColor = palette.text,
            selectedContainerColor = palette.link.copy(alpha = 0.16f),
            selectedLabelColor = palette.link,
            disabledContainerColor = palette.background.copy(alpha = 0.45f),
            disabledLabelColor = palette.secondary.copy(alpha = 0.5f),
        ),
    )
}

@Composable
private fun EpubStepperRow(
    label: String,
    valueText: String,
    decreaseCd: String,
    increaseCd: String,
    canDecrease: Boolean,
    canIncrease: Boolean,
    palette: EpubThemePalette,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = palette.text,
        )
        Surface(
            color = palette.background,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, palette.divider),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onDecrease,
                    enabled = canDecrease,
                ) {
                    Icon(
                        imageVector = Icons.Default.Remove,
                        contentDescription = decreaseCd,
                        tint = if (canDecrease) palette.text else palette.secondary.copy(alpha = 0.4f),
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.text,
                )
                Spacer(modifier = Modifier.width(4.dp))
                IconButton(
                    onClick = onIncrease,
                    enabled = canIncrease,
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = increaseCd,
                        tint = if (canIncrease) palette.text else palette.secondary.copy(alpha = 0.4f),
                    )
                }
            }
        }
    }
}
