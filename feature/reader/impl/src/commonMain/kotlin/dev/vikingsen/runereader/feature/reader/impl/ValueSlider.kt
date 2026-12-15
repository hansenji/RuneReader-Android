package dev.vikingsen.runereader.feature.reader.impl

import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/**
 * Value-driven wrapper over the state-based Material 3 [Slider], which replaces the deprecated
 * `Slider(value, onValueChange, ...)` overload. [value] stays the source of truth; drags are reported
 * through [onValueChange].
 */
@Composable
internal fun ValueSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    onValueChangeFinished: (() -> Unit)? = null,
    colors: SliderColors = SliderDefaults.colors(),
) {
    val state = remember(valueRange) { SliderState(value = value, trackRange = valueRange) }
    // With an onValueChange callback the state no longer updates itself, so mirror the caller's value.
    SideEffect {
        if (state.value != value) state.value = value
    }
    Slider(
        state = state,
        onValueChange = { next ->
            state.value = next
            onValueChange(next)
        },
        modifier = modifier,
        onValueChangeFinished = onValueChangeFinished,
        colors = colors,
    )
}
