package dev.vikingsen.runereader.core.network

import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.core.preferences.TokenStorage
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.DefaultRequest
import io.ktor.client.plugins.HttpRedirect
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.request.header
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlin.time.Clock

@OptIn(ExperimentalSerializationApi::class)
fun createKavitaJson(): Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    encodeDefaults = true
    explicitNulls = false
    coerceInputValues = true
}

class HttpClientFactory(
    private val json: Json,
    private val tokenStorage: TokenStorage,
    private val preferencesManager: PreferencesManager,
    private val authEventBus: AuthEventBus,
    private val sanitizedLogger: SanitizedKtorLogger = SanitizedKtorLogger(),
    private val nowEpochSeconds: () -> Long = { Clock.System.now().epochSeconds },
) {
    fun create(
        engine: HttpClientEngine? = null,
        logLevel: LogLevel = LogLevel.NONE,
    ): HttpClient {
        val resolvedEngine = engine ?: createDefaultHttpClientEngine()
        return HttpClient(resolvedEngine) {
            expectSuccess = false

            install(HttpRedirect) {
                checkHttpMethod = true
                allowHttpsDowngrade = false
            }

            install(ContentNegotiation) {
                json(json)
            }

            install(HttpTimeout) {
                connectTimeoutMillis = 15_000L
                requestTimeoutMillis = 60_000L
                socketTimeoutMillis = 30_000L
            }

            install(DefaultRequest) {
                header(HttpHeaders.Accept, ContentType.Application.Json.toString())
            }

            install(Logging) {
                logger = sanitizedLogger
                level = logLevel
            }

            install(KavitaAuthPlugin) {
                this.tokenStorage = this@HttpClientFactory.tokenStorage
                this.preferencesManager = this@HttpClientFactory.preferencesManager
                this.authEventBus = this@HttpClientFactory.authEventBus
                this.nowEpochSeconds = this@HttpClientFactory.nowEpochSeconds
            }
        }
    }

    fun createOpdsClient(
        engine: HttpClientEngine? = null,
        logLevel: LogLevel = LogLevel.NONE,
    ): HttpClient {
        val resolvedEngine = engine ?: createDefaultHttpClientEngine()
        return HttpClient(resolvedEngine) {
            expectSuccess = false

            install(HttpRedirect) {
                checkHttpMethod = true
                allowHttpsDowngrade = false
            }

            install(HttpTimeout) {
                connectTimeoutMillis = 15_000L
                requestTimeoutMillis = 120_000L
                socketTimeoutMillis = 30_000L
            }

            install(Logging) {
                logger = sanitizedLogger
                level = logLevel
            }
        }
    }
}
