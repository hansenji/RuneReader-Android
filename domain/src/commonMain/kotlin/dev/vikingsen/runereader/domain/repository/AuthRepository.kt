package dev.vikingsen.runereader.domain.repository

import dev.vikingsen.runereader.core.model.AuthState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface AuthRepository {
    val authState: StateFlow<AuthState>
    val sessionExpiredEvents: Flow<String>

    suspend fun login(
        serverUrl: String,
        username: String,
        password: String,
        displayName: String? = null,
        kosyncEnabled: Boolean = true,
    ): Result<Unit>

    suspend fun switchActiveServer(serverId: String)

    suspend fun renameServerProfile(serverId: String, newName: String)

    suspend fun updateServerProfile(
        serverId: String,
        name: String,
        kosyncEnabled: Boolean,
    ) {
        renameServerProfile(serverId, name)
    }

    suspend fun removeServerProfile(serverId: String)

    suspend fun enterLocalOnlyMode()

    suspend fun logout(clearLocalServerSessionOnly: Boolean = false)
}
