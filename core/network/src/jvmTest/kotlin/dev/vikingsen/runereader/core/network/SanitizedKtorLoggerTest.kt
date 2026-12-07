package dev.vikingsen.runereader.core.network

import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.preferences.SecureTokens
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SanitizedKtorLoggerTest {

    @Test
    fun `sanitize redacts Authorization Bearer and apiKey query parameters`() {
        val rawHeader = "-> Authorization: Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.abc.def"
        assertEquals("-> Authorization: Bearer ***", SanitizedKtorLogger.sanitize(rawHeader))

        val rawUrl = "REQUEST: https://kavita.example/api/Reader/image?chapterId=7&page=2&apiKey=super-secret-api-key&extractPdf=false"
        assertEquals(
            "REQUEST: https://kavita.example/api/Reader/image?chapterId=7&page=2&apiKey=***&extractPdf=false",
            SanitizedKtorLogger.sanitize(rawUrl),
        )

        val rawJson = """{"username":"alice","password":"my-password","token":"jwt-1","refreshToken":"ref-1","apiKey":"key-1"}"""
        val sanitizedJson = SanitizedKtorLogger.sanitize(rawJson)
        assertFalse(sanitizedJson.contains("my-password"))
        assertFalse(sanitizedJson.contains("jwt-1"))
        assertFalse(sanitizedJson.contains("ref-1"))
        assertFalse(sanitizedJson.contains("key-1"))
        assertTrue(sanitizedJson.contains(""""username":"alice""""))
    }

    @Test
    fun `HttpClient Logging plugin never logs raw Authorization token or apiKey`() = runTest {
        val validJwt = createTestJwt(iatEpochSeconds = 1_000L, expEpochSeconds = 10_000L)
        val secretApiKey = "very-secret-kavita-api-key"
        val secretPassword = "very-secret-password"

        val loggedLines = mutableListOf<String>()
        val logger = SanitizedKtorLogger { line -> loggedLines.add(line) }

        val prefs = FakePreferencesManager(AppPreferences(serverUrl = "https://kavita.example"))
        val tokenStorage = FakeTokenStorage(SecureTokens(accessToken = validJwt, refreshToken = "r", apiKey = secretApiKey))
        val authBus = AuthEventBus()

        val engine = MockEngine {
            respond("ok", HttpStatusCode.OK)
        }

        val client = HttpClientFactory(
            json = createKavitaJson(),
            tokenStorage = tokenStorage,
            preferencesManager = prefs,
            authEventBus = authBus,
            sanitizedLogger = logger,
            nowEpochSeconds = { 1_500L },
        ).create(engine = engine, logLevel = LogLevel.ALL)

        client.get("https://kavita.example/api/Reader/image") {
            parameter("chapterId", 10)
            parameter("page", 1)
            parameter("apiKey", secretApiKey)
            parameter("extractPdf", false)
        }
        client.post("https://kavita.example/api/Account/login") {
            contentType(ContentType.Application.Json)
            setBody("""{"username":"alice","password":"$secretPassword","apiKey":""}""")
        }

        val combinedLogs = loggedLines.joinToString("\n")
        assertTrue(combinedLogs.isNotBlank())
        assertFalse(combinedLogs.contains(validJwt))
        assertFalse(combinedLogs.contains(secretApiKey))
        assertFalse(combinedLogs.contains(secretPassword))
        assertTrue(combinedLogs.contains("Authorization: Bearer ***"))
        assertTrue(combinedLogs.contains("apiKey=***"))
    }
}
