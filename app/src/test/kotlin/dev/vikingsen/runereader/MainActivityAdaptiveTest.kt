package dev.vikingsen.runereader

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.test.core.app.ApplicationProvider
import dev.vikingsen.runereader.core.epub.EpubDocumentParser
import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.core.model.OfflineStorageStats
import dev.vikingsen.runereader.di.appModule
import dev.vikingsen.runereader.domain.di.domainModule
import dev.vikingsen.runereader.domain.network.NetworkMonitor
import dev.vikingsen.runereader.domain.repository.AuthRepository
import dev.vikingsen.runereader.domain.repository.LibraryRepository
import dev.vikingsen.runereader.domain.repository.LocalComicRepository
import dev.vikingsen.runereader.domain.repository.OfflineRepository
import dev.vikingsen.runereader.domain.repository.OpdsRepository
import dev.vikingsen.runereader.domain.repository.ReaderRepository
import dev.vikingsen.runereader.domain.repository.SettingsRepository
import dev.vikingsen.runereader.feature.home.api.HomeRoute
import dev.vikingsen.runereader.feature.home.impl.di.featureHomeModule
import dev.vikingsen.runereader.feature.library.api.LibraryRoute
import dev.vikingsen.runereader.feature.library.api.SeriesDetailRoute
import dev.vikingsen.runereader.feature.library.impl.di.featureLibraryModule
import dev.vikingsen.runereader.feature.login.api.LoginRoute
import dev.vikingsen.runereader.feature.login.impl.di.featureLoginModule
import dev.vikingsen.runereader.feature.reader.api.ReaderRoute
import dev.vikingsen.runereader.feature.reader.impl.di.featureReaderModule
import dev.vikingsen.runereader.feature.settings.impl.di.featureSettingsModule
import dev.vikingsen.runereader.theme.RuneReaderTheme
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainActivityAdaptiveTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        stopKoin()

        val authRepository = mockk<AuthRepository>(relaxed = true) {
            every { authState } returns MutableStateFlow(AuthState.LocalOnly)
            every { sessionExpiredEvents } returns MutableSharedFlow()
        }
        val libraryRepository = mockk<LibraryRepository>(relaxed = true) {
            every { observeLibraries(any()) } returns flowOf(emptyList())
            every { observeOnDeck(any()) } returns flowOf(emptyList())
            every { observeRecentlyUpdated(any()) } returns flowOf(emptyList())
            every { observeRecentlyAdded(any()) } returns flowOf(emptyList())
            every { observeWantToRead(any()) } returns flowOf(emptyList())
            every { observeCollections(any()) } returns flowOf(emptyList())
            every { observeReadingLists(any()) } returns flowOf(emptyList())
            every { observeSeriesInCollection(any(), any()) } returns flowOf(emptyList())
            every { observeReadingListItems(any(), any()) } returns flowOf(emptyList())
            every { observeSeriesDetail(any(), any()) } returns flowOf(null)
            coEvery { getOnDeck(any(), any()) } returns Result.success(emptyList())
            coEvery { getRecentlyUpdated(any()) } returns Result.success(emptyList())
            coEvery { getRecentlyAdded(any(), any()) } returns Result.success(emptyList())
            coEvery { getWantToRead(any()) } returns Result.success(emptyList())
            coEvery { getCollections(any()) } returns Result.success(emptyList())
            coEvery { getReadingLists(any()) } returns Result.success(emptyList())
            coEvery { getSeriesDetail(any(), any()) } returns Result.failure(IllegalStateException("Test stub"))
            coEvery { getSeriesInCollection(any(), any()) } returns Result.success(emptyList())
            coEvery { getReadingListItems(any(), any()) } returns Result.success(emptyList())
        }
        val localComicRepository = mockk<LocalComicRepository>(relaxed = true) {
            every { observeLocalComics() } returns flowOf(emptyList())
        }
        val offlineRepository = mockk<OfflineRepository>(relaxed = true) {
            every { observeDownloadStates(any()) } returns flowOf(emptyMap())
            every { observePinnedChapters() } returns flowOf(emptyList())
            every { observeStorageStats() } returns flowOf(
                OfflineStorageStats(
                    pinnedBytes = 0L,
                    prefetchBytes = 0L,
                    pinnedChapterCount = 0,
                    prefetchCacheLimitMb = 512,
                ),
            )
        }
        val readerRepository = mockk<ReaderRepository>(relaxed = true) {
            every { observeProgress(any(), any(), any()) } returns emptyFlow()
            coEvery { loadLocalComic(any()) } returns Result.failure(IllegalStateException("Test stub"))
            coEvery { loadKavitaChapter(any(), any(), any(), any(), any()) } returns Result.failure(IllegalStateException("Test stub"))
        }
        val settingsRepository = mockk<SettingsRepository>(relaxed = true) {
            every { observePreferences() } returns MutableStateFlow(AppPreferences(isLocalOnlyMode = true))
        }
        val networkMonitor = mockk<NetworkMonitor>(relaxed = true) {
            every { isOnline } returns MutableStateFlow(true)
        }
        val epubParser = mockk<EpubDocumentParser>(relaxed = true)
        val opdsRepository = mockk<OpdsRepository>(relaxed = true) {
            every { observeCatalogs() } returns flowOf(emptyList())
            every { observeActiveCatalogId() } returns flowOf(null)
        }

        startKoin {
            modules(
                module {
                    single { authRepository }
                    single { libraryRepository }
                    single { localComicRepository }
                    single { offlineRepository }
                    single { readerRepository }
                    single { settingsRepository }
                    single { networkMonitor }
                    single { epubParser }
                    single { opdsRepository }
                },
                domainModule,
                featureLoginModule,
                featureHomeModule,
                featureLibraryModule,
                featureReaderModule,
                featureSettingsModule,
                appModule,
            )
        }
    }

    @After
    fun tearDown() {
        stopKoin()
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun `compact width shows horizontal bottom NavigationBar and supports tab switching and reselect pop`() {
        lateinit var capturedBackStack: NavBackStack<NavKey>

        composeRule.setContent {
            val backStack = rememberNavBackStack(HomeRoute)
            capturedBackStack = backStack
            RuneReaderTheme {
                RuneReaderNavHost(backStack = backStack)
            }
        }

        val homeLabel = context.getString(R.string.nav_home)
        val libraryLabel = context.getString(R.string.nav_library)
        val settingsLabel = context.getString(R.string.nav_settings)

        val homeNavItem = composeRule.onNode(isSelectable() and hasText(homeLabel))
        val libraryNavItem = composeRule.onNode(isSelectable() and hasText(libraryLabel))
        val settingsNavItem = composeRule.onNode(isSelectable() and hasText(settingsLabel))

        homeNavItem.assertIsDisplayed()
        libraryNavItem.assertIsDisplayed()
        settingsNavItem.assertIsDisplayed()

        val homeBounds = homeNavItem.fetchSemanticsNode().boundsInRoot
        val libraryBounds = libraryNavItem.fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Expected bottom NavigationBar horizontal layout (home.left < library.left), got home=$homeBounds library=$libraryBounds",
            homeBounds.left < libraryBounds.left && kotlin.math.abs(homeBounds.top - libraryBounds.top) < 4f,
        )

        libraryNavItem.performClick()
        composeRule.waitForIdle()
        assertTrue(capturedBackStack.lastOrNull() is LibraryRoute)

        composeRule.runOnIdle {
            capturedBackStack.add(SeriesDetailRoute(99))
        }
        composeRule.waitForIdle()
        assertEquals(SeriesDetailRoute(99), capturedBackStack.lastOrNull())

        // Re-selecting active Library tab pops back to LibraryRoute root
        libraryNavItem.performClick()
        composeRule.waitForIdle()
        assertEquals(1, capturedBackStack.size)
        assertTrue(capturedBackStack.lastOrNull() is LibraryRoute)
    }

    @Test
    @Config(qualifiers = "w900dp-h700dp")
    fun `expanded width shows vertical leading NavigationRail`() {
        composeRule.setContent {
            RuneReaderTheme {
                RuneReaderAppShell(authState = AuthState.LocalOnly)
            }
        }

        val homeLabel = context.getString(R.string.nav_home)
        val libraryLabel = context.getString(R.string.nav_library)
        val settingsLabel = context.getString(R.string.nav_settings)

        val homeNavItem = composeRule.onNode(isSelectable() and hasText(homeLabel))
        val libraryNavItem = composeRule.onNode(isSelectable() and hasText(libraryLabel))
        val settingsNavItem = composeRule.onNode(isSelectable() and hasText(settingsLabel))

        homeNavItem.assertIsDisplayed()
        libraryNavItem.assertIsDisplayed()
        settingsNavItem.assertIsDisplayed()

        val homeBounds = homeNavItem.fetchSemanticsNode().boundsInRoot
        val libraryBounds = libraryNavItem.fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Expected NavigationRail vertical layout (home.top < library.top), got home=$homeBounds library=$libraryBounds",
            homeBounds.top < libraryBounds.top && kotlin.math.abs(homeBounds.left - libraryBounds.left) < 16f,
        )
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun `LoginRoute hides top-level navigation chrome`() {
        composeRule.setContent {
            val backStack = rememberNavBackStack(LoginRoute(isReauth = false))
            RuneReaderTheme {
                RuneReaderNavHost(backStack = backStack)
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.nav_home)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.nav_library)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.nav_settings)).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun `ReaderRoute hides top-level navigation chrome`() {
        composeRule.setContent {
            val backStack = rememberNavBackStack(ReaderRoute.LocalComic(localComicId = 1L))
            RuneReaderTheme {
                RuneReaderNavHost(backStack = backStack)
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.nav_home)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.nav_library)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.nav_settings)).assertDoesNotExist()
    }
}
