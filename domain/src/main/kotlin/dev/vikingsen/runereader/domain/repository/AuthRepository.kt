package dev.vikingsen.runereader.domain.repository

import dev.vikingsen.runereader.core.model.AuthState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface AuthRepository {
    val authState: StateFlow<AuthState>
    val sessionExpiredEvents: Flow<Unit>

    suspend fun login(
        serverUrl: String,
        username: String,
        password: String,
    ): Result<Unit>

    suspend fun enterLocalOnlyMode()

    suspend fun logout(clearLocalServerSessionOnly: Boolean = false)
}
