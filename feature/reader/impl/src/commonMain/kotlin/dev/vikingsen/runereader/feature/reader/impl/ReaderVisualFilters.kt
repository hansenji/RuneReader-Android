package dev.vikingsen.runereader.feature.reader.impl

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import dev.vikingsen.runereader.core.model.ReaderColorFilter
import kotlin.math.abs

internal const val MIN_CUSTOM_BRIGHTNESS = -0.75f
internal const val MAX_CUSTOM_BRIGHTNESS = 1.0f
internal const val MIN_READER_CONTRAST = 0.5f
internal const val MAX_READER_CONTRAST = 2.0f

private const val E_INK_BASE_CONTRAST = 1.35f

internal fun buildReaderColorMatrix(
    filter: ReaderColorFilter,
    contrast: Float = 1.0f,
): ColorMatrix? {
    val clampedContrast = contrast.coerceIn(MIN_READER_CONTRAST, MAX_READER_CONTRAST)
    if (filter == ReaderColorFilter.NONE && abs(clampedContrast - 1.0f) < 0.01f) {
        return null
    }

    val matrix = ColorMatrix()
    when (filter) {
        ReaderColorFilter.NONE -> Unit
        ReaderColorFilter.GRAYSCALE -> {
            matrix.setToSaturation(0f)
        }
        ReaderColorFilter.E_INK_HIGH_CONTRAST -> {
            matrix.setToSaturation(0f)
            matrix.timesAssign(contrastMatrix(E_INK_BASE_CONTRAST))
        }
        ReaderColorFilter.INVERT -> {
            matrix.set(
                ColorMatrix(
                    floatArrayOf(
                        -1f, 0f, 0f, 0f, 255f,
                        0f, -1f, 0f, 0f, 255f,
                        0f, 0f, -1f, 0f, 255f,
                        0f, 0f, 0f, 1f, 0f,
                    ),
                ),
            )
        }
        ReaderColorFilter.SEPIA -> {
            matrix.set(
                ColorMatrix(
                    floatArrayOf(
                        0.393f, 0.769f, 0.189f, 0f, 0f,
                        0.349f, 0.686f, 0.168f, 0f, 0f,
                        0.272f, 0.534f, 0.131f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f,
                    ),
                ),
            )
        }
    }

    if (abs(clampedContrast - 1.0f) >= 0.01f) {
        matrix.timesAssign(contrastMatrix(clampedContrast))
    }

    return matrix
}

internal fun buildReaderColorFilter(
    filter: ReaderColorFilter,
    contrast: Float = 1.0f,
): ColorFilter? = buildReaderColorMatrix(filter, contrast)?.let { ColorFilter.colorMatrix(it) }

private fun contrastMatrix(scale: Float): ColorMatrix {
    val translate = 128f * (1f - scale)
    return ColorMatrix(
        floatArrayOf(
            scale, 0f, 0f, 0f, translate,
            0f, scale, 0f, 0f, translate,
            0f, 0f, scale, 0f, translate,
            0f, 0f, 0f, 1f, 0f,
        ),
    )
}

internal fun Modifier.applyReaderColorFilter(colorFilter: ColorFilter?): Modifier {
    if (colorFilter == null) return this
    return this.drawWithContent {
        val paint = Paint().apply { this.colorFilter = colorFilter }
        drawContext.canvas.saveLayer(size.toRect(), paint)
        drawContent()
        drawContext.canvas.restore()
    }
}

internal fun computeBrightnessDimAlpha(
    enabled: Boolean,
    brightness: Float,
    hardwareBrightnessSupported: Boolean,
): Float {
    if (!enabled) return 0f
    val clamped = brightness.coerceIn(MIN_CUSTOM_BRIGHTNESS, MAX_CUSTOM_BRIGHTNESS)
    return if (hardwareBrightnessSupported) {
        if (clamped < 0f) (-clamped).coerceIn(0f, 0.75f) else 0f
    } else {
        ((1f - clamped) * 0.43f).coerceIn(0f, 0.75f)
    }
}
