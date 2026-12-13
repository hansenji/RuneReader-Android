package dev.vikingsen.runereader.core.preferences

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.FitMode
import dev.vikingsen.runereader.core.model.PrefetchScope
import dev.vikingsen.runereader.core.model.ReaderBackground
import dev.vikingsen.runereader.core.model.ReaderColorFilter
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.model.ReaderScreenTimeout
import dev.vikingsen.runereader.core.model.TapZoneLayout
import dev.vikingsen.runereader.core.preferences.di.corePreferencesModule
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DataStorePreferencesManagerTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        File(context.filesDir, "app_preferences.json").delete()
    }

    @After
    fun tearDown() {
        stopKoin()
    }

    private fun createManager(): DataStorePreferencesManager =
        DataStorePreferencesManager(
            producePath = { context.filesDir.toOkioPath() / DataStorePreferencesManager.PREFS_FILE_NAME },
        )

    @Test
    fun `initial preferences match defaults`() = runTest {
        val manager = createManager()
        val prefs = manager.getPreferences()

        assertEquals(AppPreferences(), prefs)
        assertNull(manager.getServerUrl())
    }

    @Test
    fun `setSessionMetadata updates serverUrl username and localOnlyMode`() = runTest {
        val manager = createManager()

        manager.setSessionMetadata(
            serverUrl = "https://reader.example.invalid",
            username = "sample_user",
            isLocalOnly = false,
        )

        val prefs = manager.preferencesFlow.first()
        assertEquals("https://reader.example.invalid", prefs.serverUrl)
        assertEquals("https://reader.example.invalid", manager.getServerUrl())
        assertEquals("sample_user", prefs.username)
        assertFalse(prefs.isLocalOnlyMode)

        manager.setSessionMetadata(
            serverUrl = "",
            username = "",
            isLocalOnly = true,
        )
        assertTrue(manager.getPreferences().isLocalOnlyMode)
    }

    @Test
    fun `updatePreferences persists reader and prefetch settings`() = runTest {
        val manager = createManager()

        manager.updatePreferences { current ->
            current.copy(
                selectedLibraryId = 7,
                defaultReaderMode = ReaderMode.RTL,
                defaultFitMode = FitMode.WIDTH,
                defaultDoublePageMode = DoublePageMode.ALWAYS,
                coverOffsetEnabled = false,
                volumeKeysEnabled = true,
                readerBackground = ReaderBackground.DARK_BG,
                readerScreenTimeout = ReaderScreenTimeout.FIVE_MINUTES,
                showPageCounterWhenHudHidden = false,
                autoCropMargins = true,
                customBrightnessEnabled = true,
                customBrightness = -0.25f,
                readerColorFilter = ReaderColorFilter.E_INK_HIGH_CONTRAST,
                readerContrast = 1.4f,
                tapZoneLayout = TapZoneLayout.L_SHAPED,
                invertTapZones = true,
                prefetchScope = PrefetchScope.NEXT_CHAPTER,
                prefetchWifiOnly = false,
                prefetchCacheLimitMb = 1024,
                downloadsWifiOnly = true,
                downloadNotificationPromptShown = true,
            )
        }

        val updated = manager.preferencesFlow.first()
        assertEquals(7, updated.selectedLibraryId)
        assertEquals(ReaderMode.RTL, updated.defaultReaderMode)
        assertEquals(FitMode.WIDTH, updated.defaultFitMode)
        assertEquals(DoublePageMode.ALWAYS, updated.defaultDoublePageMode)
        assertFalse(updated.coverOffsetEnabled)
        assertTrue(updated.volumeKeysEnabled)
        assertEquals(ReaderBackground.DARK_BG, updated.readerBackground)
        assertEquals(ReaderScreenTimeout.FIVE_MINUTES, updated.readerScreenTimeout)
        assertFalse(updated.showPageCounterWhenHudHidden)
        assertTrue(updated.autoCropMargins)
        assertTrue(updated.customBrightnessEnabled)
        assertEquals(-0.25f, updated.customBrightness, 0.001f)
        assertEquals(ReaderColorFilter.E_INK_HIGH_CONTRAST, updated.readerColorFilter)
        assertEquals(1.4f, updated.readerContrast, 0.001f)
        assertEquals(TapZoneLayout.L_SHAPED, updated.tapZoneLayout)
        assertTrue(updated.invertTapZones)
        assertEquals(PrefetchScope.NEXT_CHAPTER, updated.prefetchScope)
        assertFalse(updated.prefetchWifiOnly)
        assertEquals(1024, updated.prefetchCacheLimitMb)
        assertTrue(updated.downloadsWifiOnly)
        assertTrue(updated.downloadNotificationPromptShown)
    }

    @Test
    fun `corrupted preferences file recovers to defaults`() = runTest {
        File(context.filesDir, "app_preferences.json").writeText("{corrupted-json")
        val manager = createManager()

        assertEquals(AppPreferences(), manager.getPreferences())
    }

    @Test
    fun `corePreferencesModule resolves TokenStorage and PreferencesManager`() {
        val koinApp = startKoin {
            androidContext(context)
            modules(corePreferencesModule)
        }
        val tokenStorage = koinApp.koin.get<TokenStorage>()
        val prefsManager = koinApp.koin.get<PreferencesManager>()
        assertNotNull(tokenStorage)
        assertNotNull(prefsManager)
    }
}
