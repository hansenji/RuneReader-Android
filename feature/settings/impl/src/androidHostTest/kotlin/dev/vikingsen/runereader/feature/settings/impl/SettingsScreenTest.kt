package dev.vikingsen.runereader.feature.settings.impl

import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

import dev.vikingsen.runereader.feature.settings.impl.resources.*

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.OfflineStorageStats
import dev.vikingsen.runereader.core.model.PinnedChapterSummary
import dev.vikingsen.runereader.core.model.ReaderScreenTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SettingsScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun authenticatedExpiredSessionShowsWarningAndTriggersActions() {
        var reauthClicked = false
        var syncClicked = false
        var disconnectClicked = false

        composeRule.setContent {
            MaterialTheme {
                SettingsScreen(
                    uiState = SettingsUiState(
                        authState = AuthState.Authenticated(
                            serverUrl = "https://example.invalid",
                            username = "reader_one",
                            sessionExpired = true,
                        ),
                    ),
                    onSyncProgressNow = { syncClicked = true },
                    onReauthenticateClick = { reauthClicked = true },
                    onSwitchServerClick = {},
                    onConnectServerClick = {},
                    onRequestDisconnect = { disconnectClicked = true },
                    onDismissDisconnectDialog = {},
                    onConfirmDisconnect = {},
                    onReaderModeSelected = {},
                    onFitModeSelected = {},
                    onDoublePageModeSelected = {},
                    onCoverOffsetChanged = {},
                    onVolumeKeysChanged = {},
                    onReaderBackgroundSelected = {},
                    onShowPageCounterChanged = {},
                    onPrefetchScopeSelected = {},
                    onPrefetchWifiOnlyChanged = {},
                    onPrefetchCacheLimitSelected = {},
                    onClearPrefetchCache = {},
                    onRemovePinnedChapter = {},
                    onCancelChapterDownload = {},
                    onStatusMessageConsumed = {},
                )
            }
        }

        composeRule.onNodeWithText("reader_one").assertIsDisplayed()
        composeRule.onNodeWithText("https://example.invalid").assertIsDisplayed()
        composeRule.onNodeWithText(runBlocking { getString(Res.string.settings_account_session_expired) }).assertIsDisplayed()

        composeRule.onNodeWithText(runBlocking { getString(Res.string.settings_action_reauthenticate) }).performClick()
        composeRule.onNodeWithText(runBlocking { getString(Res.string.settings_action_sync_progress) }).performClick()
        composeRule.onNodeWithText(runBlocking { getString(Res.string.settings_action_disconnect) }).performClick()

        assertTrue(reauthClicked)
        assertTrue(syncClicked)
        assertTrue(disconnectClicked)
    }

    @Test
    fun localOnlyModeShowsConnectServerAction() {
        var connectClicked = false

        composeRule.setContent {
            MaterialTheme {
                SettingsScreen(
                    uiState = SettingsUiState(authState = AuthState.LocalOnly),
                    onSyncProgressNow = {},
                    onReauthenticateClick = {},
                    onSwitchServerClick = {},
                    onConnectServerClick = { connectClicked = true },
                    onRequestDisconnect = {},
                    onDismissDisconnectDialog = {},
                    onConfirmDisconnect = {},
                    onReaderModeSelected = {},
                    onFitModeSelected = {},
                    onDoublePageModeSelected = {},
                    onCoverOffsetChanged = {},
                    onVolumeKeysChanged = {},
                    onReaderBackgroundSelected = {},
                    onShowPageCounterChanged = {},
                    onPrefetchScopeSelected = {},
                    onPrefetchWifiOnlyChanged = {},
                    onPrefetchCacheLimitSelected = {},
                    onClearPrefetchCache = {},
                    onRemovePinnedChapter = {},
                    onCancelChapterDownload = {},
                    onStatusMessageConsumed = {},
                )
            }
        }

        composeRule.onNodeWithText(runBlocking { getString(Res.string.settings_action_connect_server) }).performClick()
        assertTrue(connectClicked)
    }

    @Test
    fun pinnedChaptersRenderAndTriggerRemoveOrCancel() {
        val removedIds = mutableListOf<Int>()
        val cancelledIds = mutableListOf<Int>()

        composeRule.setContent {
            MaterialTheme {
                SettingsScreen(
                    uiState = SettingsUiState(
                        authState = AuthState.LocalOnly,
                        storageStats = OfflineStorageStats(
                            pinnedBytes = 2_097_152L,
                            prefetchBytes = 524_288L,
                            pinnedChapterCount = 2,
                            prefetchCacheLimitMb = 512,
                        ),
                        pinnedChapters = listOf(
                            PinnedChapterSummary(
                                chapterId = 11,
                                seriesId = 1,
                                volumeId = 1,
                                seriesName = "Comic Alpha",
                                chapterTitle = "Issue 1",
                                totalPages = 20,
                                downloadedPages = 20,
                                totalBytes = 1_048_576L,
                                status = DownloadStatus.DOWNLOADED,
                            ),
                            PinnedChapterSummary(
                                chapterId = 12,
                                seriesId = 1,
                                volumeId = 1,
                                seriesName = "Comic Beta",
                                chapterTitle = "Issue 2",
                                totalPages = 20,
                                downloadedPages = 5,
                                totalBytes = 1_048_576L,
                                status = DownloadStatus.DOWNLOADING,
                            ),
                        ),
                    ),
                    onSyncProgressNow = {},
                    onReauthenticateClick = {},
                    onSwitchServerClick = {},
                    onConnectServerClick = {},
                    onRequestDisconnect = {},
                    onDismissDisconnectDialog = {},
                    onConfirmDisconnect = {},
                    onReaderModeSelected = {},
                    onFitModeSelected = {},
                    onDoublePageModeSelected = {},
                    onCoverOffsetChanged = {},
                    onVolumeKeysChanged = {},
                    onReaderBackgroundSelected = {},
                    onShowPageCounterChanged = {},
                    onPrefetchScopeSelected = {},
                    onPrefetchWifiOnlyChanged = {},
                    onPrefetchCacheLimitSelected = {},
                    onClearPrefetchCache = {},
                    onRemovePinnedChapter = { removedIds += it },
                    onCancelChapterDownload = { cancelledIds += it },
                    onStatusMessageConsumed = {},
                )
            }
        }

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Comic Alpha"))
        composeRule.onNodeWithText("Comic Alpha").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(runBlocking { getString(Res.string.settings_cd_remove_download) })
            .performClick()

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Comic Beta"))
        composeRule.onNodeWithText("Comic Beta").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(runBlocking { getString(Res.string.settings_cd_cancel_download) })
            .performClick()

        assertEquals(listOf(11), removedIds)
        assertEquals(listOf(12), cancelledIds)
    }

    @Test
    fun selectingScreenTimeoutPresetTriggersCallback() {
        val selectedTimeouts = mutableListOf<ReaderScreenTimeout>()

        composeRule.setContent {
            MaterialTheme {
                SettingsScreen(
                    uiState = SettingsUiState(authState = AuthState.LocalOnly),
                    onSyncProgressNow = {},
                    onReauthenticateClick = {},
                    onSwitchServerClick = {},
                    onConnectServerClick = {},
                    onRequestDisconnect = {},
                    onDismissDisconnectDialog = {},
                    onConfirmDisconnect = {},
                    onReaderModeSelected = {},
                    onFitModeSelected = {},
                    onDoublePageModeSelected = {},
                    onCoverOffsetChanged = {},
                    onVolumeKeysChanged = {},
                    onReaderBackgroundSelected = {},
                    onReaderScreenTimeoutSelected = { selectedTimeouts += it },
                    onShowPageCounterChanged = {},
                    onPrefetchScopeSelected = {},
                    onPrefetchWifiOnlyChanged = {},
                    onPrefetchCacheLimitSelected = {},
                    onClearPrefetchCache = {},
                    onRemovePinnedChapter = {},
                    onCancelChapterDownload = {},
                    onStatusMessageConsumed = {},
                )
            }
        }

        val timeoutLabel = runBlocking { getString(Res.string.settings_reader_screen_timeout_5m) }
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(timeoutLabel))
        composeRule.onNodeWithText(timeoutLabel).performClick()

        assertEquals(listOf(ReaderScreenTimeout.FIVE_MINUTES), selectedTimeouts)
    }

    @Test
    fun togglingDownloadsWifiOnlyTriggersIndependentCallback() {
        val downloadsWifiValues = mutableListOf<Boolean>()
        val prefetchWifiValues = mutableListOf<Boolean>()

        composeRule.setContent {
            MaterialTheme {
                SettingsScreen(
                    uiState = SettingsUiState(authState = AuthState.LocalOnly),
                    onSyncProgressNow = {},
                    onReauthenticateClick = {},
                    onSwitchServerClick = {},
                    onConnectServerClick = {},
                    onRequestDisconnect = {},
                    onDismissDisconnectDialog = {},
                    onConfirmDisconnect = {},
                    onReaderModeSelected = {},
                    onFitModeSelected = {},
                    onDoublePageModeSelected = {},
                    onCoverOffsetChanged = {},
                    onVolumeKeysChanged = {},
                    onReaderBackgroundSelected = {},
                    onShowPageCounterChanged = {},
                    onPrefetchScopeSelected = {},
                    onPrefetchWifiOnlyChanged = { prefetchWifiValues += it },
                    onDownloadsWifiOnlyChanged = { downloadsWifiValues += it },
                    onPrefetchCacheLimitSelected = {},
                    onClearPrefetchCache = {},
                    onRemovePinnedChapter = {},
                    onCancelChapterDownload = {},
                    onStatusMessageConsumed = {},
                )
            }
        }

        val downloadsTitle = runBlocking { getString(Res.string.settings_downloads_wifi_only_title) }
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(downloadsTitle))
        composeRule.onNodeWithContentDescription(downloadsTitle).performClick()

        assertEquals(listOf(true), downloadsWifiValues)
        assertEquals(emptyList<Boolean>(), prefetchWifiValues)
    }
}
