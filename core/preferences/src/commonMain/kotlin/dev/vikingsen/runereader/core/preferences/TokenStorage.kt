package dev.vikingsen.runereader.core.preferences

import kotlinx.coroutines.flow.Flow

interface TokenStorage {
    val tokensByServerFlow: Flow<Map<String, SecureTokens>>
    suspend fun getAllTokens(): Map<String, SecureTokens>
    suspend fun getTokens(serverId: String): SecureTokens
    suspend fun saveTokens(serverId: String, tokens: SecureTokens)
    suspend fun clearAuthTokens(serverId: String)
    suspend fun removeServerTokens(serverId: String)
    suspend fun clearAll()
    suspend fun getOpdsPassword(catalogId: String): String? = null
    suspend fun saveOpdsPassword(catalogId: String, password: String) {}
    suspend fun removeOpdsPassword(catalogId: String) {}
    suspend fun getKosyncPassword(): String? = null
    suspend fun saveKosyncPassword(password: String) {}
    suspend fun removeKosyncPassword() {}
}
