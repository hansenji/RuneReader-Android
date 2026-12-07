package dev.vikingsen.runereader.core.preferences

import kotlinx.coroutines.flow.Flow

interface TokenStorage {
    val tokensFlow: Flow<SecureTokens>
    suspend fun getTokens(): SecureTokens
    suspend fun saveTokens(tokens: SecureTokens)
    suspend fun clearAuthTokens()
    suspend fun clearAll()
}
