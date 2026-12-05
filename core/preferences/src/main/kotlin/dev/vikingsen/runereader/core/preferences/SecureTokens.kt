package dev.vikingsen.runereader.core.preferences

import kotlinx.serialization.Serializable

@Serializable
data class SecureTokens(
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val apiKey: String? = null,
)
