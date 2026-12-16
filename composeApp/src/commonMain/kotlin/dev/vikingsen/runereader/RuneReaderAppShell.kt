package dev.vikingsen.runereader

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.savedstate.serialization.SavedStateConfiguration
import dev.vikingsen.runereader.composeapp.resources.Res
import dev.vikingsen.runereader.composeapp.resources.nav_home
import dev.vikingsen.runereader.composeapp.resources.nav_library
import dev.vikingsen.runereader.composeapp.resources.nav_settings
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

private enum class TopLevelDestination(
    val route: NavKey,
    val labelRes: StringResource,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    HOME(
        route = HomeRoute,
        labelRes = Res.string.nav_home,
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
    ),
    LIBRARY(
        route = LibraryRoute(),
        labelRes = Res.string.nav_library,
        selectedIcon = Icons.Filled.LocalLibrary,
        unselectedIcon = Icons.Outlined.LocalLibrary,
    ),
    SETTINGS(
        route = SettingsRoute,
        labelRes = Res.string.nav_settings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
    ),
}

val RuneReaderSavedStateConfiguration = SavedStateConfiguration {
    serializersModule = SerializersModule {
        polymorphic(NavKey::class) {
            subclass(LoginRoute::class)
            subclass(HomeRoute::class)
            subclass(LibraryRoute::class)
            subclass(SeriesDetailRoute::class)
            subclass(CollectionDetailRoute::class)
            subclass(ReadingListDetailRoute::class)
            subclass(ReaderRoute.KavitaChapter::class)
            subclass(ReaderRoute.LocalComic::class)
            subclass(SettingsRoute::class)
        }
    }
}

@Composable
fun RuneReaderAppShell(
    authState: AuthState,
    sessionExpiredEvents: Flow<String> = emptyFlow(),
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

    val backStack = rememberNavBackStack(RuneReaderSavedStateConfiguration, initialRoute)
    val snackbarHostState = remember { SnackbarHostState() }
    val latestAuthState by rememberUpdatedState(authState)

    LaunchedEffect(sessionExpiredEvents, navEvents) {
        launch {
            sessionExpiredEvents.collect { expiredServerId ->
                val currentAuth = latestAuthState
                val shouldInterrupt = currentAuth !is AuthState.Authenticated ||
                    currentAuth.profiles.size <= 1 ||
                    currentAuth.activeServerId == expiredServerId
                if (shouldInterrupt && backStack.lastOrNull() !is LoginRoute) {
                    backStack.add(LoginRoute(isReauth = true, reauthServerId = expiredServerId))
                }
            }
        }
        launch {
            navEvents.collect { event ->
                when (event) {
                    is AppNavEvent.OpenLocalComic -> {
                        if (backStack.lastOrNull() is ReaderRoute) {
                            backStack.removeLastOrNull()
                        }
                        backStack.add(event.route)
                    }
                    is AppNavEvent.ShowError -> {
                        snackbarHostState.showSnackbar(getString(event.messageRes))
                    }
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
fun RuneReaderNavHost(
    backStack: NavBackStack<NavKey>,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val currentRoute = backStack.lastOrNull()
    val rootRoute = backStack.firstOrNull()
    val showTopLevelChrome = currentRoute !is LoginRoute && currentRoute !is ReaderRoute

    val layoutType = if (showTopLevelChrome) {
        NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(currentWindowAdaptiveInfoV2())
    } else {
        NavigationSuiteType.None
    }

    val navItemColors = NavigationSuiteDefaults.itemColors(
        navigationBarItemColors = NavigationBarItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        navigationRailItemColors = NavigationRailItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        navigationDrawerItemColors = NavigationDrawerItemDefaults.colors(
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    )

    NavigationSuiteScaffold(
        layoutType = layoutType,
        navigationSuiteItems = {
            TopLevelDestination.entries.forEach { destination ->
                val selected = when (destination) {
                    TopLevelDestination.HOME -> rootRoute == HomeRoute
                    TopLevelDestination.LIBRARY -> rootRoute is LibraryRoute
                    TopLevelDestination.SETTINGS -> rootRoute == SettingsRoute
                }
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
                            contentDescription = stringResource(destination.labelRes),
                        )
                    },
                    label = { Text(text = stringResource(destination.labelRes)) },
                    colors = navItemColors,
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
                        onLoginSuccess = { shouldPop ->
                            if (shouldPop && backStack.size > 1) {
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
                        onOpenSeries = { serverId, seriesId ->
                            backStack.add(SeriesDetailRoute(seriesId = seriesId, serverId = serverId))
                        },
                        onOpenChapter = { serverId, chapterId, seriesId, volumeId, libraryId ->
                            backStack.add(
                                ReaderRoute.KavitaChapter(
                                    chapterId = chapterId,
                                    seriesId = seriesId,
                                    volumeId = volumeId,
                                    libraryId = libraryId,
                                    serverId = serverId,
                                ),
                            )
                        },
                        onOpenLocalComic = { localComicId ->
                            backStack.add(ReaderRoute.LocalComic(localComicId))
                        },
                        onOpenCollection = { serverId, collectionId, title ->
                            backStack.add(CollectionDetailRoute(collectionId = collectionId, title = title, serverId = serverId))
                        },
                        onOpenReadingList = { serverId, readingListId, title ->
                            backStack.add(ReadingListDetailRoute(readingListId = readingListId, title = title, serverId = serverId))
                        },
                        onOpenSettings = {
                            backStack.clear()
                            backStack.add(SettingsRoute)
                        },
                    )
                    libraryEntries(
                        onOpenSeries = { serverId, seriesId ->
                            backStack.add(SeriesDetailRoute(seriesId = seriesId, serverId = serverId))
                        },
                        onOpenChapter = { serverId, chapterId, seriesId, volumeId, libraryId ->
                            backStack.add(
                                ReaderRoute.KavitaChapter(
                                    chapterId = chapterId,
                                    seriesId = seriesId,
                                    volumeId = volumeId,
                                    libraryId = libraryId,
                                    serverId = serverId,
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
                        onAddServer = {
                            backStack.add(LoginRoute(isReauth = false, isAddingServer = true))
                        },
                    )
                    readerEntries(
                        onNavigateBack = {
                            if (backStack.size > 1) {
                                backStack.removeLastOrNull()
                            }
                        },
                        onOpenChapter = { chapterRoute ->
                            if (backStack.lastOrNull() is ReaderRoute) {
                                backStack.removeLastOrNull()
                            }
                            backStack.add(chapterRoute)
                        },
                    )
                    settingsEntries(
                        onOpenLogin = { isReauth, reauthServerId, isAddingServer ->
                            backStack.add(
                                LoginRoute(
                                    isReauth = isReauth,
                                    reauthServerId = reauthServerId,
                                    isAddingServer = isAddingServer,
                                ),
                            )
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
