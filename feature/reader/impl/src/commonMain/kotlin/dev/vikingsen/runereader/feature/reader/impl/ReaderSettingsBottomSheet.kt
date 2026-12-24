package dev.vikingsen.runereader.feature.reader.impl

import dev.vikingsen.runereader.feature.reader.impl.resources.*

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.FitMode
import dev.vikingsen.runereader.core.model.GuidedViewMode
import dev.vikingsen.runereader.core.model.ReaderBackground
import dev.vikingsen.runereader.core.model.ReaderColorFilter
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.model.ReaderScreenTimeout
import dev.vikingsen.runereader.core.model.TapZoneLayout
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderSettingsBottomSheet(
    settings: ReaderSessionSettings,
    hasSeriesOverrides: Boolean = false,
    isLocalComic: Boolean = false,
    onDismiss: () -> Unit,
    onReaderModeChange: (ReaderMode) -> Unit,
    onDoublePageModeChange: (DoublePageMode) -> Unit,
    onCoverOffsetChange: (Boolean) -> Unit,
    onFitModeChange: (FitMode) -> Unit,
    onGuidedViewModeChange: (GuidedViewMode) -> Unit = {},
    onGuidedSpotlightChange: (Boolean) -> Unit = {},
    onResetSeriesOverrides: () -> Unit = {},
    onBackgroundChange: (ReaderBackground) -> Unit,
    onScreenTimeoutChange: (ReaderScreenTimeout) -> Unit,
    onVolumeKeysChange: (Boolean) -> Unit,
    onShowPageCounterChange: (Boolean) -> Unit,
    onAutoCropMarginsChange: (Boolean) -> Unit = {},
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
    val isVertical = settings.readerMode == ReaderMode.VERTICAL

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ReaderColors.DarkSurface,
        contentColor = ReaderColors.TextPrimary,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(ReaderColors.DarkSurfaceVariant),
                )
                Spacer(modifier = Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .background(
                            color = ReaderColors.DarkSurfaceVariant,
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.reader_settings_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = ReaderColors.TextPrimary,
                    )
                    Text(
                        text = stringResource(
                            if (isLocalComic) {
                                Res.string.reader_settings_comic_override_hint
                            } else {
                                Res.string.reader_settings_series_override_hint
                            },
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = ReaderColors.TextMuted,
                    )
                }
                if (hasSeriesOverrides) {
                    TextButton(onClick = onResetSeriesOverrides) {
                        Text(
                            text = stringResource(Res.string.reader_settings_reset_overrides),
                            color = ReaderColors.RuneCyan,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            SettingSectionTitle(text = stringResource(Res.string.reader_setting_mode))
            ChipRow {
                ReaderChip(
                    selected = settings.readerMode == ReaderMode.LTR,
                    label = stringResource(Res.string.reader_mode_ltr),
                    onClick = { onReaderModeChange(ReaderMode.LTR) },
                )
                ReaderChip(
                    selected = settings.readerMode == ReaderMode.RTL,
                    label = stringResource(Res.string.reader_mode_rtl),
                    onClick = { onReaderModeChange(ReaderMode.RTL) },
                )
                ReaderChip(
                    selected = settings.readerMode == ReaderMode.VERTICAL,
                    label = stringResource(Res.string.reader_mode_vertical),
                    onClick = { onReaderModeChange(ReaderMode.VERTICAL) },
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SettingSectionTitle(text = stringResource(Res.string.reader_setting_double_page))
                if (isVertical) {
                    Text(
                        text = stringResource(Res.string.reader_double_page_vertical_hint),
                        style = MaterialTheme.typography.labelMedium,
                        color = ReaderColors.TextMuted,
                    )
                }
                ChipRow {
                    ReaderChip(
                        selected = settings.doublePageMode == DoublePageMode.AUTO,
                        enabled = !isVertical,
                        label = stringResource(Res.string.reader_double_page_auto),
                        onClick = { onDoublePageModeChange(DoublePageMode.AUTO) },
                    )
                    ReaderChip(
                        selected = settings.doublePageMode == DoublePageMode.ALWAYS,
                        enabled = !isVertical,
                        label = stringResource(Res.string.reader_double_page_always),
                        onClick = { onDoublePageModeChange(DoublePageMode.ALWAYS) },
                    )
                    ReaderChip(
                        selected = settings.doublePageMode == DoublePageMode.OFF,
                        enabled = !isVertical,
                        label = stringResource(Res.string.reader_double_page_off),
                        onClick = { onDoublePageModeChange(DoublePageMode.OFF) },
                    )
                }
            }

            SettingToggleRow(
                title = stringResource(Res.string.reader_setting_cover_offset),
                subtitle = stringResource(Res.string.reader_setting_cover_offset_desc),
                checked = settings.coverOffsetEnabled,
                enabled = !isVertical && settings.doublePageMode != DoublePageMode.OFF,
                onCheckedChange = onCoverOffsetChange,
            )

            HorizontalDivider(color = ReaderColors.DarkSurfaceVariant)

            SettingSectionTitle(text = stringResource(Res.string.reader_setting_fit_mode))
            ChipRow {
                ReaderChip(
                    selected = settings.fitMode == FitMode.SCREEN,
                    label = stringResource(Res.string.reader_fit_screen),
                    onClick = { onFitModeChange(FitMode.SCREEN) },
                )
                ReaderChip(
                    selected = settings.fitMode == FitMode.WIDTH,
                    label = stringResource(Res.string.reader_fit_width),
                    onClick = { onFitModeChange(FitMode.WIDTH) },
                )
                ReaderChip(
                    selected = settings.fitMode == FitMode.HEIGHT,
                    label = stringResource(Res.string.reader_fit_height),
                    onClick = { onFitModeChange(FitMode.HEIGHT) },
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SettingSectionTitle(text = stringResource(Res.string.reader_setting_guided_view))
                Text(
                    text = stringResource(
                        if (isVertical) Res.string.reader_guided_view_vertical_hint else Res.string.reader_guided_view_desc,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = ReaderColors.TextMuted,
                )
                ChipRow {
                    ReaderChip(
                        selected = settings.guidedViewMode == GuidedViewMode.OFF,
                        enabled = !isVertical,
                        label = stringResource(Res.string.reader_guided_view_off),
                        onClick = { onGuidedViewModeChange(GuidedViewMode.OFF) },
                    )
                    ReaderChip(
                        selected = settings.guidedViewMode == GuidedViewMode.PANEL,
                        enabled = !isVertical,
                        label = stringResource(Res.string.reader_guided_view_panel),
                        onClick = { onGuidedViewModeChange(GuidedViewMode.PANEL) },
                    )
                }
            }

            SettingToggleRow(
                title = stringResource(Res.string.reader_setting_guided_spotlight),
                subtitle = stringResource(Res.string.reader_setting_guided_spotlight_desc),
                checked = settings.guidedSpotlight,
                enabled = settings.isGuidedViewActive,
                onCheckedChange = onGuidedSpotlightChange,
            )

            SettingSectionTitle(text = stringResource(Res.string.reader_setting_background))
            ChipRow {
                ReaderChip(
                    selected = settings.background == ReaderBackground.PURE_BLACK,
                    label = stringResource(Res.string.reader_bg_pure_black),
                    onClick = { onBackgroundChange(ReaderBackground.PURE_BLACK) },
                )
                ReaderChip(
                    selected = settings.background == ReaderBackground.DARK_BG,
                    label = stringResource(Res.string.reader_bg_obsidian),
                    onClick = { onBackgroundChange(ReaderBackground.DARK_BG) },
                )
            }

            SettingSectionTitle(text = stringResource(Res.string.reader_setting_screen_timeout))
            ChipRow {
                ReaderScreenTimeout.entries.forEach { option ->
                    ReaderChip(
                        selected = settings.screenTimeout == option,
                        label = stringResource(
                            when (option) {
                                ReaderScreenTimeout.SYSTEM_DEFAULT -> Res.string.reader_screen_timeout_system
                                ReaderScreenTimeout.TWO_MINUTES -> Res.string.reader_screen_timeout_2m
                                ReaderScreenTimeout.FIVE_MINUTES -> Res.string.reader_screen_timeout_5m
                                ReaderScreenTimeout.TEN_MINUTES -> Res.string.reader_screen_timeout_10m
                                ReaderScreenTimeout.NEVER -> Res.string.reader_screen_timeout_never
                            },
                        ),
                        onClick = { onScreenTimeoutChange(option) },
                    )
                }
            }

            HorizontalDivider(color = ReaderColors.DarkSurfaceVariant)

            SettingToggleRow(
                title = stringResource(Res.string.reader_setting_volume_keys),
                subtitle = stringResource(Res.string.reader_setting_volume_keys_desc),
                checked = settings.volumeKeysEnabled,
                enabled = true,
                onCheckedChange = onVolumeKeysChange,
            )

            SettingToggleRow(
                title = stringResource(Res.string.reader_setting_page_counter),
                subtitle = stringResource(Res.string.reader_setting_page_counter_desc),
                checked = settings.showPageCounterWhenHudHidden,
                enabled = true,
                onCheckedChange = onShowPageCounterChange,
            )

            HorizontalDivider(color = ReaderColors.DarkSurfaceVariant)

            SettingToggleRow(
                title = stringResource(Res.string.reader_setting_auto_crop),
                subtitle = stringResource(Res.string.reader_setting_auto_crop_desc),
                checked = settings.autoCropMargins,
                enabled = true,
                onCheckedChange = onAutoCropMarginsChange,
            )

            SettingToggleRow(
                title = stringResource(Res.string.reader_setting_custom_brightness),
                subtitle = stringResource(Res.string.reader_setting_custom_brightness_desc),
                checked = settings.customBrightnessEnabled,
                enabled = true,
                onCheckedChange = onCustomBrightnessEnabledChange,
            )

            if (settings.customBrightnessEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SettingSectionTitle(text = stringResource(Res.string.reader_setting_custom_brightness))
                        Text(
                            text = stringResource(
                                Res.string.reader_setting_brightness_value,
                                (settings.customBrightness * 100f).roundToInt(),
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = ReaderColors.RuneCyan,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    ValueSlider(
                        value = settings.customBrightness,
                        onValueChange = onCustomBrightnessChange,
                        valueRange = MIN_CUSTOM_BRIGHTNESS..MAX_CUSTOM_BRIGHTNESS,
                        colors = SliderDefaults.colors(
                            thumbColor = ReaderColors.RuneCyan,
                            activeTrackColor = ReaderColors.RuneCyan,
                            inactiveTrackColor = ReaderColors.DarkSurfaceVariant,
                        ),
                    )
                }
            }

            SettingSectionTitle(text = stringResource(Res.string.reader_setting_color_filter))
            ChipRow {
                ReaderColorFilter.entries.forEach { filter ->
                    ReaderChip(
                        selected = settings.colorFilter == filter,
                        label = stringResource(
                            when (filter) {
                                ReaderColorFilter.NONE -> Res.string.reader_color_filter_none
                                ReaderColorFilter.GRAYSCALE -> Res.string.reader_color_filter_grayscale
                                ReaderColorFilter.E_INK_HIGH_CONTRAST -> Res.string.reader_color_filter_eink
                                ReaderColorFilter.INVERT -> Res.string.reader_color_filter_invert
                                ReaderColorFilter.SEPIA -> Res.string.reader_color_filter_sepia
                            },
                        ),
                        onClick = { onColorFilterChange(filter) },
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SettingSectionTitle(text = stringResource(Res.string.reader_setting_contrast))
                    Text(
                        text = stringResource(
                            Res.string.reader_setting_contrast_value,
                            (settings.contrast * 100f).roundToInt(),
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = ReaderColors.RuneCyan,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                ValueSlider(
                    value = settings.contrast,
                    onValueChange = onContrastChange,
                    valueRange = MIN_READER_CONTRAST..MAX_READER_CONTRAST,
                    colors = SliderDefaults.colors(
                        thumbColor = ReaderColors.RuneCyan,
                        activeTrackColor = ReaderColors.RuneCyan,
                        inactiveTrackColor = ReaderColors.DarkSurfaceVariant,
                    ),
                )
            }

            HorizontalDivider(color = ReaderColors.DarkSurfaceVariant)

            SettingSectionTitle(text = stringResource(Res.string.reader_setting_tap_zones))
            ChipRow {
                TapZoneLayout.entries.forEach { layout ->
                    ReaderChip(
                        selected = settings.tapZoneLayout == layout,
                        enabled = !isVertical,
                        label = stringResource(
                            when (layout) {
                                TapZoneLayout.DEFAULT -> Res.string.reader_tap_zone_default
                                TapZoneLayout.L_SHAPED -> Res.string.reader_tap_zone_l_shaped
                                TapZoneLayout.KINDLE -> Res.string.reader_tap_zone_kindle
                                TapZoneLayout.EDGE -> Res.string.reader_tap_zone_edge
                                TapZoneLayout.DISABLED -> Res.string.reader_tap_zone_disabled
                            },
                        ),
                        onClick = { onTapZoneLayoutChange(layout) },
                    )
                }
            }

            SettingToggleRow(
                title = stringResource(Res.string.reader_setting_invert_tap_zones),
                subtitle = stringResource(Res.string.reader_setting_invert_tap_zones_desc),
                checked = settings.invertTapZones,
                enabled = !isVertical && settings.tapZoneLayout != TapZoneLayout.DISABLED,
                onCheckedChange = onInvertTapZonesChange,
            )
        }
    }
}

@Composable
private fun SettingSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = ReaderColors.TextSecondary,
    )
}

@Composable
private fun ChipRow(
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
private fun ReaderChip(
    selected: Boolean,
    label: String,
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
            color = if (selected) ReaderColors.RuneCyan else ReaderColors.DarkSurfaceVariant,
        ),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = ReaderColors.DarkBg,
            labelColor = ReaderColors.TextPrimary,
            selectedContainerColor = ReaderColors.RuneCyan.copy(alpha = 0.18f),
            selectedLabelColor = ReaderColors.RuneCyan,
            disabledContainerColor = ReaderColors.DarkBg.copy(alpha = 0.5f),
            disabledLabelColor = ReaderColors.TextMuted,
        ),
    )
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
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
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) ReaderColors.TextPrimary else ReaderColors.TextMuted,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (enabled) ReaderColors.TextSecondary else ReaderColors.TextMuted,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF082F49),
                checkedTrackColor = ReaderColors.RuneCyan,
                uncheckedThumbColor = ReaderColors.TextSecondary,
                uncheckedTrackColor = ReaderColors.DarkSurfaceVariant,
            ),
        )
    }
}
