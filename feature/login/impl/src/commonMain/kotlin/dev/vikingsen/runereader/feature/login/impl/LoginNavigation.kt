package dev.vikingsen.runereader.feature.login.impl

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dev.vikingsen.runereader.feature.login.api.LoginRoute
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

fun EntryProviderScope<NavKey>.loginEntries(
    onLoginSuccess: (shouldPop: Boolean) -> Unit,
    onLocalOnly: () -> Unit,
    onNavigateBack: () -> Unit,
) {
    entry<LoginRoute> { route ->
        val viewModel: LoginViewModel = koinViewModel(
            key = "login_${route.isReauth}_${route.reauthServerId}_${route.isAddingServer}",
        ) {
            parametersOf(route)
        }
        LoginRouteScreen(
            viewModel = viewModel,
            onLoginSuccess = onLoginSuccess,
            onLocalOnly = onLocalOnly,
            onNavigateBack = onNavigateBack,
        )
    }
}
