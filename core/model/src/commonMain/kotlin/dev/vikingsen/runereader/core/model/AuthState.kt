package dev.vikingsen.runereader.core.model

sealed interface AuthState {
    data object Loading : AuthState
    data object Unauthenticated : AuthState
    data object LocalOnly : AuthState
    data class Authenticated(
        val profiles: List<ServerProfile>,
        val activeServerId: String,
        val expiredServerIds: Set<String> = emptySet(),
    ) : AuthState {
        init {
            require(profiles.isNotEmpty()) { "Authenticated state requires at least one ServerProfile" }
        }

        val activeProfile: ServerProfile
            get() = profiles.firstOrNull { it.id == activeServerId } ?: profiles.first()

        val serverUrl: String
            get() = activeProfile.serverUrl

        val username: String
            get() = activeProfile.username

        val sessionExpired: Boolean
            get() = activeProfile.id in expiredServerIds

        fun profileFor(serverId: String): ServerProfile? =
            profiles.firstOrNull { it.id == serverId }

        fun isExpired(serverId: String): Boolean = serverId in expiredServerIds
    }
}
