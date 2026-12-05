package dev.vikingsen.runereader.feature.login.impl

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable

@Immutable
data class LoginUiState(
    val isReauth: Boolean = false,
    val serverUrl: String = "",
    val normalizedServerUrl: String? = null,
    val username: String = "",
    val password: String = "",
    val isPasswordVisible: Boolean = false,
    val isLoading: Boolean = false,
    @param:StringRes val serverUrlErrorRes: Int? = null,
    @param:StringRes val usernameErrorRes: Int? = null,
    @param:StringRes val passwordErrorRes: Int? = null,
    @param:StringRes val generalErrorRes: Int? = null,
)

sealed interface LoginEvent {
    data class LoginSuccess(val isReauth: Boolean) : LoginEvent
    data object LocalOnlySelected : LoginEvent
}
