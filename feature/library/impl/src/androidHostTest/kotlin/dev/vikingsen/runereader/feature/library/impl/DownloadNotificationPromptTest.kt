package dev.vikingsen.runereader.feature.library.impl

import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

import dev.vikingsen.runereader.feature.library.impl.resources.*

import android.content.Context
import android.os.Build
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.vikingsen.runereader.feature.library.impl.ui.components.rememberDownloadWithNotificationPrompt
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DownloadNotificationPromptTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun android13FirstDownload_allowRequestsPermissionMarksPromptedAndStartsDownloadOnce() {
        var hasPrompted by mutableStateOf<Boolean?>(false)
        var markPromptedCount = 0
        var permissionRequestCount = 0
        var downloadCount = 0

        composeRule.setContent {
            MaterialTheme {
                val runDownload = rememberDownloadWithNotificationPrompt(
                    hasPrompted = hasPrompted,
                    onMarkPrompted = {
                        markPromptedCount++
                        hasPrompted = true
                    },
                    sdkInt = Build.VERSION_CODES.TIRAMISU,
                    isPermissionGranted = { false },
                    requestPermission = { onResult ->
                        permissionRequestCount++
                        onResult(true)
                    },
                )
                Button(onClick = { runDownload { downloadCount++ } }) {
                    Text("Start Download")
                }
            }
        }

        composeRule.onNodeWithText("Start Download").performClick()
        composeRule.onNodeWithText(runBlocking { getString(Res.string.download_notifications_dialog_title) })
            .assertIsDisplayed()
        assertEquals(0, downloadCount)

        composeRule.onNodeWithText(runBlocking { getString(Res.string.download_notifications_dialog_allow) })
            .performClick()

        assertEquals(1, markPromptedCount)
        assertEquals(1, permissionRequestCount)
        assertEquals(1, downloadCount)

        // Subsequent downloads bypass the dialog and start immediately.
        composeRule.onNodeWithText("Start Download").performClick()
        assertEquals(1, markPromptedCount)
        assertEquals(1, permissionRequestCount)
        assertEquals(2, downloadCount)
    }

    @Test
    fun android13FirstDownload_notNowSkipsSystemPromptMarksPromptedAndStartsDownload() {
        var hasPrompted by mutableStateOf<Boolean?>(false)
        var markPromptedCount = 0
        var permissionRequestCount = 0
        var downloadCount = 0

        composeRule.setContent {
            MaterialTheme {
                val runDownload = rememberDownloadWithNotificationPrompt(
                    hasPrompted = hasPrompted,
                    onMarkPrompted = {
                        markPromptedCount++
                        hasPrompted = true
                    },
                    sdkInt = Build.VERSION_CODES.TIRAMISU,
                    isPermissionGranted = { false },
                    requestPermission = { onResult ->
                        permissionRequestCount++
                        onResult(false)
                    },
                )
                Button(onClick = { runDownload { downloadCount++ } }) {
                    Text("Start Download")
                }
            }
        }

        composeRule.onNodeWithText("Start Download").performClick()
        composeRule.onNodeWithText(runBlocking { getString(Res.string.download_notifications_dialog_not_now) })
            .performClick()

        assertEquals(1, markPromptedCount)
        assertEquals(0, permissionRequestCount)
        assertEquals(1, downloadCount)
    }

    @Test
    fun skipsPromptBelowAndroid13OrWhenAlreadyGrantedOrAlreadyPrompted() {
        var downloadCount = 0
        var markPromptedCount = 0

        composeRule.setContent {
            MaterialTheme {
                val preTiramisu = rememberDownloadWithNotificationPrompt(
                    hasPrompted = false,
                    onMarkPrompted = { markPromptedCount++ },
                    sdkInt = Build.VERSION_CODES.S_V2,
                    isPermissionGranted = { false },
                )
                val alreadyGranted = rememberDownloadWithNotificationPrompt(
                    hasPrompted = false,
                    onMarkPrompted = { markPromptedCount++ },
                    sdkInt = Build.VERSION_CODES.TIRAMISU,
                    isPermissionGranted = { true },
                )
                val alreadyPrompted = rememberDownloadWithNotificationPrompt(
                    hasPrompted = true,
                    onMarkPrompted = { markPromptedCount++ },
                    sdkInt = Build.VERSION_CODES.TIRAMISU,
                    isPermissionGranted = { false },
                )
                Button(onClick = { preTiramisu { downloadCount++ } }) { Text("Pre33") }
                Button(onClick = { alreadyGranted { downloadCount++ } }) { Text("Granted") }
                Button(onClick = { alreadyPrompted { downloadCount++ } }) { Text("Prompted") }
            }
        }

        composeRule.onNodeWithText("Pre33").performClick()
        composeRule.onNodeWithText("Granted").performClick()
        composeRule.onNodeWithText("Prompted").performClick()

        assertEquals(3, downloadCount)
        assertEquals(0, markPromptedCount)
    }
}
