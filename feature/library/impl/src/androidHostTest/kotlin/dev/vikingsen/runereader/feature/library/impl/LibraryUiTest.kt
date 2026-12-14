package dev.vikingsen.runereader.feature.library.impl

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.Chapter
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.ContentSource
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.Library
import dev.vikingsen.runereader.core.model.LibraryType
import dev.vikingsen.runereader.core.model.LocalComic
import dev.vikingsen.runereader.core.model.Series
import dev.vikingsen.runereader.core.model.ServerProfile
import dev.vikingsen.runereader.core.model.Volume
import dev.vikingsen.runereader.domain.model.SeriesDetail
import dev.vikingsen.runereader.feature.library.impl.ui.DownloadedSeriesGroup
import dev.vikingsen.runereader.feature.library.impl.ui.LibraryContent
import dev.vikingsen.runereader.feature.library.impl.ui.LibrarySegment
import dev.vikingsen.runereader.feature.library.impl.ui.LibraryUiState
import dev.vikingsen.runereader.feature.library.impl.ui.SeriesDetailContent
import dev.vikingsen.runereader.feature.library.impl.ui.SeriesDetailTab
import dev.vikingsen.runereader.feature.library.impl.ui.SeriesDetailUiState
import dev.vikingsen.runereader.feature.library.impl.ui.components.ComicCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LibraryUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleSeriesDetailState(): Pair<Chapter, SeriesDetailUiState> {
        val chapter = Chapter(
            id = 10,
            volumeId = 2,
            seriesId = 1,
            number = "1",
            minNumber = 1f,
            maxNumber = 1f,
            range = "1",
            title = "Chapter 1",
            pages = 25,
            pagesRead = 5,
            isSpecial = false,
        )
        val detail = SeriesDetail(
            series = Series(
                id = 1,
                libraryId = 4,
                libraryName = "Manga",
                name = "Dune",
                summary = "Desert planet story",
                format = ContentFormat.ARCHIVE,
                pages = 25,
                pagesRead = 5,
            ),
            volumes = listOf(
                Volume(
                    id = 2,
                    seriesId = 1,
                    number = 1,
                    minNumber = 1f,
                    maxNumber = 1f,
                    name = "Volume 1",
                    pages = 25,
                    pagesRead = 5,
                    chapters = listOf(chapter),
                ),
            ),
        )
        return chapter to SeriesDetailUiState(
            isLoading = false,
            detail = detail,
            primaryChapter = chapter,
            selectedTab = SeriesDetailTab.VOLUMES,
        )
    }

    @Test
    fun comicCard_displaysFallbackTitleAndBadges() {
        composeRule.setContent {
            MaterialTheme {
                ComicCard(
                    title = "Berserk",
                    subtitle = "Manga",
                    coverModel = null,
                    pages = 100,
                    pagesRead = 40,
                    downloadStatus = DownloadStatus.DOWNLOADED,
                    format = ContentFormat.EPUB,
                    onClick = {},
                    onLongClick = {},
                )
            }
        }

        composeRule.onNodeWithText("Berserk").assertIsDisplayed()
        composeRule.onNodeWithText("B").assertIsDisplayed()
        composeRule.onNodeWithText("60").assertIsDisplayed()
        composeRule.onNodeWithText("EPUB").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w960dp-h800dp")
    fun seriesDetail_usesTwoPaneOnExpandedWidth() {
        val (_, uiState) = sampleSeriesDetailState()
        var openedChapter = false

        composeRule.setContent {
            MaterialTheme {
                SeriesDetailContent(
                    uiState = uiState,
                    snackbarHostState = SnackbarHostState(),
                    onNavigateBack = {},
                    onRefresh = {},
                    onSelectTab = {},
                    onToggleSynopsis = {},
                    onToggleWantToRead = {},
                    onDownloadSeries = {},
                    onRemoveSeriesDownload = {},
                    onDownloadVolume = {},
                    onRemoveVolumeDownload = {},
                    onDownloadChapter = { _, _ -> },
                    onRemoveChapterDownload = {},
                    onCancelChapterDownload = {},
                    onMarkSeriesRead = {},
                    onMarkVolumeRead = { _, _ -> },
                    onMarkChapterRead = { _, _, _ -> },
                    onResetProgress = { _, _ -> },
                    onOpenChapter = { _, _, _, _, _ -> openedChapter = true },
                )
            }
        }

        composeRule.onNodeWithTag("series_detail_two_pane").assertIsDisplayed()
        composeRule.onNodeWithText("Continue Reading").performClick()
        assertTrue(openedChapter)
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun seriesDetail_usesSinglePaneOnCompactWidth() {
        val (_, uiState) = sampleSeriesDetailState()

        composeRule.setContent {
            MaterialTheme {
                SeriesDetailContent(
                    uiState = uiState,
                    snackbarHostState = SnackbarHostState(),
                    onNavigateBack = {},
                    onRefresh = {},
                    onSelectTab = {},
                    onToggleSynopsis = {},
                    onToggleWantToRead = {},
                    onDownloadSeries = {},
                    onRemoveSeriesDownload = {},
                    onDownloadVolume = {},
                    onRemoveVolumeDownload = {},
                    onDownloadChapter = { _, _ -> },
                    onRemoveChapterDownload = {},
                    onCancelChapterDownload = {},
                    onMarkSeriesRead = {},
                    onMarkVolumeRead = { _, _ -> },
                    onMarkChapterRead = { _, _, _ -> },
                    onResetProgress = { _, _ -> },
                    onOpenChapter = { _, _, _, _, _ -> },
                )
            }
        }

        composeRule.onNodeWithTag("series_detail_single_pane").assertIsDisplayed()
    }

    @Test
    fun libraryScreen_localOnly_showsConnectPromptAndLocalComics() {
        var openSettingsClicked = false
        var importClicked = false
        val uiState = LibraryUiState(
            authState = AuthState.LocalOnly,
            selectedSegment = LibrarySegment.LOCAL_DOWNLOADS,
            localComics = listOf(
                LocalComic(
                    id = 5L,
                    uri = "file:///sample.cbz",
                    title = "Local Manga",
                    pageCount = 15,
                    lastOpenedAtEpochMs = 100L,
                    createdAtEpochMs = 50L,
                ),
            ),
        )

        composeRule.setContent {
            MaterialTheme {
                LibraryContent(
                    uiState = uiState,
                    pagedSeries = null,
                    snackbarHostState = SnackbarHostState(),
                    onSelectLibrary = {},
                    onSelectLocalDownloads = {},
                    onSwitchServer = {},
                    onAddServer = {},
                    onSearchQueryChange = {},
                    onSortFieldChange = {},
                    onToggleSortAscending = {},
                    onReadFilterChange = {},
                    onRefresh = {},
                    onImportCbzClick = { importClicked = true },
                    onOpenSeries = { _, _ -> },
                    onOpenLocalComic = {},
                    onOpenSettings = { openSettingsClicked = true },
                    onToggleWantToRead = {},
                    onMarkSeriesRead = { _, _, _ -> },
                    onDownloadSeries = { _, _ -> },
                    onRemoveSeriesDownload = { _, _ -> },
                    onResetSeriesProgress = { _, _ -> },
                    onDeleteLocalComic = {},
                )
            }
        }

        composeRule.onNodeWithText("Local Only Mode").assertIsDisplayed()
        composeRule.onNodeWithText("Local Manga").assertIsDisplayed()
        composeRule.onNodeWithText("Open Settings").performClick()
        assertTrue(openSettingsClicked)
        composeRule.onNodeWithContentDescription("Import CBZ / PDF / EPUB").performClick()
        assertTrue(importClicked)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun libraryScreen_localDownloadsTopBar_usesIconImportAndCompactSourceChip() {
        var importClicked = false
        val profile = ServerProfile(
            id = "default",
            name = "Home Kavita",
            serverUrl = "https://example.com",
            username = "reader",
        )
        val uiState = LibraryUiState(
            authState = AuthState.Authenticated(
                profiles = listOf(profile),
                activeServerId = "default",
            ),
            serverProfiles = listOf(profile),
            activeServerId = "default",
            sources = listOf(ContentSource.Kavita(profile), ContentSource.Local),
            selectedSegment = LibrarySegment.LOCAL_DOWNLOADS,
            localComics = listOf(
                LocalComic(
                    id = 5L,
                    uri = "file:///sample.cbz",
                    title = "Local Manga",
                    pageCount = 15,
                    lastOpenedAtEpochMs = 100L,
                    createdAtEpochMs = 50L,
                ),
            ),
        )

        composeRule.setContent {
            MaterialTheme {
                LibraryContent(
                    uiState = uiState,
                    pagedSeries = null,
                    snackbarHostState = SnackbarHostState(),
                    onSelectLibrary = {},
                    onSelectLocalDownloads = {},
                    onSwitchServer = {},
                    onAddServer = {},
                    onSearchQueryChange = {},
                    onSortFieldChange = {},
                    onToggleSortAscending = {},
                    onReadFilterChange = {},
                    onRefresh = {},
                    onImportCbzClick = { importClicked = true },
                    onOpenSeries = { _, _ -> },
                    onOpenLocalComic = {},
                    onOpenSettings = {},
                    onToggleWantToRead = {},
                    onMarkSeriesRead = { _, _, _ -> },
                    onDownloadSeries = { _, _ -> },
                    onRemoveSeriesDownload = { _, _ -> },
                    onResetSeriesProgress = { _, _ -> },
                    onDeleteLocalComic = {},
                )
            }
        }

        composeRule.onNodeWithText("Library").assertIsDisplayed()
        composeRule.onNodeWithText("Local").assertIsDisplayed()
        composeRule.onNodeWithText("Import CBZ / PDF / EPUB").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Import CBZ / PDF / EPUB").assertIsDisplayed().performClick()
        assertTrue(importClicked)
    }

    @Test
    fun comicCard_quickLaunchInvokesCallbackWithoutTriggeringCardClick() {
        var cardClicked = false
        var quickLaunched = false

        composeRule.setContent {
            MaterialTheme {
                ComicCard(
                    title = "Saga",
                    subtitle = "Comics",
                    coverModel = null,
                    pages = 100,
                    pagesRead = 40,
                    downloadStatus = DownloadStatus.NOT_DOWNLOADED,
                    format = ContentFormat.ARCHIVE,
                    onClick = { cardClicked = true },
                    onLongClick = {},
                    onQuickLaunch = { quickLaunched = true },
                )
            }
        }

        composeRule.onNodeWithContentDescription("Quick read Saga").assertIsDisplayed().performClick()
        assertTrue(quickLaunched)
        assertFalse(cardClicked)
    }

    @Test
    fun libraryScreen_downloadedSeriesRow_supportsQuickLaunch() {
        var openedSeries: Pair<String, Int>? = null
        var quickLaunchedSeries: Pair<String, Int>? = null
        val uiState = LibraryUiState(
            authState = AuthState.Authenticated(
                profiles = listOf(
                    ServerProfile(
                        id = "default",
                        name = "Home Kavita",
                        serverUrl = "https://example.com",
                        username = "reader",
                    ),
                ),
                activeServerId = "default",
            ),
            selectedSegment = LibrarySegment.LOCAL_DOWNLOADS,
            downloadedSeries = listOf(
                DownloadedSeriesGroup(
                    serverId = "default",
                    seriesId = 55,
                    seriesName = "Monstress",
                    totalChapters = 3,
                    downloadedChapters = 3,
                    totalBytes = 10L * 1024L * 1024L,
                    status = DownloadStatus.DOWNLOADED,
                ),
            ),
        )

        composeRule.setContent {
            MaterialTheme {
                LibraryContent(
                    uiState = uiState,
                    pagedSeries = null,
                    snackbarHostState = SnackbarHostState(),
                    onSelectLibrary = {},
                    onSelectLocalDownloads = {},
                    onSwitchServer = {},
                    onAddServer = {},
                    onSearchQueryChange = {},
                    onSortFieldChange = {},
                    onToggleSortAscending = {},
                    onReadFilterChange = {},
                    onRefresh = {},
                    onImportCbzClick = {},
                    onOpenSeries = { s, id -> openedSeries = s to id },
                    onQuickLaunchSeries = { s, id -> quickLaunchedSeries = s to id },
                    onOpenLocalComic = {},
                    onOpenSettings = {},
                    onToggleWantToRead = {},
                    onMarkSeriesRead = { _, _, _ -> },
                    onDownloadSeries = { _, _ -> },
                    onRemoveSeriesDownload = { _, _ -> },
                    onResetSeriesProgress = { _, _ -> },
                    onDeleteLocalComic = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("Quick read Monstress").assertIsDisplayed().performClick()
        assertEquals("default" to 55, quickLaunchedSeries)
        assertNull(openedSeries)
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun seriesDetail_stripsHtmlSynopsisAndSpacesVolumeCards() {
        val vol1 = Volume(
            id = 2,
            seriesId = 1,
            number = 1,
            minNumber = 1f,
            maxNumber = 1f,
            name = "Volume 1",
            pages = 25,
            pagesRead = 5,
        )
        val vol2 = Volume(
            id = 3,
            seriesId = 1,
            number = 2,
            minNumber = 2f,
            maxNumber = 2f,
            name = "Volume 2",
            pages = 30,
            pagesRead = 0,
        )
        val uiState = SeriesDetailUiState(
            isLoading = false,
            detail = SeriesDetail(
                series = Series(
                    id = 1,
                    libraryId = 4,
                    libraryName = "Manga",
                    name = "He Who Fights With Monsters",
                    summary = "<p>Jason wakes up in a <b>mysterious</b> <i>world</i> &amp; fights monsters.</p>",
                    format = ContentFormat.ARCHIVE,
                    pages = 55,
                    pagesRead = 5,
                ),
                volumes = listOf(vol1, vol2),
            ),
            selectedTab = SeriesDetailTab.VOLUMES,
        )

        composeRule.setContent {
            MaterialTheme {
                SeriesDetailContent(
                    uiState = uiState,
                    snackbarHostState = SnackbarHostState(),
                    onNavigateBack = {},
                    onRefresh = {},
                    onSelectTab = {},
                    onToggleSynopsis = {},
                    onToggleWantToRead = {},
                    onDownloadSeries = {},
                    onRemoveSeriesDownload = {},
                    onDownloadVolume = {},
                    onRemoveVolumeDownload = {},
                    onDownloadChapter = { _, _ -> },
                    onRemoveChapterDownload = {},
                    onCancelChapterDownload = {},
                    onMarkSeriesRead = {},
                    onMarkVolumeRead = { _, _ -> },
                    onMarkChapterRead = { _, _, _ -> },
                    onResetProgress = { _, _ -> },
                    onOpenChapter = { _, _, _, _, _ -> },
                )
            }
        }

        composeRule.onNodeWithText("Jason wakes up in a mysterious world & fights monsters.").assertIsDisplayed()
        composeRule.onNodeWithText("<p>Jason wakes up in a mysterious world &amp; fights monsters.</p>").assertDoesNotExist()
        val vol1Bounds = composeRule.onNodeWithText("Volume 1").getUnclippedBoundsInRoot()
        val vol2Bounds = composeRule.onNodeWithText("Volume 2").getUnclippedBoundsInRoot()
        assertTrue(vol2Bounds.top > vol1Bounds.bottom)
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun libraryScreen_localMode_hidesDuplicateSourceChipsShowsSortFilterAndOmitsOfflinePin() {
        val profile = ServerProfile(
            id = "default",
            name = "Home Kavita",
            serverUrl = "https://example.com",
            username = "reader",
        )
        val uiState = LibraryUiState(
            authState = AuthState.Authenticated(
                profiles = listOf(profile),
                activeServerId = "default",
            ),
            serverProfiles = listOf(profile),
            activeServerId = "default",
            sources = listOf(ContentSource.Kavita(profile), ContentSource.Local),
            selectedSegment = LibrarySegment.LOCAL_DOWNLOADS,
            libraries = listOf(
                Library(serverId = "default", id = 1, name = "Comics", type = LibraryType.COMIC),
                Library(serverId = "default", id = 2, name = "Manga", type = LibraryType.MANGA),
            ),
            localComics = listOf(
                LocalComic(
                    id = 5L,
                    uri = "file:///sample.cbz",
                    title = "Local Manga",
                    pageCount = 15,
                    currentPage = 14,
                    lastOpenedAtEpochMs = 100L,
                    createdAtEpochMs = 50L,
                ),
            ),
        )

        composeRule.setContent {
            MaterialTheme {
                LibraryContent(
                    uiState = uiState,
                    pagedSeries = null,
                    snackbarHostState = SnackbarHostState(),
                    onSelectLibrary = {},
                    onSelectLocalDownloads = {},
                    onSearchQueryChange = {},
                    onSortFieldChange = {},
                    onToggleSortAscending = {},
                    onReadFilterChange = {},
                    onRefresh = {},
                    onImportCbzClick = {},
                    onOpenSeries = { _, _ -> },
                    onOpenLocalComic = {},
                    onOpenSettings = {},
                    onToggleWantToRead = {},
                    onMarkSeriesRead = { _, _, _ -> },
                    onDownloadSeries = { _, _ -> },
                    onRemoveSeriesDownload = { _, _ -> },
                    onResetSeriesProgress = { _, _ -> },
                    onDeleteLocalComic = {},
                )
            }
        }

        // Source switcher shows Local in TopAppBar, and duplicate source/library chips are absent
        composeRule.onNodeWithText("Local").assertIsDisplayed()
        composeRule.onNodeWithText("All Libraries").assertDoesNotExist()
        composeRule.onNodeWithText("OPDS").assertDoesNotExist()
        composeRule.onNodeWithText("Local & Downloads").assertDoesNotExist()

        // Local mode shows sort/filter bar and local-specific search placeholder
        composeRule.onNodeWithText("Search local comics & downloads…").assertIsDisplayed()
        composeRule.onNodeWithText("Name").assertIsDisplayed()
        composeRule.onNodeWithText("Unread").assertIsDisplayed()

        // Local comic shows completed checkmark without redundant offline pin
        composeRule.onNodeWithContentDescription("Completed").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Downloaded offline").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun libraryScreen_kavitaMultiLibrary_showsOnlyLibrarySubFilterChips() {
        val profile = ServerProfile(
            id = "default",
            name = "Home Kavita",
            serverUrl = "https://example.com",
            username = "reader",
        )
        val uiState = LibraryUiState(
            authState = AuthState.Authenticated(
                profiles = listOf(profile),
                activeServerId = "default",
            ),
            serverProfiles = listOf(profile),
            activeServerId = "default",
            sources = listOf(ContentSource.Kavita(profile), ContentSource.Local),
            selectedSegment = LibrarySegment.KAVITA,
            libraries = listOf(
                Library(serverId = "default", id = 1, name = "Comics", type = LibraryType.COMIC),
                Library(serverId = "default", id = 2, name = "Manga", type = LibraryType.MANGA),
            ),
        )

        composeRule.setContent {
            MaterialTheme {
                LibraryContent(
                    uiState = uiState,
                    pagedSeries = null,
                    snackbarHostState = SnackbarHostState(),
                    onSelectLibrary = {},
                    onSelectLocalDownloads = {},
                    onSearchQueryChange = {},
                    onSortFieldChange = {},
                    onToggleSortAscending = {},
                    onReadFilterChange = {},
                    onRefresh = {},
                    onImportCbzClick = {},
                    onOpenSeries = { _, _ -> },
                    onOpenLocalComic = {},
                    onOpenSettings = {},
                    onToggleWantToRead = {},
                    onMarkSeriesRead = { _, _, _ -> },
                    onDownloadSeries = { _, _ -> },
                    onRemoveSeriesDownload = { _, _ -> },
                    onResetSeriesProgress = { _, _ -> },
                    onDeleteLocalComic = {},
                )
            }
        }

        composeRule.onNodeWithText("All Libraries").assertIsDisplayed()
        composeRule.onNodeWithText("Comics").assertIsDisplayed()
        composeRule.onNodeWithText("Manga").assertIsDisplayed()
        composeRule.onNodeWithText("OPDS").assertDoesNotExist()
        composeRule.onNodeWithText("Local & Downloads").assertDoesNotExist()
        composeRule.onNodeWithText("Search series…").assertIsDisplayed()
    }
}
