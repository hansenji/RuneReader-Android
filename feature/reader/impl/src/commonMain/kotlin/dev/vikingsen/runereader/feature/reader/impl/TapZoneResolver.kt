package dev.vikingsen.runereader.feature.reader.impl

import dev.vikingsen.runereader.core.model.TapZoneLayout

internal enum class TapZoneAction {
    PREVIOUS_PAGE,
    NEXT_PAGE,
    TOGGLE_HUD,
}

internal fun resolveTapZone(
    normalizedX: Float,
    normalizedY: Float,
    layout: TapZoneLayout,
    isRtl: Boolean = false,
    invert: Boolean = false,
): TapZoneAction {
    val x = normalizedX.coerceIn(0f, 1f)
    val y = normalizedY.coerceIn(0f, 1f)

    val baseAction = when (layout) {
        TapZoneLayout.DEFAULT -> when {
            x < 0.25f -> if (isRtl) TapZoneAction.NEXT_PAGE else TapZoneAction.PREVIOUS_PAGE
            x > 0.75f -> if (isRtl) TapZoneAction.PREVIOUS_PAGE else TapZoneAction.NEXT_PAGE
            else -> TapZoneAction.TOGGLE_HUD
        }
        TapZoneLayout.EDGE -> when {
            x < 0.20f -> if (isRtl) TapZoneAction.NEXT_PAGE else TapZoneAction.PREVIOUS_PAGE
            x > 0.80f -> if (isRtl) TapZoneAction.PREVIOUS_PAGE else TapZoneAction.NEXT_PAGE
            else -> TapZoneAction.TOGGLE_HUD
        }
        TapZoneLayout.L_SHAPED -> when {
            y < 0.25f -> TapZoneAction.PREVIOUS_PAGE
            y >= 0.75f -> TapZoneAction.NEXT_PAGE
            x < 0.25f -> TapZoneAction.PREVIOUS_PAGE
            x > 0.75f -> TapZoneAction.NEXT_PAGE
            else -> TapZoneAction.TOGGLE_HUD
        }
        TapZoneLayout.KINDLE -> when {
            y < 0.20f && x in 0.20f..0.80f -> TapZoneAction.TOGGLE_HUD
            x < 0.20f -> TapZoneAction.PREVIOUS_PAGE
            else -> TapZoneAction.NEXT_PAGE
        }
        TapZoneLayout.DISABLED -> TapZoneAction.TOGGLE_HUD
    }

    if (!invert) return baseAction
    return when (baseAction) {
        TapZoneAction.PREVIOUS_PAGE -> TapZoneAction.NEXT_PAGE
        TapZoneAction.NEXT_PAGE -> TapZoneAction.PREVIOUS_PAGE
        TapZoneAction.TOGGLE_HUD -> TapZoneAction.TOGGLE_HUD
    }
}
