package dev.vikingsen.runereader.theme

import androidx.compose.material3.darkColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ThemeTest {

    @Test
    fun darkColorScheme_overridesMaterialDefaultContainers() {
        val defaults = darkColorScheme()

        assertNotEquals(defaults.primaryContainer, RuneReaderDarkColorScheme.primaryContainer)
        assertNotEquals(defaults.onPrimaryContainer, RuneReaderDarkColorScheme.onPrimaryContainer)
        assertNotEquals(defaults.secondaryContainer, RuneReaderDarkColorScheme.secondaryContainer)
        assertNotEquals(defaults.onSecondaryContainer, RuneReaderDarkColorScheme.onSecondaryContainer)
        assertNotEquals(defaults.tertiaryContainer, RuneReaderDarkColorScheme.tertiaryContainer)
        assertNotEquals(defaults.onTertiaryContainer, RuneReaderDarkColorScheme.onTertiaryContainer)
        assertNotEquals(defaults.errorContainer, RuneReaderDarkColorScheme.errorContainer)
        assertNotEquals(defaults.onErrorContainer, RuneReaderDarkColorScheme.onErrorContainer)
        assertNotEquals(defaults.outlineVariant, RuneReaderDarkColorScheme.outlineVariant)
        assertEquals(RuneCyan, RuneReaderDarkColorScheme.onSecondaryContainer)
    }
}
