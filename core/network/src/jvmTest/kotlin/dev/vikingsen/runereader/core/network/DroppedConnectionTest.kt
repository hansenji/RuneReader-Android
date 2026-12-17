package dev.vikingsen.runereader.core.network

import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID
import dev.vikingsen.runereader.core.preferences.SecureTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

/**
 * Downloads whose connection drops while chunks are still being processed must fail, not end early as if complete.
 * Uses the real engine, because the mock engine cannot drop a connection.
 */
class DroppedConnectionTest {

    private val json = createKavitaJson()
    private val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress()).also { server ->
        thread(isDaemon = true) {
            runCatching {
                while (true) {
                    server.accept().use { socket ->
                        socket.getInputStream().read(ByteArray(8_192))
                        socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 500000\r\n\r\n".encodeToByteArray())
                        socket.getOutputStream().write(ByteArray(200_000))
                    }
                }
            }
        }
    }
    private val baseUrl = "http://127.0.0.1:${server.localPort}"
    private val prefs = FakePreferencesManager(AppPreferences(serverUrl = baseUrl))
    private val tokenStorage = FakeTokenStorage(
        SecureTokens(
            accessToken = createTestJwt(iatEpochSeconds = 1_000L, expEpochSeconds = 10_000L),
            refreshToken = "r",
            apiKey = "k",
        ),
    )
    private val clientFactory = HttpClientFactory(
        json = json,
        tokenStorage = tokenStorage,
        preferencesManager = prefs,
        authEventBus = AuthEventBus(),
        nowEpochSeconds = { 1_500L },
    )

    @After
    fun tearDown() = server.close()

    @Test
    fun `Kavita chapter and PDF downloads`() = runBlocking {
        clientFactory.create().use { client ->
            val remote = KavitaRemoteDataSource(client, json, prefs, tokenStorage)
            val slowConsumer: suspend (ByteArray, Int) -> Unit = { _, _ -> delay(50L) }

            assertFailsWithIOException(
                runCatching { remote.downloadChapterArchive(DEFAULT_LEGACY_SERVER_ID, 404, slowConsumer) },
            )
            assertFailsWithIOException(
                runCatching { remote.downloadChapterPdf(DEFAULT_LEGACY_SERVER_ID, 404, onChunk = slowConsumer) },
            )
        }
    }

    @Test
    fun `OPDS download`() = runBlocking {
        clientFactory.createOpdsClient().use { client ->
            val remote = OpdsRemoteDataSource(client, prefs, tokenStorage)

            val result = remote.downloadAcquisition("$baseUrl/book.cbz", Buffer()) { _, _ -> Thread.sleep(50L) }

            assertFailsWithIOException(result)
            assertEquals(READABLE_MESSAGE, result.exceptionOrNull()?.message)
        }
    }

    @Test
    fun `dictionary download`() = runBlocking {
        clientFactory.createOpdsClient().use { client ->
            val remote = DictionaryRemoteDataSource(client, json)

            val result = remote.downloadArchive("$baseUrl/dictionary.zip", Buffer()) { _, _ -> Thread.sleep(50L) }

            assertFailsWithIOException(result)
            assertEquals(READABLE_MESSAGE, result.exceptionOrNull()?.message)
        }
    }

    private fun assertFailsWithIOException(result: Result<*>) =
        assertTrue("Expected an IOException, got $result", result.exceptionOrNull() is IOException)

    private companion object {
        const val READABLE_MESSAGE = "Download failed. Check your connection and try again."
    }
}
