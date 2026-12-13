package dev.vikingsen.runereader.core.network

import dev.vikingsen.runereader.core.model.KosyncConfig
import dev.vikingsen.runereader.core.model.KosyncServerType
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import okio.ByteString.Companion.encodeUtf8
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KosyncRemoteDataSourceTest {

    @Test
    fun `partialMd5 samples KOReader offsets accurately`() {
        val data = ByteArray(10_000) { idx -> (idx % 251).toByte() }
        val actual = KosyncHasher.partialMd5 { offset, buffer ->
            val start = offset.toInt()
            if (start >= data.size) return@partialMd5 0
            val count = minOf(buffer.size, data.size - start)
            data.copyInto(buffer, 0, start, start + count)
            count
        }

        // Offsets for 10,000-byte file: 0 (1024B), 1024 (1024B), 4096 (1024B); 16384 >= 10000 stops
        val expectedBytes = data.copyOfRange(0, 1024) +
            data.copyOfRange(1024, 2048) +
            data.copyOfRange(4096, 5120)
        val expected = okio.ByteString.of(*expectedBytes).md5().hex()
        assertEquals(expected, actual)
    }

    @Test
    fun `normalizeBaseUrl appends kosync for Calibre-Web-Automated when omitted`() {
        assertEquals(
            "https://cwa.example.com/kosync",
            KosyncRemoteDataSource.normalizeBaseUrl("cwa.example.com/", KosyncServerType.CALIBRE_WEB_AUTOMATED),
        )
        assertEquals(
            "http://192.168.1.50:8083/kosync",
            KosyncRemoteDataSource.normalizeBaseUrl("http://192.168.1.50:8083/kosync/", KosyncServerType.CALIBRE_WEB_AUTOMATED),
        )
        assertEquals(
            "https://sync.koreader.rocks",
            KosyncRemoteDataSource.normalizeBaseUrl("https://sync.koreader.rocks/", KosyncServerType.STANDARD),
        )
        assertEquals(
            "https://kavita.example.com/api/koreader/secret-key",
            KosyncRemoteDataSource.normalizeBaseUrl("https://kavita.example.com/api/koreader/secret-key/", KosyncServerType.KAVITA),
        )
    }

    @Test
    fun `standard server uses x-auth-user and MD5 x-auth-key headers`() = runTest {
        var capturedUrl: String? = null
        var capturedUser: String? = null
        var capturedKey: String? = null
        var capturedAccept: String? = null
        var capturedAuth: String? = null

        val engine = MockEngine { request ->
            capturedUrl = request.url.toString()
            capturedUser = request.headers[KosyncRemoteDataSource.HEADER_AUTH_USER]
            capturedKey = request.headers[KosyncRemoteDataSource.HEADER_AUTH_KEY]
            capturedAccept = request.headers[HttpHeaders.Accept]
            capturedAuth = request.headers[HttpHeaders.Authorization]
            respond(
                content = """{"document":"doc123","progress":"42","percentage":0.5,"device":"Kobo","device_id":"k1","timestamp":1700000000}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }

        val dataSource = KosyncRemoteDataSource(HttpClient(engine))
        val config = KosyncConfig(
            enabled = true,
            serverType = KosyncServerType.STANDARD,
            serverUrl = "https://sync.koreader.rocks",
            username = "alice",
            deviceName = "Rune Reader",
            deviceId = "rr-1",
        )

        val progress = dataSource.getProgress(config, "s3cr3t", "doc123").getOrThrow()

        assertEquals("https://sync.koreader.rocks/syncs/progress/doc123", capturedUrl)
        assertEquals("alice", capturedUser)
        assertEquals(KosyncHasher.md5Hex("s3cr3t"), capturedKey)
        assertEquals(KosyncRemoteDataSource.KOSYNC_ACCEPT_HEADER, capturedAccept)
        assertNull(capturedAuth)
        assertEquals(0.5, progress!!.percentage, 0.0001)
        assertEquals("42", progress.progress)
        assertEquals("Kobo", progress.device)
    }

    @Test
    fun `Calibre-Web-Automated uses HTTP Basic Auth and kosync path`() = runTest {
        var capturedUrl: String? = null
        var capturedAuth: String? = null
        var capturedUserHeader: String? = null
        var capturedMethod: HttpMethod? = null

        val engine = MockEngine { request ->
            capturedUrl = request.url.toString()
            capturedAuth = request.headers[HttpHeaders.Authorization]
            capturedUserHeader = request.headers[KosyncRemoteDataSource.HEADER_AUTH_USER]
            capturedMethod = request.method
            respond(
                content = """{"document":"doc999","timestamp":1700000123}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }

        val dataSource = KosyncRemoteDataSource(HttpClient(engine))
        val config = KosyncConfig(
            enabled = true,
            serverType = KosyncServerType.CALIBRE_WEB_AUTOMATED,
            serverUrl = "http://cwa.local:8083",
            username = "reader",
            deviceName = "Pixel",
            deviceId = "dev-1",
        )

        val ts = dataSource.putProgress(
            config = config,
            password = "pass",
            document = "doc999",
            progress = "12",
            percentage = 0.25,
        ).getOrThrow()

        assertEquals("http://cwa.local:8083/kosync/syncs/progress", capturedUrl)
        assertEquals(HttpMethod.Put, capturedMethod)
        assertEquals("Basic ${"reader:pass".encodeUtf8().base64()}", capturedAuth)
        assertNull(capturedUserHeader)
        assertEquals(1700000123L, ts)
    }

    @Test
    fun `getProgress returns null on 404 or empty JSON`() = runTest {
        val engine = MockEngine { _ ->
            respond(
                content = "{}",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }
        val dataSource = KosyncRemoteDataSource(HttpClient(engine))
        val config = KosyncConfig(
            enabled = true,
            serverType = KosyncServerType.KAVITA,
            serverUrl = "https://kavita.example.com/api/koreader/my-key",
        )

        val result = dataSource.getProgress(config, null, "unknown-doc").getOrThrow()
        assertNull(result)
    }

    @Test
    fun `SanitizedKtorLogger redacts x-auth-key and Basic Authorization headers`() {
        val log = """
            Authorization: Basic dXNlcjpwYXNz
            x-auth-key: 5f4dcc3b5aa765d61d8327deb882cf99
        """.trimIndent()
        val sanitized = SanitizedKtorLogger.sanitize(log)
        assertTrue(sanitized.contains("Authorization: ***"))
        assertTrue(sanitized.contains("x-auth-key: ***"))
        assertTrue(!sanitized.contains("dXNlcjpwYXNz"))
        assertTrue(!sanitized.contains("5f4dcc3b5aa765d61d8327deb882cf99"))
    }
}
