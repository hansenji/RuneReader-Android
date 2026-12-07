package dev.vikingsen.runereader.core.model

sealed interface AuthState {
    data object Loading : AuthState
    data object Unauthenticated : AuthState
    data object LocalOnly : AuthState
    data class Authenticated(
        val serverUrl: String,
        val username: String,
        val sessionExpired: Boolean = false,
    ) : AuthState
}
