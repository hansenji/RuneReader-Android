package dev.vikingsen.runereader.core.network

import dev.vikingsen.runereader.core.network.dto.RefreshTokenRequest
import dev.vikingsen.runereader.core.network.dto.TokenRefreshResponse
import dev.vikingsen.runereader.core.preferences.JwtClaimParser
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.core.preferences.SecureTokens
import dev.vikingsen.runereader.core.preferences.TokenStorage
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.hostWithPortIfSpecified
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock

class KavitaAuthConfig {
    lateinit var tokenStorage: TokenStorage
    lateinit var preferencesManager: PreferencesManager
    lateinit var authEventBus: AuthEventBus
    var nowEpochSeconds: () -> Long = { Clock.System.now().epochSeconds }
    var refreshMutex: Mutex = Mutex()
}

private val UNAUTHENTICATED_SUFFIXES = listOf(
    "/api/account/login",
    "/api/account/refresh-token",
    "/api/server/server-info-slim",
)

private sealed interface RefreshOutcome {
    data class Success(val accessToken: String) : RefreshOutcome
    data object SessionExpired : RefreshOutcome
    data object TransientFailure : RefreshOutcome
}

val KavitaAuthPlugin = createClientPlugin("KavitaAuth", ::KavitaAuthConfig) {
    val tokenStorage = pluginConfig.tokenStorage
    val preferencesManager = pluginConfig.preferencesManager
    val authEventBus = pluginConfig.authEventBus
    val nowEpochSeconds = pluginConfig.nowEpochSeconds
    val refreshMutex = pluginConfig.refreshMutex

    suspend fun performRefresh(
        client: HttpClient,
        latestTokens: SecureTokens,
        originalRequest: HttpRequestBuilder,
    ): RefreshOutcome {
        val currentAccess = latestTokens.accessToken
        val currentRefresh = latestTokens.refreshToken
        if (currentAccess.isNullOrBlank() && currentRefresh.isNullOrBlank()) {
            return RefreshOutcome.TransientFailure
        }
        if (currentAccess.isNullOrBlank() || currentRefresh.isNullOrBlank()) {
            tokenStorage.clearAuthTokens()
            authEventBus.emit(AuthEvent.SessionExpired)
            return RefreshOutcome.SessionExpired
        }

        val configuredBase = preferencesManager.getServerUrl()?.trimEnd('/')
        val builtOriginalUrl = originalRequest.url.build()
        val fallbackOrigin = "${builtOriginalUrl.protocol.name}://${builtOriginalUrl.hostWithPortIfSpecified}"
        val baseUrl = if (!configuredBase.isNullOrBlank()) configuredBase else fallbackOrigin
        val refreshUrl = "$baseUrl/api/Account/refresh-token"

        return try {
            val response = client.post(refreshUrl) {
                contentType(ContentType.Application.Json)
                setBody(RefreshTokenRequest(token = currentAccess, refreshToken = currentRefresh))
            }
            if (response.status.isSuccess()) {
                val refreshed = response.body<TokenRefreshResponse>()
                tokenStorage.saveTokens(
                    latestTokens.copy(
                        accessToken = refreshed.token,
                        refreshToken = refreshed.refreshToken,
                    ),
                )
                RefreshOutcome.Success(refreshed.token)
            } else if (response.status.value in 400..499) {
                tokenStorage.clearAuthTokens()
                authEventBus.emit(AuthEvent.SessionExpired)
                RefreshOutcome.SessionExpired
            } else {
                RefreshOutcome.TransientFailure
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            RefreshOutcome.TransientFailure
        }
    }

    on(Send) { request ->
        val normalizedPath = request.url.build().encodedPath.trimEnd('/').lowercase()
        if (UNAUTHENTICATED_SUFFIXES.any { normalizedPath.endsWith(it) }) {
            return@on proceed(request)
        }

        val initialTokens = tokenStorage.getTokens()
        var activeAccessToken = initialTokens.accessToken
        var sessionExpiredInLayer1 = false

        if (!activeAccessToken.isNullOrBlank() && JwtClaimParser.shouldRefresh(activeAccessToken, nowEpochSeconds())) {
            refreshMutex.withLock {
                val latestTokens = tokenStorage.getTokens()
                val latestAccess = latestTokens.accessToken
                if (!latestAccess.isNullOrBlank() && !JwtClaimParser.shouldRefresh(latestAccess, nowEpochSeconds())) {
                    activeAccessToken = latestAccess
                } else if (!latestAccess.isNullOrBlank() || !latestTokens.refreshToken.isNullOrBlank()) {
                    when (val outcome = performRefresh(client, latestTokens, request)) {
                        is RefreshOutcome.Success -> activeAccessToken = outcome.accessToken
                        RefreshOutcome.SessionExpired -> {
                            activeAccessToken = null
                            sessionExpiredInLayer1 = true
                        }
                        RefreshOutcome.TransientFailure -> Unit
                    }
                } else {
                    activeAccessToken = null
                }
            }
        }

        if (!activeAccessToken.isNullOrBlank()) {
            request.headers.remove(HttpHeaders.Authorization)
            request.header(HttpHeaders.Authorization, "Bearer $activeAccessToken")
        }

        val call = proceed(request)
        if (call.response.status != HttpStatusCode.Unauthorized || sessionExpiredInLayer1) {
            return@on call
        }

        val failedWithToken = activeAccessToken
        var retryToken: String? = null

        refreshMutex.withLock {
            val latestTokens = tokenStorage.getTokens()
            val latestAccess = latestTokens.accessToken
            if (!latestAccess.isNullOrBlank() &&
                latestAccess != failedWithToken &&
                !JwtClaimParser.shouldRefresh(latestAccess, nowEpochSeconds())
            ) {
                retryToken = latestAccess
            } else if (!latestAccess.isNullOrBlank() || !latestTokens.refreshToken.isNullOrBlank()) {
                when (val outcome = performRefresh(client, latestTokens, request)) {
                    is RefreshOutcome.Success -> retryToken = outcome.accessToken
                    RefreshOutcome.SessionExpired, RefreshOutcome.TransientFailure -> retryToken = null
                }
            }
        }

        if (!retryToken.isNullOrBlank()) {
            request.headers.remove(HttpHeaders.Authorization)
            request.header(HttpHeaders.Authorization, "Bearer $retryToken")
            return@on proceed(request)
        }

        call
    }
}
