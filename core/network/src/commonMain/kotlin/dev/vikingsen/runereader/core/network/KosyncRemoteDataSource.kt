package dev.vikingsen.runereader.core.network

import dev.vikingsen.runereader.core.model.KosyncConfig
import dev.vikingsen.runereader.core.model.KosyncRemoteProgress
import dev.vikingsen.runereader.core.model.KosyncServerType
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.encodeUtf8

class KosyncRemoteDataSource(
    private val httpClient: HttpClient,
    private val json: Json = createKavitaJson(),
) {

    suspend fun authorize(
        config: KosyncConfig,
        password: String?,
    ): Result<Unit> = runCatchingCancellable {
        val baseUrl = normalizeBaseUrl(config.serverUrl, config.serverType)
        require(baseUrl.isNotBlank()) { "KOSync server URL is required" }
        val response = httpClient.get("$baseUrl/users/auth") {
            applyKosyncHeaders(config, password)
        }
        if (!response.status.isSuccess()) {
            throw KosyncHttpException(
                statusCode = response.status.value,
                message = buildHttpErrorMessage("Authorization failed", response.status, response.bodyAsText()),
            )
        }
    }

    suspend fun register(
        config: KosyncConfig,
        password: String,
    ): Result<Unit> = runCatchingCancellable {
        require(config.serverType == KosyncServerType.STANDARD) {
            "Account registration is only supported for standard KOSync servers"
        }
        val baseUrl = normalizeBaseUrl(config.serverUrl, config.serverType)
        require(baseUrl.isNotBlank()) { "KOSync server URL is required" }
        require(config.username.isNotBlank()) { "Username is required" }
        require(password.isNotBlank()) { "Password is required" }

        val payload = KosyncRegisterRequest(
            username = config.username.trim(),
            password = KosyncHasher.md5Hex(password),
        )
        val response = httpClient.post("$baseUrl/users/create") {
            header(HttpHeaders.Accept, KOSYNC_ACCEPT_HEADER)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(KosyncRegisterRequest.serializer(), payload))
        }
        if (!response.status.isSuccess()) {
            throw KosyncHttpException(
                statusCode = response.status.value,
                message = buildHttpErrorMessage("Registration failed", response.status, response.bodyAsText()),
            )
        }
    }

    suspend fun getProgress(
        config: KosyncConfig,
        password: String?,
        document: String,
    ): Result<KosyncRemoteProgress?> = runCatchingCancellable {
        val baseUrl = normalizeBaseUrl(config.serverUrl, config.serverType)
        require(baseUrl.isNotBlank()) { "KOSync server URL is required" }
        val encodedDoc = document.encodeURLPathPart()
        val response = httpClient.get("$baseUrl/syncs/progress/$encodedDoc") {
            applyKosyncHeaders(config, password)
        }
        if (response.status == HttpStatusCode.NotFound || response.status == HttpStatusCode.NoContent) {
            return@runCatchingCancellable null
        }
        if (!response.status.isSuccess()) {
            throw KosyncHttpException(
                statusCode = response.status.value,
                message = buildHttpErrorMessage("Failed to fetch KOSync progress", response.status, response.bodyAsText()),
            )
        }
        val body = response.bodyAsText().trim()
        if (body.isEmpty() || body == "{}") {
            return@runCatchingCancellable null
        }
        val dto = json.decodeFromString(KosyncProgressResponse.serializer(), body)
        val percentage = dto.percentage ?: return@runCatchingCancellable null
        KosyncRemoteProgress(
            document = dto.document?.takeIf { it.isNotBlank() } ?: document,
            progress = dto.progress.orEmpty(),
            percentage = percentage.coerceIn(0.0, 1.0),
            device = dto.device.orEmpty(),
            deviceId = dto.deviceId.orEmpty(),
            timestampEpochSeconds = dto.timestamp ?: 0L,
        )
    }

    suspend fun putProgress(
        config: KosyncConfig,
        password: String?,
        document: String,
        progress: String,
        percentage: Double,
    ): Result<Long?> = runCatchingCancellable {
        val baseUrl = normalizeBaseUrl(config.serverUrl, config.serverType)
        require(baseUrl.isNotBlank()) { "KOSync server URL is required" }
        val payload = KosyncProgressRequest(
            document = document,
            progress = progress,
            percentage = percentage.coerceIn(0.0, 1.0),
            device = config.deviceName.ifBlank { "Rune Reader" },
            deviceId = config.deviceId.ifBlank { "runereader" },
        )
        val response = httpClient.put("$baseUrl/syncs/progress") {
            applyKosyncHeaders(config, password)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(KosyncProgressRequest.serializer(), payload))
        }
        if (!response.status.isSuccess()) {
            throw KosyncHttpException(
                statusCode = response.status.value,
                message = buildHttpErrorMessage("Failed to push KOSync progress", response.status, response.bodyAsText()),
            )
        }
        val body = response.bodyAsText().trim()
        if (body.isEmpty() || body == "{}") {
            return@runCatchingCancellable null
        }
        runCatching {
            json.decodeFromString(KosyncPutResponse.serializer(), body).timestamp
        }.getOrNull()
    }

    private fun HttpRequestBuilder.applyKosyncHeaders(
        config: KosyncConfig,
        password: String?,
    ) {
        header(HttpHeaders.Accept, KOSYNC_ACCEPT_HEADER)
        when (config.serverType) {
            KosyncServerType.CALIBRE_WEB_AUTOMATED -> {
                if (config.username.isNotBlank() && !password.isNullOrEmpty()) {
                    val encoded = "${config.username.trim()}:$password".encodeUtf8().base64()
                    header(HttpHeaders.Authorization, "Basic $encoded")
                }
            }
            KosyncServerType.STANDARD,
            KosyncServerType.KAVITA,
            -> {
                if (config.username.isNotBlank()) {
                    header(HEADER_AUTH_USER, config.username.trim())
                }
                if (!password.isNullOrEmpty()) {
                    header(HEADER_AUTH_KEY, KosyncHasher.md5Hex(password))
                }
            }
        }
    }

    private fun buildHttpErrorMessage(
        prefix: String,
        status: HttpStatusCode,
        body: String,
    ): String {
        val parsedMessage = runCatching {
            json.decodeFromString(KosyncErrorResponse.serializer(), body).message
        }.getOrNull()?.takeIf { it.isNotBlank() }
        return if (parsedMessage != null) {
            "$prefix (${status.value}): $parsedMessage"
        } else {
            "$prefix (HTTP ${status.value})"
        }
    }

    private inline fun <T> runCatchingCancellable(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }

    @Serializable
    private data class KosyncRegisterRequest(
        val username: String,
        val password: String,
    )

    @Serializable
    private data class KosyncProgressRequest(
        val document: String,
        val progress: String,
        val percentage: Double,
        val device: String,
        @SerialName("device_id") val deviceId: String,
    )

    @Serializable
    private data class KosyncProgressResponse(
        val document: String? = null,
        val progress: String? = null,
        val percentage: Double? = null,
        val device: String? = null,
        @SerialName("device_id") val deviceId: String? = null,
        val timestamp: Long? = null,
    )

    @Serializable
    private data class KosyncPutResponse(
        val document: String? = null,
        val timestamp: Long? = null,
    )

    @Serializable
    private data class KosyncErrorResponse(
        val message: String? = null,
        val code: Int? = null,
    )

    companion object {
        const val DEFAULT_STANDARD_SERVER_URL = "https://sync.koreader.rocks"
        const val KOSYNC_ACCEPT_HEADER = "application/vnd.koreader.v1+json"
        const val HEADER_AUTH_USER = "x-auth-user"
        const val HEADER_AUTH_KEY = "x-auth-key"

        fun normalizeBaseUrl(
            rawUrl: String,
            serverType: KosyncServerType,
        ): String {
            var trimmed = rawUrl.trim().trimEnd('/')
            if (trimmed.isBlank()) return ""
            if (!trimmed.startsWith("http://", ignoreCase = true) &&
                !trimmed.startsWith("https://", ignoreCase = true)
            ) {
                trimmed = "https://$trimmed"
            }
            if (serverType == KosyncServerType.CALIBRE_WEB_AUTOMATED &&
                !trimmed.endsWith("/kosync", ignoreCase = true)
            ) {
                trimmed = "$trimmed/kosync"
            }
            return trimmed
        }
    }
}

class KosyncHttpException(
    val statusCode: Int,
    override val message: String,
) : Exception(message)
