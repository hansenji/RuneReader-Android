package dev.vikingsen.runereader

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalLibrary
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.feature.home.api.HomeRoute
import dev.vikingsen.runereader.feature.home.impl.navigation.homeEntries
import dev.vikingsen.runereader.feature.library.api.CollectionDetailRoute
import dev.vikingsen.runereader.feature.library.api.LibraryRoute
import dev.vikingsen.runereader.feature.library.api.ReadingListDetailRoute
import dev.vikingsen.runereader.feature.library.api.SeriesDetailRoute
import dev.vikingsen.runereader.feature.library.impl.libraryEntries
import dev.vikingsen.runereader.feature.login.api.LoginRoute
import dev.vikingsen.runereader.feature.login.impl.loginEntries
import dev.vikingsen.runereader.feature.reader.api.ReaderRoute
import dev.vikingsen.runereader.feature.reader.impl.readerEntries
import dev.vikingsen.runereader.feature.settings.api.SettingsRoute
import dev.vikingsen.runereader.feature.settings.impl.navigation.settingsEntries
import dev.vikingsen.runereader.theme.DarkBg
import dev.vikingsen.runereader.theme.RuneReaderTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.koin.androidx.viewmodel.ext.android.viewModel

class MainActivity : ComponentActivity() {

    private val appNavViewModel: AppNavViewModel by viewModel()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        super.onCreate(savedInstanceState)

        splashScreen.setKeepOnScreenCondition {
            appNavViewModel.authState.value is AuthState.Loading
        }

        consumeActionViewIntent(intent)

        setContent {
            val authState by appNavViewModel.authState.collectAsStateWithLifecycle()
            RuneReaderTheme {
                RuneReaderAppShell(
                    authState = authState,
                    sessionExpiredEvents = appNavViewModel.sessionExpiredEvents,
                    navEvents = appNavViewModel.navEvents,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeActionViewIntent(intent)
    }

    private fun consumeActionViewIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uriString = intent.dataString ?: intent.data?.toString()
        intent.action = null
        intent.data = null
        setIntent(intent)
        if (!uriString.isNullOrBlank()) {
            appNavViewModel.handleActionViewUri(uriString)
        }
    }
}

private enum class TopLevelDestination(
    val route: NavKey,
    @param:StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    HOME(
        route = HomeRoute,
        labelRes = R.string.nav_home,
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
    ),
    LIBRARY(
        route = LibraryRoute(),
        labelRes = R.string.nav_library,
        selectedIcon = Icons.Filled.LocalLibrary,
        unselectedIcon = Icons.Outlined.LocalLibrary,
    ),
    SETTINGS(
        route = SettingsRoute,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
    ),
}

@Composable
internal fun RuneReaderAppShell(
    authState: AuthState,
    sessionExpiredEvents: Flow<Unit> = emptyFlow(),
    navEvents: Flow<AppNavEvent> = emptyFlow(),
    initialRouteOverride: NavKey? = null,
) {
    if (authState is AuthState.Loading && initialRouteOverride == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkBg),
        )
        return
    }

    val initialRoute = initialRouteOverride ?: when (authState) {
        AuthState.Unauthenticated -> LoginRoute(isReauth = false)
        AuthState.LocalOnly,
        is AuthState.Authenticated,
        AuthState.Loading,
        -> HomeRoute
    }

    val backStack = rememberNavBackStack(initialRoute)
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LaunchedEffect(sessionExpiredEvents) {
        sessionExpiredEvents.collect {
            if (backStack.lastOrNull() !is LoginRoute) {
                backStack.add(LoginRoute(isReauth = true))
            }
        }
    }

    LaunchedEffect(navEvents) {
        navEvents.collect { event ->
            when (event) {
                is AppNavEvent.OpenLocalComic -> {
                    if (backStack.lastOrNull() is ReaderRoute) {
                        backStack.removeLastOrNull()
                    }
                    backStack.add(event.route)
                }
                is AppNavEvent.ShowError -> {
                    snackbarHostState.showSnackbar(resources.getString(event.messageRes))
                }
            }
        }
    }

    RuneReaderNavHost(
        backStack = backStack,
        snackbarHostState = snackbarHostState,
    )
}

@Composable
internal fun RuneReaderNavHost(
    backStack: NavBackStack<NavKey>,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val currentRoute = backStack.lastOrNull()
    val rootRoute = backStack.firstOrNull()
    val showTopLevelChrome = currentRoute !is LoginRoute && currentRoute !is ReaderRoute

    val layoutType = if (showTopLevelChrome) {
        NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(currentWindowAdaptiveInfo())
    } else {
        NavigationSuiteType.None
    }

    val destinationLabels = TopLevelDestination.entries.associateWith { destination ->
        stringResource(destination.labelRes)
    }

    NavigationSuiteScaffold(
        layoutType = layoutType,
        navigationSuiteItems = {
            TopLevelDestination.entries.forEach { destination ->
                val selected = when (destination) {
                    TopLevelDestination.HOME -> rootRoute == HomeRoute
                    TopLevelDestination.LIBRARY -> rootRoute is LibraryRoute
                    TopLevelDestination.SETTINGS -> rootRoute == SettingsRoute
                }
                val label = destinationLabels.getValue(destination)
                item(
                    selected = selected,
                    onClick = {
                        if (selected) {
                            while (backStack.size > 1) {
                                backStack.removeLastOrNull()
                            }
                        } else {
                            backStack.clear()
                            backStack.add(destination.route)
                        }
                    },
                    icon = {
                        Icon(
                            imageVector = if (selected) destination.selectedIcon else destination.unselectedIcon,
                            contentDescription = label,
                        )
                    },
                    label = { Text(text = label) },
                )
            }
        },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            NavDisplay(
                backStack = backStack,
                onBack = {
                    if (backStack.size > 1) {
                        backStack.removeLastOrNull()
                    }
                },
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator(),
                ),
                entryProvider = entryProvider {
                    loginEntries(
                        onLoginSuccess = { isReauth ->
                            if (isReauth && backStack.size > 1) {
                                backStack.removeLastOrNull()
                            } else {
                                backStack.clear()
                                backStack.add(HomeRoute)
                            }
                        },
                        onLocalOnly = {
                            backStack.clear()
                            backStack.add(HomeRoute)
                        },
                        onNavigateBack = {
                            if (backStack.size > 1) {
                                backStack.removeLastOrNull()
                            }
                        },
                    )
                    homeEntries(
                        onOpenSeries = { seriesId ->
                            backStack.add(SeriesDetailRoute(seriesId))
                        },
                        onOpenChapter = { chapterId, seriesId, volumeId, libraryId ->
                            backStack.add(
                                ReaderRoute.KavitaChapter(
                                    chapterId = chapterId,
                                    seriesId = seriesId,
                                    volumeId = volumeId,
                                    libraryId = libraryId,
                                ),
                            )
                        },
                        onOpenLocalComic = { localComicId ->
                            backStack.add(ReaderRoute.LocalComic(localComicId))
                        },
                        onOpenCollection = { collectionId, title ->
                            backStack.add(CollectionDetailRoute(collectionId, title))
                        },
                        onOpenReadingList = { readingListId, title ->
                            backStack.add(ReadingListDetailRoute(readingListId, title))
                        },
                        onOpenSettings = {
                            backStack.clear()
                            backStack.add(SettingsRoute)
                        },
                    )
                    libraryEntries(
                        onOpenSeries = { seriesId ->
                            backStack.add(SeriesDetailRoute(seriesId))
                        },
                        onOpenChapter = { chapterId, seriesId, volumeId, libraryId ->
                            backStack.add(
                                ReaderRoute.KavitaChapter(
                                    chapterId = chapterId,
                                    seriesId = seriesId,
                                    volumeId = volumeId,
                                    libraryId = libraryId,
                                ),
                            )
                        },
                        onOpenLocalComic = { localComicId ->
                            backStack.add(ReaderRoute.LocalComic(localComicId))
                        },
                        onNavigateBack = {
                            if (backStack.size > 1) {
                                backStack.removeLastOrNull()
                            }
                        },
                        onOpenSettings = {
                            backStack.clear()
                            backStack.add(SettingsRoute)
                        },
                    )
                    readerEntries(
                        onNavigateBack = {
                            if (backStack.size > 1) {
                                backStack.removeLastOrNull()
                            }
                        },
                        onOpenChapter = { chapterId, seriesId, volumeId, libraryId ->
                            if (backStack.lastOrNull() is ReaderRoute) {
                                backStack.removeLastOrNull()
                            }
                            backStack.add(
                                ReaderRoute.KavitaChapter(
                                    chapterId = chapterId,
                                    seriesId = seriesId,
                                    volumeId = volumeId,
                                    libraryId = libraryId,
                                ),
                            )
                        },
                    )
                    settingsEntries(
                        onOpenLogin = { isReauth ->
                            backStack.add(LoginRoute(isReauth = isReauth))
                        },
                    )
                },
            )

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp),
            )
        }
    }
}
