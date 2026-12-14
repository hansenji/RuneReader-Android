package dev.vikingsen.runereader.feature.reader.impl

import dev.vikingsen.runereader.core.model.ReaderColorFilter
import dev.vikingsen.runereader.core.model.TapZoneLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class VisualReadingEnhancementsTest {

    // ---- TapZoneResolver ----

    @Test
    fun `default tap zones respect LTR and RTL`() {
        assertEquals(TapZoneAction.PREVIOUS_PAGE, resolveTapZone(0.1f, 0.5f, TapZoneLayout.DEFAULT, isRtl = false))
        assertEquals(TapZoneAction.TOGGLE_HUD, resolveTapZone(0.5f, 0.5f, TapZoneLayout.DEFAULT, isRtl = false))
        assertEquals(TapZoneAction.NEXT_PAGE, resolveTapZone(0.9f, 0.5f, TapZoneLayout.DEFAULT, isRtl = false))

        assertEquals(TapZoneAction.NEXT_PAGE, resolveTapZone(0.1f, 0.5f, TapZoneLayout.DEFAULT, isRtl = true))
        assertEquals(TapZoneAction.TOGGLE_HUD, resolveTapZone(0.5f, 0.5f, TapZoneLayout.DEFAULT, isRtl = true))
        assertEquals(TapZoneAction.PREVIOUS_PAGE, resolveTapZone(0.9f, 0.5f, TapZoneLayout.DEFAULT, isRtl = true))
    }

    @Test
    fun `invert tap zones swaps previous and next while preserving HUD`() {
        assertEquals(
            TapZoneAction.NEXT_PAGE,
            resolveTapZone(0.1f, 0.5f, TapZoneLayout.DEFAULT, isRtl = false, invert = true),
        )
        assertEquals(
            TapZoneAction.PREVIOUS_PAGE,
            resolveTapZone(0.9f, 0.5f, TapZoneLayout.DEFAULT, isRtl = false, invert = true),
        )
        assertEquals(
            TapZoneAction.TOGGLE_HUD,
            resolveTapZone(0.5f, 0.5f, TapZoneLayout.DEFAULT, isRtl = false, invert = true),
        )
    }

    @Test
    fun `l-shaped tap zones map top and left to prev, bottom and right to next, center to HUD`() {
        assertEquals(TapZoneAction.PREVIOUS_PAGE, resolveTapZone(0.5f, 0.1f, TapZoneLayout.L_SHAPED))
        assertEquals(TapZoneAction.PREVIOUS_PAGE, resolveTapZone(0.1f, 0.5f, TapZoneLayout.L_SHAPED))
        assertEquals(TapZoneAction.TOGGLE_HUD, resolveTapZone(0.22f, 0.22f, TapZoneLayout.L_SHAPED))
        assertEquals(TapZoneAction.TOGGLE_HUD, resolveTapZone(0.5f, 0.5f, TapZoneLayout.L_SHAPED))
        assertEquals(TapZoneAction.TOGGLE_HUD, resolveTapZone(0.78f, 0.78f, TapZoneLayout.L_SHAPED))
        assertEquals(TapZoneAction.NEXT_PAGE, resolveTapZone(0.9f, 0.5f, TapZoneLayout.L_SHAPED))
        assertEquals(TapZoneAction.NEXT_PAGE, resolveTapZone(0.5f, 0.9f, TapZoneLayout.L_SHAPED))
    }

    @Test
    fun `kindle tap zones map top strip to HUD, left strip to prev, right body to next`() {
        assertEquals(TapZoneAction.TOGGLE_HUD, resolveTapZone(0.1f, 0.22f, TapZoneLayout.KINDLE))
        assertEquals(TapZoneAction.TOGGLE_HUD, resolveTapZone(0.5f, 0.1f, TapZoneLayout.KINDLE))
        assertEquals(TapZoneAction.PREVIOUS_PAGE, resolveTapZone(0.1f, 0.5f, TapZoneLayout.KINDLE))
        assertEquals(TapZoneAction.NEXT_PAGE, resolveTapZone(0.5f, 0.5f, TapZoneLayout.KINDLE))
        assertEquals(TapZoneAction.NEXT_PAGE, resolveTapZone(0.9f, 0.9f, TapZoneLayout.KINDLE))
    }

    @Test
    fun `edge tap zones use 20 percent edges`() {
        assertEquals(TapZoneAction.PREVIOUS_PAGE, resolveTapZone(0.15f, 0.5f, TapZoneLayout.EDGE))
        assertEquals(TapZoneAction.TOGGLE_HUD, resolveTapZone(0.22f, 0.5f, TapZoneLayout.EDGE))
        assertEquals(TapZoneAction.TOGGLE_HUD, resolveTapZone(0.78f, 0.5f, TapZoneLayout.EDGE))
        assertEquals(TapZoneAction.NEXT_PAGE, resolveTapZone(0.85f, 0.5f, TapZoneLayout.EDGE))
    }

    @Test
    fun `disabled tap zones always toggle HUD`() {
        assertEquals(TapZoneAction.TOGGLE_HUD, resolveTapZone(0.05f, 0.5f, TapZoneLayout.DISABLED))
        assertEquals(TapZoneAction.TOGGLE_HUD, resolveTapZone(0.95f, 0.5f, TapZoneLayout.DISABLED))
        assertEquals(TapZoneAction.TOGGLE_HUD, resolveTapZone(0.95f, 0.5f, TapZoneLayout.DISABLED, invert = true))
    }

    // ---- Color Filter & Contrast ----

    @Test
    fun `color filter is null when NONE and neutral contrast`() {
        assertNull(buildReaderColorMatrix(ReaderColorFilter.NONE, 1.0f))
        assertNull(buildReaderColorFilter(ReaderColorFilter.NONE, 1.0f))
    }

    @Test
    fun `color filter is non-null for every active filter or non-neutral contrast`() {
        assertNotNull(buildReaderColorMatrix(ReaderColorFilter.NONE, 1.4f))
        assertNotNull(buildReaderColorMatrix(ReaderColorFilter.GRAYSCALE, 1.0f))
        assertNotNull(buildReaderColorMatrix(ReaderColorFilter.E_INK_HIGH_CONTRAST, 1.0f))
        assertNotNull(buildReaderColorMatrix(ReaderColorFilter.SEPIA, 1.0f))

        val invert = buildReaderColorMatrix(ReaderColorFilter.INVERT, 1.0f)
        assertNotNull(invert)
        assertEquals(-1f, invert!!.values[0], 0.001f)
        assertEquals(255f, invert.values[4], 0.001f)
    }

    // ---- Brightness Dim Alpha ----

    @Test
    fun `brightness dim alpha behaves properly for hardware and software modes`() {
        assertEquals(0f, computeBrightnessDimAlpha(enabled = false, brightness = -0.5f, hardwareBrightnessSupported = true), 0.001f)
        assertEquals(0f, computeBrightnessDimAlpha(enabled = true, brightness = 0.6f, hardwareBrightnessSupported = true), 0.001f)
        assertEquals(0.5f, computeBrightnessDimAlpha(enabled = true, brightness = -0.5f, hardwareBrightnessSupported = true), 0.001f)
        assertEquals(0.75f, computeBrightnessDimAlpha(enabled = true, brightness = -0.9f, hardwareBrightnessSupported = true), 0.001f)

        // Software dimming (Desktop JVM)
        assertEquals(0f, computeBrightnessDimAlpha(enabled = true, brightness = 1.0f, hardwareBrightnessSupported = false), 0.001f)
        assertEquals(0.43f, computeBrightnessDimAlpha(enabled = true, brightness = 0.0f, hardwareBrightnessSupported = false), 0.01f)
        assertEquals(0.75f, computeBrightnessDimAlpha(enabled = true, brightness = -0.75f, hardwareBrightnessSupported = false), 0.01f)
    }
}
