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
import androidx.compose.ui.test.performScrollToNode
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.Collection
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.LocalComic
import dev.vikingsen.runereader.core.model.ReadingList
import dev.vikingsen.runereader.core.model.Series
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

    @Test
    fun `connected mode renders offline banner sections and invokes item callbacks`() {
        var openedSeriesId: Int? = null
        var openedCollection: Pair<Int, String>? = null
        var openedReadingList: Pair<Int, String>? = null
        var openedLocalId: Long? = null

        val uiState = HomeUiState(
            authState = AuthState.Authenticated("https://kavita.example.com", "reader"),
            isOnline = false,
            onDeck = listOf(
                Series(
                    id = 1,
                    libraryId = 1,
                    name = "Saga",
                    format = ContentFormat.ARCHIVE,
                    pages = 100,
                    pagesRead = 50,
                ),
            ),
            recentlyAdded = listOf(
                Series(
                    id = 2,
                    libraryId = 1,
                    name = "Novel Book",
                    format = ContentFormat.EPUB,
                    pages = 200,
                    pagesRead = 0,
                ),
            ),
            readingLists = listOf(
                ReadingList(id = 30, title = "Weekend Reads", itemCount = 4, promoted = false),
            ),
            collections = listOf(
                Collection(id = 40, title = "Space Opera", seriesCount = 7, promoted = false),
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
                    onOpenSeries = { openedSeriesId = it },
                    onOpenLocalComic = { openedLocalId = it },
                    onOpenCollection = { id, title -> openedCollection = id to title },
                    onOpenReadingList = { id, title -> openedReadingList = id to title },
                    onOpenSettings = {},
                )
            }
        }

        composeRule.onNodeWithText("You are offline. Showing cached and downloaded content.").assertIsDisplayed()
        composeRule.onNodeWithText("On Deck").assertIsDisplayed()
        composeRule.onNodeWithText("Saga").performClick()
        assertEquals(1, openedSeriesId)

        composeRule.onNodeWithTag(HOME_FEED_LIST_TAG).performScrollToNode(hasText("Novel Book"))
        composeRule.onNodeWithText("Recently Added").assertIsDisplayed()
        composeRule.onNodeWithText("Novel Book").assertIsDisplayed()

        composeRule.onNodeWithTag(HOME_FEED_LIST_TAG).performScrollToNode(hasText("Weekend Reads"))
        composeRule.onNodeWithText("Weekend Reads").performClick()
        assertEquals(30 to "Weekend Reads", openedReadingList)

        composeRule.onNodeWithTag(HOME_FEED_LIST_TAG).performScrollToNode(hasText("Space Opera"))
        composeRule.onNodeWithText("Space Opera").performClick()
        assertEquals(40 to "Space Opera", openedCollection)

        composeRule.onNodeWithTag(HOME_FEED_LIST_TAG).performScrollToNode(hasText("Local Zine"))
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
                    onOpenSeries = {},
                    onOpenLocalComic = { openedLocalId = it },
                    onOpenCollection = { _, _ -> },
                    onOpenReadingList = { _, _ -> },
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
        var openedSeriesId: Int? = null
        var quickLaunchedSeriesId: Int? = null

        val uiState = HomeUiState(
            authState = AuthState.Authenticated("https://kavita.example.com", "reader"),
            onDeck = listOf(
                Series(
                    id = 1,
                    libraryId = 1,
                    name = "Saga",
                    format = ContentFormat.ARCHIVE,
                    pages = 100,
                    pagesRead = 50,
                ),
                Series(
                    id = 2,
                    libraryId = 1,
                    name = "Novel Book",
                    format = ContentFormat.UNKNOWN,
                    pages = 200,
                    pagesRead = 0,
                ),
            ),
        )

        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                HomeScreenContent(
                    uiState = uiState,
                    onRefresh = {},
                    onOpenSeries = { openedSeriesId = it },
                    onQuickLaunchSeries = { quickLaunchedSeriesId = it },
                    onOpenLocalComic = {},
                    onOpenCollection = { _, _ -> },
                    onOpenReadingList = { _, _ -> },
                    onOpenSettings = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("Quick read Saga").assertIsDisplayed().performClick()
        assertEquals(1, quickLaunchedSeriesId)
        assertNull(openedSeriesId)
        composeRule.onNodeWithContentDescription("Quick read Novel Book").assertDoesNotExist()
    }
}
