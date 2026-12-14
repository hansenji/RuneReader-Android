package dev.vikingsen.runereader.feature.home.impl

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.Collection
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.ContinueReadingItem
import dev.vikingsen.runereader.core.model.LocalComic
import dev.vikingsen.runereader.core.model.ReadingList
import dev.vikingsen.runereader.core.model.Series
import dev.vikingsen.runereader.core.model.ServerProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp")
class HomeScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun singleServerAuth() = AuthState.Authenticated(
        profiles = listOf(
            ServerProfile(
                id = "default",
                name = "Home Kavita",
                serverUrl = "https://kavita.example.com",
                username = "reader",
            ),
        ),
        activeServerId = "default",
    )

    @Test
    fun `connected mode renders offline banner sections and invokes item callbacks`() {
        var openedSeries: Pair<String, Int>? = null
        var openedCollection: Triple<String, Int, String>? = null
        var openedReadingList: Triple<String, Int, String>? = null
        var openedLocalId: Long? = null

        val sagaSeries = Series(
            serverId = "default",
            id = 1,
            libraryId = 1,
            name = "Saga",
            format = ContentFormat.ARCHIVE,
            pages = 100,
            pagesRead = 50,
        )
        val uiState = HomeUiState(
            authState = singleServerAuth(),
            isOnline = false,
            continueReading = listOf(
                ContinueReadingItem.KavitaSeries(
                    series = sagaSeries,
                    isDownloaded = false,
                    sourceLabel = null,
                ),
            ),
            onDeck = listOf(sagaSeries),
            recentlyAdded = listOf(
                Series(
                    serverId = "default",
                    id = 2,
                    libraryId = 1,
                    name = "Novel Book",
                    format = ContentFormat.EPUB,
                    pages = 200,
                    pagesRead = 0,
                ),
            ),
            readingLists = listOf(
                ReadingList(serverId = "default", id = 30, title = "Weekend Reads", itemCount = 4, promoted = false),
            ),
            collections = listOf(
                Collection(serverId = "default", id = 40, title = "Space Opera", seriesCount = 7, promoted = false),
            ),
            localComics = listOf(
                LocalComic(
                    id = 99L,
                    uri = "file:///sample.cbz",
                    title = "Local Zine",
                    pageCount = 16,
                    lastOpenedAtEpochMs = 100L,
                    createdAtEpochMs = 50L,
                    currentPage = 3,
                ),
            ),
        )

        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                HomeScreenContent(
                    uiState = uiState,
                    onRefresh = {},
                    onSelectSourceFilter = {},
                    onOpenSeries = { serverId, seriesId -> openedSeries = serverId to seriesId },
                    onOpenLocalComic = { openedLocalId = it },
                    onOpenCollection = { serverId, id, title -> openedCollection = Triple(serverId, id, title) },
                    onOpenReadingList = { serverId, id, title -> openedReadingList = Triple(serverId, id, title) },
                    onOpenSettings = {},
                )
            }
        }

        composeRule.onNodeWithText("You are offline. Showing cached and downloaded content.").assertIsDisplayed()
        composeRule.onNodeWithText("On Deck").assertIsDisplayed()
        composeRule.onNodeWithText("Saga").performClick()
        assertEquals("default" to 1, openedSeries)

        composeRule.onNodeWithTag(HOME_FEED_LIST_TAG).performScrollToNode(hasText("Novel Book"))
        composeRule.onNodeWithText("Recently Added").assertIsDisplayed()
        composeRule.onNodeWithText("Novel Book").assertIsDisplayed()

        composeRule.onNodeWithTag(HOME_FEED_LIST_TAG).performScrollToKey("section_reading_lists")
        composeRule.onNodeWithText("Weekend Reads").performClick()
        assertEquals(Triple("default", 30, "Weekend Reads"), openedReadingList)

        composeRule.onNodeWithTag(HOME_FEED_LIST_TAG).performScrollToKey("section_collections")
        composeRule.onNodeWithText("Space Opera").performClick()
        assertEquals(Triple("default", 40, "Space Opera"), openedCollection)

        composeRule.onNodeWithTag(HOME_FEED_LIST_TAG).performScrollToKey("section_local_comics")
        composeRule.onNodeWithText("Local Zine").performClick()
        assertEquals(99L, openedLocalId)
    }

    @Test
    fun `local only mode renders connect banner and local comics`() {
        var settingsOpened = false
        var openedLocalId: Long? = null

        val uiState = HomeUiState(
            authState = AuthState.LocalOnly,
            localComics = listOf(
                LocalComic(
                    id = 7L,
                    uri = "file:///comic.cbz",
                    title = "Local Issue",
                    pageCount = 22,
                    lastOpenedAtEpochMs = 200L,
                    createdAtEpochMs = 100L,
                    currentPage = 0,
                ),
            ),
        )

        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                HomeScreenContent(
                    uiState = uiState,
                    onRefresh = {},
                    onSelectSourceFilter = {},
                    onOpenSeries = { _, _ -> },
                    onOpenLocalComic = { openedLocalId = it },
                    onOpenCollection = { _, _, _ -> },
                    onOpenReadingList = { _, _, _ -> },
                    onOpenSettings = { settingsOpened = true },
                )
            }
        }

        composeRule.onNodeWithText("Local-Only Mode").assertIsDisplayed()
        composeRule.onNodeWithText("Settings").performClick()
        assertTrue(settingsOpened)

        composeRule.onNodeWithText("Local Issue").performClick()
        assertEquals(7L, openedLocalId)
    }

    @Test
    fun `quick launch button invokes onQuickLaunchSeries without opening details and hides for unsupported formats`() {
        var openedSeries: Pair<String, Int>? = null
        var quickLaunchedSeries: Pair<String, Int>? = null

        val sagaSeries = Series(
            serverId = "default",
            id = 1,
            libraryId = 1,
            name = "Saga",
            format = ContentFormat.ARCHIVE,
            pages = 100,
            pagesRead = 50,
        )
        val novelSeries = Series(
            serverId = "default",
            id = 2,
            libraryId = 1,
            name = "Novel Book",
            format = ContentFormat.UNKNOWN,
            pages = 200,
            pagesRead = 0,
        )
        val uiState = HomeUiState(
            authState = singleServerAuth(),
            continueReading = listOf(
                ContinueReadingItem.KavitaSeries(
                    series = sagaSeries,
                    isDownloaded = false,
                    sourceLabel = null,
                ),
                ContinueReadingItem.KavitaSeries(
                    series = novelSeries,
                    isDownloaded = false,
                    sourceLabel = null,
                ),
            ),
            onDeck = listOf(sagaSeries, novelSeries),
        )

        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                HomeScreenContent(
                    uiState = uiState,
                    onRefresh = {},
                    onSelectSourceFilter = {},
                    onOpenSeries = { s, id -> openedSeries = s to id },
                    onQuickLaunchSeries = { s, id -> quickLaunchedSeries = s to id },
                    onOpenLocalComic = {},
                    onOpenCollection = { _, _, _ -> },
                    onOpenReadingList = { _, _, _ -> },
                    onOpenSettings = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("Quick read Saga").assertIsDisplayed().performClick()
        assertEquals("default" to 1, quickLaunchedSeries)
        assertNull(openedSeries)
        composeRule.onNodeWithContentDescription("Quick read Novel Book").assertDoesNotExist()
    }

    @Test
    fun `top bar omits redundant settings button and pluralizes single-page local comics`() {
        val uiState = HomeUiState(
            authState = AuthState.LocalOnly,
            localComics = listOf(
                LocalComic(
                    id = 1L,
                    uri = "file:///single.cbz",
                    title = "One Pager",
                    pageCount = 1,
                    lastOpenedAtEpochMs = 200L,
                    createdAtEpochMs = 100L,
                    currentPage = 0,
                ),
                LocalComic(
                    id = 2L,
                    uri = "file:///multi.cbz",
                    title = "Multi Pager",
                    pageCount = 22,
                    lastOpenedAtEpochMs = 150L,
                    createdAtEpochMs = 100L,
                    currentPage = 0,
                ),
            ),
        )

        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                HomeScreenContent(
                    uiState = uiState,
                    onRefresh = {},
                    onSelectSourceFilter = {},
                    onOpenSeries = { _, _ -> },
                    onOpenLocalComic = {},
                    onOpenCollection = { _, _, _ -> },
                    onOpenReadingList = { _, _, _ -> },
                    onOpenSettings = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("Open settings").assertDoesNotExist()
        composeRule.onNodeWithText("1 page").assertIsDisplayed()
        composeRule.onNodeWithText("22 pages").assertIsDisplayed()
    }
}
