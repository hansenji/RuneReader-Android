package dev.vikingsen.runereader.feature.settings.impl.navigation

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dev.vikingsen.runereader.feature.settings.api.SettingsRoute
import dev.vikingsen.runereader.feature.settings.impl.SettingsRouteScreen
import org.koin.compose.viewmodel.koinViewModel

fun EntryProviderScope<NavKey>.settingsEntries(
    onOpenLogin: (isReauth: Boolean, reauthServerId: String?, isAddingServer: Boolean) -> Unit,
) {
    entry<SettingsRoute> {
        SettingsRouteScreen(
            viewModel = koinViewModel(),
            onOpenLogin = onOpenLogin,
        )
    }
}
