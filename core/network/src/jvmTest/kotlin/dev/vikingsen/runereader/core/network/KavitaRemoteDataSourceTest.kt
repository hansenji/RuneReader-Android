package dev.vikingsen.runereader.core.network

import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID
import dev.vikingsen.runereader.core.network.dto.FilterStatementDto
import dev.vikingsen.runereader.core.network.dto.FilterV2Dto
import dev.vikingsen.runereader.core.network.dto.KavitaFilterConstants
import dev.vikingsen.runereader.core.network.dto.MarkMultipleDto
import dev.vikingsen.runereader.core.network.dto.ProgressDto
import dev.vikingsen.runereader.core.preferences.SecureTokens
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

class KavitaRemoteDataSourceTest {

    private val json = createKavitaJson()
    private val validJwt = createTestJwt(iatEpochSeconds = 1_000L, expEpochSeconds = 10_000L)

    @Test
    fun `login and connectivity check target candidate baseUrl directly`() = runTest {
        val prefs = FakePreferencesManager(AppPreferences(serverUrl = "https://stale.example"))
        val tokenStorage = FakeTokenStorage()
        val authBus = AuthEventBus()

        val requestedUrls = mutableListOf<String>()
        val engine = MockEngine { request ->
            requestedUrls.add(request.url.toString())
            when {
                request.url.encodedPath.endsWith("/api/Server/server-info-slim") -> {
                    respond(
                        content = """{"installId":"abc","kavitaVersion":"0.8.4.0","isDocker":true}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                request.url.encodedPath.endsWith("/api/Account/login") -> {
                    val bodyText = (request.body as TextContent).text
                    assertTrue(bodyText.contains(""""username":"alice""""))
                    assertTrue(bodyText.contains("\"apiKey\":\"\""))
                    respond(
                        content = """
                            {
                              "username": "alice",
                              "email": "alice@example.com",
                              "token": "$validJwt",
                              "refreshToken": "ref-123",
                              "apiKey": "key-123",
                              "kavitaVersion": "0.8.4.0"
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                else -> respond("Not found", HttpStatusCode.NotFound)
            }
        }

        val client = HttpClientFactory(
            json = json,
            tokenStorage = tokenStorage,
            preferencesManager = prefs,
            authEventBus = authBus,
            nowEpochSeconds = { 1_500L },
        ).create(engine = engine, logLevel = LogLevel.NONE)

        val remote = KavitaRemoteDataSource(client, json, prefs, tokenStorage)

        val info = remote.checkServerConnectivity("http://192.168.1.50:5000/")
        assertEquals("0.8.4.0", info.kavitaVersion)
        assertTrue(info.isDocker)

        val user = remote.login("https://candidate.example/kavita/", "alice", "secret-pass")
        assertEquals("alice", user.username)
        assertEquals(validJwt, user.token)
        assertEquals("ref-123", user.refreshToken)
        assertEquals("key-123", user.apiKey)

        assertEquals(
            listOf(
                "http://192.168.1.50:5000/api/Server/server-info-slim",
                "https://candidate.example/kavita/api/Account/login",
            ),
            requestedUrls,
        )
    }

    @Test
    fun `FilterV2Dto serializes defaults and getSeriesAllV2 parses Pagination header`() = runTest {
        val defaultFilter = FilterV2Dto(
            statements = listOf(
                FilterStatementDto(
                    comparison = KavitaFilterConstants.COMPARISON_EQUAL,
                    field = KavitaFilterConstants.FIELD_LIBRARIES,
                    value = "3",
                ),
            ),
        )
        val encoded = json.encodeToString(defaultFilter)
        val root = json.parseToJsonElement(encoded) as JsonObject
        assertEquals(0, root["id"]?.jsonPrimitive?.int)
        assertEquals(0, root["combination"]?.jsonPrimitive?.int)
        assertEquals(0, root["limitTo"]?.jsonPrimitive?.int)
        assertEquals(1, root["sortOptions"]?.jsonObject?.get("sortField")?.jsonPrimitive?.int)
        assertEquals(true, root["sortOptions"]?.jsonObject?.get("isAscending")?.jsonPrimitive?.boolean)

        val prefs = FakePreferencesManager(AppPreferences(serverUrl = "https://kavita.example"))
        val tokenStorage = FakeTokenStorage(SecureTokens(accessToken = validJwt, refreshToken = "r", apiKey = "k"))
        val authBus = AuthEventBus()

        var capturedQueryParams: Map<String, List<String>>? = null
        var capturedBodyText = ""

        val engine = MockEngine { request ->
            capturedQueryParams = request.url.parameters.entries().associate { it.key to it.value }
            capturedBodyText = (request.body as TextContent).text
            respond(
                content = """
                    [
                      {
                        "id": 42,
                        "name": "Dune",
                        "localizedName": "Dune",
                        "sortName": "Dune",
                        "pages": 120,
                        "pagesRead": 30,
                        "libraryId": 3,
                        "libraryName": "Comics",
                        "format": 1,
                        "wantToRead": true
                      }
                    ]
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(
                    HttpHeaders.ContentType to listOf(ContentType.Application.Json.toString()),
                    "Pagination" to listOf("""{"currentPage":2,"itemsPerPage":20,"totalItems":45,"totalPages":3}"""),
                ),
            )
        }

        val client = HttpClientFactory(
            json = json,
            tokenStorage = tokenStorage,
            preferencesManager = prefs,
            authEventBus = authBus,
            nowEpochSeconds = { 1_500L },
        ).create(engine = engine, logLevel = LogLevel.NONE)

        val remote = KavitaRemoteDataSource(client, json, prefs, tokenStorage)
        val page = remote.getSeriesAllV2(serverId = DEFAULT_LEGACY_SERVER_ID, pageNumber = 2, pageSize = 20, filter = defaultFilter)

        assertFalse(capturedQueryParams?.containsKey("libraryId") == true)
        assertFalse(capturedQueryParams?.containsKey("context") == true)
        assertEquals(listOf("2"), capturedQueryParams?.get("pageNumber"))
        assertEquals(listOf("20"), capturedQueryParams?.get("pageSize"))
        assertTrue(capturedBodyText.contains(""""combination":0"""))
        assertTrue(capturedBodyText.contains(""""limitTo":0"""))

        assertEquals(1, page.items.size)
        assertEquals(42, page.items.first().id)
        assertEquals("Dune", page.items.first().name)
        assertEquals(2, page.pagination.currentPage)
        assertEquals(20, page.pagination.itemsPerPage)
        assertEquals(45, page.pagination.totalItems)
        assertEquals(3, page.pagination.totalPages)
    }

    @Test
    fun `chapter-info and progress deserialization preserves dimensions doublePairs and lastModifiedUtc`() = runTest {
        val prefs = FakePreferencesManager(AppPreferences(serverUrl = "https://kavita.example"))
        val tokenStorage = FakeTokenStorage(SecureTokens(accessToken = validJwt, refreshToken = "r", apiKey = "k"))
        val authBus = AuthEventBus()

        val engine = MockEngine { request ->
            when {
                request.url.encodedPath.endsWith("/api/Reader/chapter-info") -> {
                    assertEquals("101", request.url.parameters["chapterId"])
                    assertEquals("true", request.url.parameters["includeDimensions"])
                    respond(
                        content = """
                            {
                              "chapterNumber": "12",
                              "volumeNumber": "2",
                              "volumeId": 10,
                              "seriesName": "Saga",
                              "seriesFormat": 1,
                              "seriesId": 5,
                              "libraryId": 1,
                              "libraryType": 1,
                              "chapterTitle": "Issue 12",
                              "pages": 24,
                              "fileName": "saga_12.cbz",
                              "isSpecial": false,
                              "pageDimensions": [
                                {"width": 1200, "height": 1800, "pageNumber": 0, "isWide": false},
                                {"width": 2400, "height": 1800, "pageNumber": 1, "isWide": true}
                              ],
                              "doublePairs": {"0": 0, "2": 3}
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                request.url.encodedPath.endsWith("/api/Reader/get-progress") -> {
                    respond(
                        content = """
                            {
                              "chapterId": 101,
                              "pageNum": 14,
                              "volumeId": 10,
                              "seriesId": 5,
                              "libraryId": 1,
                              "bookScrollId": null,
                              "lastModifiedUtc": "2026-05-01T12:34:56.789Z"
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                else -> respond("Not found", HttpStatusCode.NotFound)
            }
        }

        val client = HttpClientFactory(
            json = json,
            tokenStorage = tokenStorage,
            preferencesManager = prefs,
            authEventBus = authBus,
            nowEpochSeconds = { 1_500L },
        ).create(engine = engine, logLevel = LogLevel.NONE)

        val remote = KavitaRemoteDataSource(client, json, prefs, tokenStorage)

        val info = remote.getChapterInfo(DEFAULT_LEGACY_SERVER_ID, 101, includeDimensions = true)
        assertEquals("Saga", info.seriesName)
        assertEquals(24, info.pages)
        assertEquals(2, info.pageDimensions?.size)
        assertEquals(true, info.pageDimensions?.get(1)?.isWide)
        assertEquals(mapOf("0" to 0, "2" to 3), info.doublePairs)

        val progress = remote.getProgress(DEFAULT_LEGACY_SERVER_ID, 101)
        assertEquals(101, progress.chapterId)
        assertEquals(14, progress.pageNum)
        assertEquals("2026-05-01T12:34:56.789Z", progress.lastModifiedUtc)
    }

    @Test
    fun `reader image, next-prev chapter, progress save, and mark multiple endpoints work cleanly`() = runTest {
        val prefs = FakePreferencesManager(AppPreferences(serverUrl = "https://kavita.example"))
        val tokenStorage = FakeTokenStorage(SecureTokens(accessToken = validJwt, refreshToken = "r", apiKey = "api-secret"))
        val authBus = AuthEventBus()
        val imageBytes = byteArrayOf(1, 2, 3, 4, 5)
        val thumbBytes = byteArrayOf(9, 8, 7)

        val engine = MockEngine { request ->
            when {
                request.url.encodedPath.endsWith("/api/Reader/image") -> {
                    assertEquals("api-secret", request.url.parameters["apiKey"])
                    assertEquals("false", request.url.parameters["extractPdf"])
                    respond(content = imageBytes, status = HttpStatusCode.OK)
                }
                request.url.encodedPath.endsWith("/api/Reader/thumbnail") -> {
                    assertEquals("api-secret", request.url.parameters["apiKey"])
                    respond(content = thumbBytes, status = HttpStatusCode.OK)
                }
                request.url.encodedPath.endsWith("/api/Reader/next-chapter") -> respond("102", HttpStatusCode.OK)
                request.url.encodedPath.endsWith("/api/Reader/prev-chapter") -> respond("-1", HttpStatusCode.OK)
                request.url.encodedPath.endsWith("/api/Reader/progress") && request.method == HttpMethod.Post -> {
                    val bodyText = (request.body as io.ktor.http.content.TextContent).text
                    assertFalse("Must omit null lastModifiedUtc for ASP.NET DateTime binding: $bodyText", bodyText.contains("lastModifiedUtc"))
                    assertFalse("Must omit null bookScrollId: $bodyText", bodyText.contains("bookScrollId"))
                    respond("", HttpStatusCode.OK)
                }
                request.url.encodedPath.endsWith("/api/Reader/mark-multiple-read") -> {
                    respond("", HttpStatusCode.OK)
                }
                else -> respond("Not found", HttpStatusCode.NotFound)
            }
        }

        val client = HttpClientFactory(
            json = json,
            tokenStorage = tokenStorage,
            preferencesManager = prefs,
            authEventBus = authBus,
            nowEpochSeconds = { 1_500L },
        ).create(engine = engine, logLevel = LogLevel.NONE)

        val remote = KavitaRemoteDataSource(client, json, prefs, tokenStorage)

        assertArrayEquals(imageBytes, remote.getReaderImage(DEFAULT_LEGACY_SERVER_ID, 101, 0))
        assertArrayEquals(thumbBytes, remote.getReaderThumbnail(DEFAULT_LEGACY_SERVER_ID, 101, 0))
        assertEquals(102, remote.getNextChapter(DEFAULT_LEGACY_SERVER_ID, 5, 10, 101))
        assertEquals(-1, remote.getPrevChapter(DEFAULT_LEGACY_SERVER_ID, 5, 10, 101))
        remote.saveProgress(DEFAULT_LEGACY_SERVER_ID, ProgressDto(chapterId = 101, pageNum = 5, volumeId = 10, seriesId = 5, libraryId = 1))
        remote.markMultipleRead(DEFAULT_LEGACY_SERVER_ID, MarkMultipleDto(seriesId = 5, volumeIds = listOf(10)))
    }

    @Test(expected = UnauthenticatedException::class)
    fun `authenticated endpoints gate on non-null accessToken`() = runTest {
        val prefs = FakePreferencesManager(AppPreferences(serverUrl = "https://kavita.example"))
        val tokenStorage = FakeTokenStorage(SecureTokens(accessToken = null, refreshToken = null, apiKey = "k"))
        val authBus = AuthEventBus()

        val engine = MockEngine { error("Network should not be called when accessToken is null") }
        val client = HttpClientFactory(
            json = json,
            tokenStorage = tokenStorage,
            preferencesManager = prefs,
            authEventBus = authBus,
        ).create(engine = engine, logLevel = LogLevel.NONE)

        val remote = KavitaRemoteDataSource(client, json, prefs, tokenStorage)
        remote.getLibraries(DEFAULT_LEGACY_SERVER_ID)
    }

    @Test
    fun `login follows 301 redirect preserving POST method body and sets resolvedBaseUrl`() = runTest {
        val prefs = FakePreferencesManager()
        val tokenStorage = FakeTokenStorage()
        val authBus = AuthEventBus()

        val observedMethodsAndUrls = mutableListOf<Pair<HttpMethod, String>>()
        val engine = MockEngine { request ->
            observedMethodsAndUrls.add(request.method to request.url.toString())
            val bodyText = (request.body as TextContent).text
            assertTrue(bodyText.contains(""""username":"alice""""))
            assertTrue(bodyText.contains(""""password":"secret""""))

            if (request.url.protocol.name == "http") {
                respond(
                    content = "",
                    status = HttpStatusCode.MovedPermanently,
                    headers = headersOf(HttpHeaders.Location, "https://kavita.example/sub/api/Account/login"),
                )
            } else {
                respond(
                    content = """
                        {
                          "username": "alice",
                          "token": "$validJwt",
                          "refreshToken": "ref-1",
                          "apiKey": "key-1",
                          "kavitaVersion": "0.9.1.4"
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            }
        }

        val client = HttpClientFactory(
            json = json,
            tokenStorage = tokenStorage,
            preferencesManager = prefs,
            authEventBus = authBus,
            nowEpochSeconds = { 1_500L },
        ).create(engine = engine, logLevel = LogLevel.NONE)

        val remote = KavitaRemoteDataSource(client, json, prefs, tokenStorage)
        val user = remote.login("http://kavita.example/sub", "alice", "secret")

        assertEquals("https://kavita.example/sub", user.resolvedBaseUrl)
        assertEquals("alice", user.username)
        assertEquals(
            listOf(
                HttpMethod.Post to "http://kavita.example/sub/api/Account/login",
                HttpMethod.Post to "https://kavita.example/sub/api/Account/login",
            ),
            observedMethodsAndUrls,
        )
    }

    @Test
    fun `KavitaFilterConstants match Kavita 0_9_1_4 ComparisonProfile values`() {
        assertEquals(0, KavitaFilterConstants.COMPARISON_EQUAL)
        assertEquals(1, KavitaFilterConstants.COMPARISON_GREATER_THAN)
        assertEquals(2, KavitaFilterConstants.COMPARISON_GREATER_THAN_EQUAL)
        assertEquals(3, KavitaFilterConstants.COMPARISON_LESS_THAN)
        assertEquals(4, KavitaFilterConstants.COMPARISON_LESS_THAN_EQUAL)
        assertEquals(5, KavitaFilterConstants.COMPARISON_CONTAINS)
        assertEquals(6, KavitaFilterConstants.COMPARISON_MUST_CONTAINS)
        assertEquals(7, KavitaFilterConstants.COMPARISON_MATCHES)
        assertEquals(8, KavitaFilterConstants.COMPARISON_NOT_CONTAINS)
    }

    @Test
    fun `getRecentlyUpdatedSeries decodes RecentlyUpdatedSeriesDto payload and maps to SeriesDto`() = runTest {
        val prefs = FakePreferencesManager(AppPreferences(serverUrl = "https://kavita.example"))
        val tokenStorage = FakeTokenStorage(SecureTokens(accessToken = validJwt, refreshToken = "r", apiKey = "k"))
        val authBus = AuthEventBus()

        val engine = MockEngine { request ->
            assertEquals(HttpMethod.Post, request.method)
            assertTrue(request.url.encodedPath.endsWith("/api/Series/recently-updated-series"))
            respond(
                content = """
                    [
                      {
                        "chapterId": 99,
                        "count": 3,
                        "created": "2026-12-01T10:00:00Z",
                        "format": 1,
                        "id": 500,
                        "libraryId": 2,
                        "libraryType": 1,
                        "localizedSeriesName": "Localized Saga",
                        "seriesId": 42,
                        "seriesName": "Saga",
                        "volumeId": 10
                      }
                    ]
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }

        val client = HttpClientFactory(
            json = json,
            tokenStorage = tokenStorage,
            preferencesManager = prefs,
            authEventBus = authBus,
            nowEpochSeconds = { 1_500L },
        ).create(engine = engine, logLevel = LogLevel.NONE)

        val remote = KavitaRemoteDataSource(client, json, prefs, tokenStorage)
        val result = remote.getRecentlyUpdatedSeries(DEFAULT_LEGACY_SERVER_ID, pageNumber = 1, pageSize = 20)

        assertEquals(1, result.size)
        val series = result.first()
        assertEquals(42, series.id)
        assertEquals(2, series.libraryId)
        assertEquals("Saga", series.name)
        assertEquals("Localized Saga", series.localizedName)
        assertEquals(1, series.format)
        assertEquals("2026-12-01T10:00:00Z", series.created)
    }

    @Test
    fun `downloadChapterArchive streams bytes from Download chapter endpoint with auth`() = runTest {
        val prefs = FakePreferencesManager(AppPreferences(serverUrl = "https://kavita.example"))
        val tokenStorage = FakeTokenStorage(
            SecureTokens(accessToken = validJwt, refreshToken = "ref", apiKey = "api-key"),
        )
        val authBus = AuthEventBus()
        val expectedPayload = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 1, 2, 3, 4, 5, 6)

        val engine = MockEngine { request ->
            assertEquals(HttpMethod.Get, request.method)
            assertEquals("/api/Download/chapter", request.url.encodedPath)
            assertEquals("123", request.url.parameters["chapterId"])
            assertEquals("Bearer $validJwt", request.headers[HttpHeaders.Authorization])
            assertEquals("*/*", request.headers[HttpHeaders.Accept])
            respond(
                content = expectedPayload,
                status = HttpStatusCode.OK,
                headers = headersOf(
                    HttpHeaders.ContentType to listOf("application/zip"),
                    HttpHeaders.ContentLength to listOf(expectedPayload.size.toString()),
                ),
            )
        }

        val client = HttpClientFactory(
            json = json,
            tokenStorage = tokenStorage,
            preferencesManager = prefs,
            authEventBus = authBus,
            nowEpochSeconds = { 1_500L },
        ).create(engine = engine, logLevel = LogLevel.NONE)

        val remote = KavitaRemoteDataSource(client, json, prefs, tokenStorage)
        val received = java.io.ByteArrayOutputStream()
        var reportedContentLength: Long? = null
        val total = remote.downloadChapterArchive(
            serverId = DEFAULT_LEGACY_SERVER_ID,
            chapterId = 123,
            onContentLength = { reportedContentLength = it },
        ) { chunk, length ->
            received.write(chunk, 0, length)
        }

        assertEquals(expectedPayload.size.toLong(), total)
        assertEquals(expectedPayload.size.toLong(), reportedContentLength)
        assertArrayEquals(expectedPayload, received.toByteArray())
    }

    @Test
    fun `getReadingProfile decodes profile and returns null on 404`() = runTest {
        val prefs = FakePreferencesManager(AppPreferences(serverUrl = "https://kavita.example"))
        val tokenStorage = FakeTokenStorage(
            SecureTokens(accessToken = validJwt, refreshToken = "ref", apiKey = "api-key"),
        )
        val authBus = AuthEventBus()

        val engine = MockEngine { request ->
            assertEquals(HttpMethod.Get, request.method)
            when (request.url.encodedPath) {
                "/api/reading-profile/2/42" -> respond(
                    content = """{"id":7,"name":"Manga RTL","kind":1,"readingDirection":1,"readerMode":0}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                "/api/reading-profile/2/99" -> respond(
                    content = "",
                    status = HttpStatusCode.NotFound,
                )
                else -> error("Unexpected path: ${request.url.encodedPath}")
            }
        }

        val client = HttpClientFactory(
            json = json,
            tokenStorage = tokenStorage,
            preferencesManager = prefs,
            authEventBus = authBus,
            nowEpochSeconds = { 1_500L },
        ).create(engine = engine, logLevel = LogLevel.NONE)

        val remote = KavitaRemoteDataSource(client, json, prefs, tokenStorage)
        val profile = remote.getReadingProfile(DEFAULT_LEGACY_SERVER_ID, libraryId = 2, seriesId = 42)
        assertEquals(1, profile?.kind)
        assertEquals(1, profile?.readingDirection)
        assertEquals(0, profile?.readerMode)

        val missing = remote.getReadingProfile(DEFAULT_LEGACY_SERVER_ID, libraryId = 2, seriesId = 99)
        assertEquals(null, missing)
    }

    @Test
    fun `downloadChapterPdf streams PDF bytes from Reader pdf endpoint with apiKey`() = runTest {
        val prefs = FakePreferencesManager(AppPreferences(serverUrl = "https://kavita.example"))
        val tokenStorage = FakeTokenStorage(SecureTokens(accessToken = validJwt, refreshToken = "r", apiKey = "pdf-key"))
        val authBus = AuthEventBus()
        val pdfPayload = "%PDF-1.7\n1 0 obj\n<<>>\nendobj\n%%EOF".encodeToByteArray()

        val engine = MockEngine { request ->
            assertEquals("/api/Reader/pdf", request.url.encodedPath)
            assertEquals("404", request.url.parameters["chapterId"])
            assertEquals("pdf-key", request.url.parameters["apiKey"])
            respond(
                content = pdfPayload,
                status = HttpStatusCode.OK,
                headers = headersOf(
                    HttpHeaders.ContentType to listOf("application/pdf"),
                    HttpHeaders.ContentLength to listOf(pdfPayload.size.toString()),
                ),
            )
        }

        val client = HttpClientFactory(
            json = json,
            tokenStorage = tokenStorage,
            preferencesManager = prefs,
            authEventBus = authBus,
            nowEpochSeconds = { 1_500L },
        ).create(engine = engine, logLevel = LogLevel.NONE)

        val remote = KavitaRemoteDataSource(client, json, prefs, tokenStorage)
        var reportedLength: Long? = null
        val collected = java.io.ByteArrayOutputStream()
        val total = remote.downloadChapterPdf(
            serverId = DEFAULT_LEGACY_SERVER_ID,
            chapterId = 404,
            onContentLength = { reportedLength = it },
            onChunk = { bytes, len -> collected.write(bytes, 0, len) },
        )

        assertEquals(pdfPayload.size.toLong(), total)
        assertEquals(pdfPayload.size.toLong(), reportedLength)
        assertEquals(pdfPayload.decodeToString(), collected.toByteArray().decodeToString())
    }

    /** Uses the real engine, because the mock engine cannot drop a connection. */
    @Test
    fun `downloads fail when the connection drops while chunks are still being processed`() = runBlocking {
        ServerSocket(0, 50, InetAddress.getLoopbackAddress()).use { server ->
            thread(isDaemon = true) {
                repeat(2) {
                    server.accept().use { socket ->
                        socket.getInputStream().read(ByteArray(8_192))
                        socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 500000\r\n\r\n".encodeToByteArray())
                        socket.getOutputStream().write(ByteArray(200_000))
                    }
                }
            }
            val prefs = FakePreferencesManager(AppPreferences(serverUrl = "http://127.0.0.1:${server.localPort}"))
            val tokenStorage = FakeTokenStorage(SecureTokens(accessToken = validJwt, refreshToken = "r", apiKey = "k"))
            val client = HttpClientFactory(
                json = json,
                tokenStorage = tokenStorage,
                preferencesManager = prefs,
                authEventBus = AuthEventBus(),
                nowEpochSeconds = { 1_500L },
            ).create()
            val remote = KavitaRemoteDataSource(client, json, prefs, tokenStorage)
            val slowConsumer: suspend (ByteArray, Int) -> Unit = { _, _ -> delay(50L) }

            val archive = runCatching { remote.downloadChapterArchive(DEFAULT_LEGACY_SERVER_ID, 404, slowConsumer) }
            val pdf = runCatching { remote.downloadChapterPdf(DEFAULT_LEGACY_SERVER_ID, 404, onChunk = slowConsumer) }

            client.close()
            assertTrue("Archive: $archive", archive.exceptionOrNull() is IOException)
            assertTrue("PDF: $pdf", pdf.exceptionOrNull() is IOException)
        }
    }
}
