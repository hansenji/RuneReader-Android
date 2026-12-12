package dev.vikingsen.runereader.core.network

import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID
import dev.vikingsen.runereader.core.preferences.SecureTokens
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KavitaAuthPluginTest {

    private val json = createKavitaJson()

    @Test
    fun `proactive 5 percent refresh skips below threshold and refreshes at threshold`() = runTest {
        val currentNow = AtomicLong(1_949L)
        val initialJwt = createTestJwt(iatEpochSeconds = 1_000L, expEpochSeconds = 2_000L) // threshold = 1950
        val refreshedJwt = createTestJwt(iatEpochSeconds = 1_950L, expEpochSeconds = 3_950L)

        val tokenStorage = FakeTokenStorage(
            SecureTokens(
                accessToken = initialJwt,
                refreshToken = "refresh-1",
                apiKey = "preserved-api-key",
            ),
        )
        val prefs = FakePreferencesManager(AppPreferences(serverUrl = "https://kavita.example"))
        val authBus = AuthEventBus()
        val refreshCount = AtomicInteger(0)
        val observedAuthHeaders = mutableListOf<String?>()

        val engine = MockEngine { request ->
            when {
                request.url.encodedPath.endsWith("/api/Account/refresh-token") -> {
                    refreshCount.incrementAndGet()
                    respond(
                        content = """{"token":"$refreshedJwt","refreshToken":"refresh-2"}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                else -> {
                    observedAuthHeaders.add(request.headers[HttpHeaders.Authorization])
                    respond(
                        content = "[]",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
            }
        }

        val client = HttpClientFactory(
            json = json,
            tokenStorage = tokenStorage,
            preferencesManager = prefs,
            authEventBus = authBus,
            nowEpochSeconds = { currentNow.get() },
        ).create(engine = engine, logLevel = LogLevel.NONE)

        // Below threshold (1949 < 1950): no refresh
        val r1 = client.get("https://kavita.example/api/Library/libraries")
        assertEquals(HttpStatusCode.OK, r1.status)
        assertEquals(0, refreshCount.get())
        assertEquals("Bearer $initialJwt", observedAuthHeaders.last())

        // At threshold (1950 >= 1950): proactive refresh before request
        currentNow.set(1_950L)
        val r2 = client.get("https://kavita.example/api/Library/libraries")
        assertEquals(HttpStatusCode.OK, r2.status)
        assertEquals(1, refreshCount.get())
        assertEquals("Bearer $refreshedJwt", observedAuthHeaders.last())

        val stored = tokenStorage.getTokens(DEFAULT_LEGACY_SERVER_ID)
        assertEquals(refreshedJwt, stored.accessToken)
        assertEquals("refresh-2", stored.refreshToken)
        assertEquals("preserved-api-key", stored.apiKey)
    }

    @Test
    fun `concurrent 401 responses perform single-flight mutex refresh and retry once`() = runTest {
        val currentNow = 1_000L
        val oldJwt = createTestJwt(iatEpochSeconds = 900L, expEpochSeconds = 2_000L)
        val newJwt = createTestJwt(iatEpochSeconds = 1_000L, expEpochSeconds = 3_000L)

        val tokenStorage = FakeTokenStorage(
            SecureTokens(
                accessToken = oldJwt,
                refreshToken = "refresh-old",
                apiKey = "keep-me-api-key",
            ),
        )
        val prefs = FakePreferencesManager(AppPreferences(serverUrl = "https://kavita.example"))
        val authBus = AuthEventBus()
        val refreshCount = AtomicInteger(0)
        val libraryCallCount = AtomicInteger(0)

        val engine = MockEngine { request ->
            if (request.url.encodedPath.endsWith("/api/Account/refresh-token")) {
                refreshCount.incrementAndGet()
                delay(40)
                respond(
                    content = """{"token":"$newJwt","refreshToken":"refresh-new"}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            } else {
                libraryCallCount.incrementAndGet()
                val auth = request.headers[HttpHeaders.Authorization]
                if (auth == "Bearer $newJwt") {
                    respond(
                        content = "[]",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                } else {
                    respond(
                        content = "Unauthorized",
                        status = HttpStatusCode.Unauthorized,
                    )
                }
            }
        }

        val client = HttpClientFactory(
            json = json,
            tokenStorage = tokenStorage,
            preferencesManager = prefs,
            authEventBus = authBus,
            nowEpochSeconds = { currentNow },
        ).create(engine = engine, logLevel = LogLevel.NONE)

        val responses = (1..5).map {
            async { client.get("https://kavita.example/api/Library/libraries") }
        }.awaitAll()

        assertTrue(responses.all { it.status == HttpStatusCode.OK })
        assertEquals(1, refreshCount.get())
        assertEquals(10, libraryCallCount.get())

        val stored = tokenStorage.getTokens(DEFAULT_LEGACY_SERVER_ID)
        assertEquals(newJwt, stored.accessToken)
        assertEquals("refresh-new", stored.refreshToken)
        assertEquals("keep-me-api-key", stored.apiKey)
    }

    @Test
    fun `refresh failure clears auth tokens preserving apiKey and emits SessionExpired once`() = runTest {
        val currentNow = 1_000L
        val oldJwt = createTestJwt(iatEpochSeconds = 900L, expEpochSeconds = 2_000L)

        val tokenStorage = FakeTokenStorage(
            SecureTokens(
                accessToken = oldJwt,
                refreshToken = "bad-refresh",
                apiKey = "keep-api-key",
            ),
        )
        val prefs = FakePreferencesManager(AppPreferences(serverUrl = "https://kavita.example"))
        val authBus = AuthEventBus()

        val emittedEvents = mutableListOf<AuthEvent>()
        val collectorJob = launch {
            authBus.events.take(1).toList(emittedEvents)
        }
        // Let collector subscribe before triggering event
        delay(20)

        val refreshCount = AtomicInteger(0)
        val requestCount = AtomicInteger(0)
        val engine = MockEngine { request ->
            if (request.url.encodedPath.endsWith("/api/Account/refresh-token")) {
                refreshCount.incrementAndGet()
                delay(25)
                respond(content = "Invalid refresh token", status = HttpStatusCode.Unauthorized)
            } else {
                requestCount.incrementAndGet()
                respond(content = "Unauthorized", status = HttpStatusCode.Unauthorized)
            }
        }

        val client = HttpClientFactory(
            json = json,
            tokenStorage = tokenStorage,
            preferencesManager = prefs,
            authEventBus = authBus,
            nowEpochSeconds = { currentNow },
        ).create(engine = engine, logLevel = LogLevel.NONE)

        val responses = (1..3).map {
            async { client.get("https://kavita.example/api/Library/libraries") }
        }.awaitAll()

        collectorJob.join()

        assertTrue(responses.all { it.status == HttpStatusCode.Unauthorized })
        assertEquals(1, refreshCount.get())
        assertEquals(3, requestCount.get())
        assertEquals(listOf(AuthEvent.SessionExpired(DEFAULT_LEGACY_SERVER_ID)), emittedEvents)

        val stored = tokenStorage.getTokens(DEFAULT_LEGACY_SERVER_ID)
        assertNull(stored.accessToken)
        assertNull(stored.refreshToken)
        assertEquals("keep-api-key", stored.apiKey)
        assertEquals(1, tokenStorage.clearAuthTokensCount)
    }

    @Test
    fun `unauthenticated endpoints skip auth header and refresh`() = runTest {
        val expiredJwt = createTestJwt(iatEpochSeconds = 100L, expEpochSeconds = 200L)
        val tokenStorage = FakeTokenStorage(
            SecureTokens(accessToken = expiredJwt, refreshToken = "refresh-token", apiKey = "key"),
        )
        val prefs = FakePreferencesManager(AppPreferences(serverUrl = "https://kavita.example"))
        val authBus = AuthEventBus()

        val seenAuthHeaders = mutableListOf<String?>()
        val engine = MockEngine { request ->
            seenAuthHeaders.add(request.headers[HttpHeaders.Authorization])
            respond(
                content = """{"kavitaVersion":"0.8.4"}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }

        val client = HttpClientFactory(
            json = json,
            tokenStorage = tokenStorage,
            preferencesManager = prefs,
            authEventBus = authBus,
            nowEpochSeconds = { 5_000L },
        ).create(engine = engine, logLevel = LogLevel.NONE)

        client.get("https://kavita.example/api/Server/server-info-slim")
        client.post("https://kavita.example/api/Account/login")
        client.post("https://kavita.example/api/Account/refresh-token")

        assertEquals(listOf<String?>(null, null, null), seenAuthHeaders)
    }
}
