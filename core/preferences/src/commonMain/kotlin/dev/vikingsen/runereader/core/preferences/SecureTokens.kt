package dev.vikingsen.runereader.core.preferences

import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID
import kotlinx.serialization.Serializable

@Serializable
data class SecureTokens(
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val apiKey: String? = null,
)

@Serializable
data class SecureTokenStore(
    val tokensByServer: Map<String, SecureTokens> = emptyMap(),
    val opdsPasswordsByCatalog: Map<String, String> = emptyMap(),
    val kosyncPassword: String? = null,
    // Legacy single-server fields retained for backward-compatible deserialization of pre-multi-server secure_tokens.pb
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val apiKey: String? = null,
) {
    fun normalized(): Map<String, SecureTokens> {
        if (tokensByServer.isNotEmpty()) return tokensByServer
        if (accessToken != null || refreshToken != null || apiKey != null) {
            return mapOf(
                DEFAULT_LEGACY_SERVER_ID to SecureTokens(
                    accessToken = accessToken,
                    refreshToken = refreshToken,
                    apiKey = apiKey,
                ),
            )
        }
        return emptyMap()
    }
}
