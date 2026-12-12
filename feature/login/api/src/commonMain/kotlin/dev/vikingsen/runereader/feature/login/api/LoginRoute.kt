package dev.vikingsen.runereader.feature.login.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data class LoginRoute(
    val isReauth: Boolean = false,
    val reauthServerId: String? = null,
    val isAddingServer: Boolean = false,
) : NavKey
