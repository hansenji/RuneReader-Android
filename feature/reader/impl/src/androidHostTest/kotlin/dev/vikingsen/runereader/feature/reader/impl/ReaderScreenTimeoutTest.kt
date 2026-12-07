package dev.vikingsen.runereader.feature.reader.impl

import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createComposeRule
import dev.vikingsen.runereader.core.model.ReaderScreenTimeout
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReaderScreenTimeoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun systemDefaultDoesNotKeepScreenOn() {
        var hostView: View? = null
        val interactions = MutableSharedFlow<Unit>(
            extraBufferCapacity = 1,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )

        composeRule.setContent {
            hostView = LocalView.current
            ReaderScreenTimeoutEffect(
                timeout = ReaderScreenTimeout.SYSTEM_DEFAULT,
                interactionEvents = interactions,
            )
        }
        composeRule.waitForIdle()

        assertFalse(requireNotNull(hostView).keepScreenOn)
    }

    @Test
    fun neverKeepsScreenOnUntilDisposed() {
        var hostView: View? = null
        var mounted by mutableStateOf(true)
        val interactions = MutableSharedFlow<Unit>(
            extraBufferCapacity = 1,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )

        composeRule.setContent {
            hostView = LocalView.current
            if (mounted) {
                ReaderScreenTimeoutEffect(
                    timeout = ReaderScreenTimeout.NEVER,
                    interactionEvents = interactions,
                )
            }
        }
        composeRule.waitForIdle()
        assertTrue(requireNotNull(hostView).keepScreenOn)

        mounted = false
        composeRule.waitForIdle()
        assertFalse(requireNotNull(hostView).keepScreenOn)
    }

    @Test
    fun timedPresetResetsOnInteractionAndReleasesAfterInactivity() {
        var hostView: View? = null
        val interactions = MutableSharedFlow<Unit>(
            extraBufferCapacity = 1,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )

        composeRule.setContent {
            hostView = LocalView.current
            ReaderScreenTimeoutEffect(
                timeout = ReaderScreenTimeout.TWO_MINUTES,
                interactionEvents = interactions,
            )
        }
        composeRule.waitForIdle()
        assertTrue(requireNotNull(hostView).keepScreenOn)

        // Advance 90 seconds (still within 2-minute window) and trigger an interaction
        composeRule.mainClock.advanceTimeBy(90_000L)
        composeRule.waitForIdle()
        assertTrue(requireNotNull(hostView).keepScreenOn)

        interactions.tryEmit(Unit)
        composeRule.waitForIdle()

        // Advance another 90 seconds (180s total, but only 90s since last interaction)
        composeRule.mainClock.advanceTimeBy(90_000L)
        composeRule.waitForIdle()
        assertTrue(requireNotNull(hostView).keepScreenOn)

        // Advance past the 2-minute inactivity threshold (total 125s since last interaction)
        composeRule.mainClock.advanceTimeBy(35_000L)
        composeRule.waitForIdle()
        assertFalse(requireNotNull(hostView).keepScreenOn)

        // A new interaction re-enables keepScreenOn
        interactions.tryEmit(Unit)
        composeRule.waitForIdle()
        assertTrue(requireNotNull(hostView).keepScreenOn)
    }
}
