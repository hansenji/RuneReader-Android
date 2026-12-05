package dev.vikingsen.runereader.core.preferences

import kotlin.io.encoding.Base64
import kotlin.time.Clock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

data class JwtClaims(
    val expEpochSeconds: Long?,
    val iatEpochSeconds: Long?,
)

object JwtClaimParser {

    private const val DEFAULT_REFRESH_MARGIN_SECONDS = 60L
    private const val PREEMPTIVE_REFRESH_FRACTION = 0.05

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseClaims(token: String?): JwtClaims? {
        if (token.isNullOrBlank()) return null
        val parts = token.split('.')
        if (parts.size != 3 || parts[1].isBlank()) return null

        return try {
            val payloadBytes = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(parts[1])
            val payloadJson = payloadBytes.decodeToString()
            val element = json.parseToJsonElement(payloadJson) as? JsonObject ?: return null

            val exp = element["exp"]?.let { value ->
                runCatching {
                    value.jsonPrimitive.longOrNull ?: value.jsonPrimitive.doubleOrNull?.toLong()
                }.getOrNull()
            }
            val iat = element["iat"]?.let { value ->
                runCatching {
                    value.jsonPrimitive.longOrNull ?: value.jsonPrimitive.doubleOrNull?.toLong()
                }.getOrNull()
            }

            JwtClaims(expEpochSeconds = exp, iatEpochSeconds = iat)
        } catch (_: Exception) {
            null
        }
    }

    fun shouldRefresh(
        token: String?,
        nowEpochSeconds: Long = Clock.System.now().epochSeconds,
    ): Boolean {
        val claims = parseClaims(token) ?: return true
        val exp = claims.expEpochSeconds ?: return true
        val iat = claims.iatEpochSeconds
        val threshold = if (iat != null && exp > iat) {
            exp - ((exp - iat) * PREEMPTIVE_REFRESH_FRACTION).toLong()
        } else {
            exp - DEFAULT_REFRESH_MARGIN_SECONDS
        }
        return nowEpochSeconds >= threshold
    }
}
