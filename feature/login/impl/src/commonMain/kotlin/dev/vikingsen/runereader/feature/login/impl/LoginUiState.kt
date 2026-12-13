package dev.vikingsen.runereader.feature.login.impl

import androidx.compose.runtime.Immutable
import dev.vikingsen.runereader.core.model.ServerType
import org.jetbrains.compose.resources.StringResource

@Immutable
data class LoginUiState(
    val isReauth: Boolean = false,
    val isAddingServer: Boolean = false,
    val serverType: ServerType = ServerType.KAVITA,
    val serverName: String = "",
    val serverUrl: String = "",
    val normalizedServerUrl: String? = null,
    val username: String = "",
    val password: String = "",
    val isPasswordVisible: Boolean = false,
    val kosyncEnabled: Boolean = true,
    val isLoading: Boolean = false,
    val serverUrlErrorRes: StringResource? = null,
    val usernameErrorRes: StringResource? = null,
    val passwordErrorRes: StringResource? = null,
    val generalErrorRes: StringResource? = null,
    val generalErrorMessage: String? = null,
)

sealed interface LoginEvent {
    data class LoginSuccess(val shouldPop: Boolean) : LoginEvent
    data object LocalOnlySelected : LoginEvent
}
