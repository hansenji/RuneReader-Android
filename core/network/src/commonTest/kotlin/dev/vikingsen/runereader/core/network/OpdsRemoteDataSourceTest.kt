package dev.vikingsen.runereader.core.network

import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.OpdsCatalogProfile
import dev.vikingsen.runereader.core.model.OpdsFeedVersion
import dev.vikingsen.runereader.core.model.OpdsSearchLink
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpdsRemoteDataSourceTest {

    @Test
    fun `fetchFeed attaches Basic Auth from saved catalog credentials and parses OPDS 1_2`() = runTest {
        val prefs = FakePreferencesManager(
            AppPreferences(
                opdsCatalogs = listOf(
                    OpdsCatalogProfile(
                        id = "cat-1",
                        name = "My Komga",
                        catalogUrl = "https://komga.example.com/opds/v1.2/catalog",
                        username = "reader",
                    ),
                ),
            ),
        )
        val tokens = FakeTokenStorage().apply {
            saveOpdsPassword("cat-1", "s3cr3t")
        }

        var capturedAuth: String? = null
        val engine = MockEngine { request ->
            capturedAuth = request.headers[HttpHeaders.Authorization]
            respond(
                content = """
                    <feed xmlns="http://www.w3.org/2005/Atom">
                        <title>Komga Root</title>
                        <entry>
                            <id>1</id>
                            <title>All Series</title>
                            <link rel="subsection" href="/opds/v1.2/series" type="application/atom+xml;profile=opds-catalog"/>
                        </entry>
                    </feed>
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/atom+xml"),
            )
        }
        val factory = HttpClientFactory(createKavitaJson(), tokens, prefs, AuthEventBus())
        val client = factory.createOpdsClient(engine)
        val dataSource = OpdsRemoteDataSource(client, prefs, tokens)

        val feed = dataSource.fetchFeed(
            url = "https://komga.example.com/opds/v1.2/catalog",
            catalogId = "cat-1",
        ).getOrThrow()

        assertEquals(OpdsRemoteDataSource.encodeBasicAuth("reader", "s3cr3t"), capturedAuth)
        assertEquals(OpdsFeedVersion.OPDS_1, feed.version)
        assertEquals("Komga Root", feed.title)
        assertEquals(1, feed.entries.size)
        assertEquals("https://komga.example.com/opds/v1.2/series", feed.entries[0].navigationHref)
    }

    @Test
    fun `resolveSearchUrl fetches OpenSearch XML and expands query`() = runTest {
        val prefs = FakePreferencesManager()
        val tokens = FakeTokenStorage()
        val engine = MockEngine { _ ->
            respond(
                content = """
                    <OpenSearchDescription xmlns="http://a9.com/-/spec/opensearch/1.1/">
                        <Url type="application/atom+xml" template="/opds/search?q={searchTerms}"/>
                    </OpenSearchDescription>
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/opensearchdescription+xml"),
            )
        }
        val factory = HttpClientFactory(createKavitaJson(), tokens, prefs, AuthEventBus())
        val dataSource = OpdsRemoteDataSource(factory.createOpdsClient(engine), prefs, tokens)

        val searchUrl = dataSource.resolveSearchUrl(
            searchLink = OpdsSearchLink(
                href = "https://books.example.com/opds/opensearch.xml",
                type = "application/opensearchdescription+xml",
            ),
            query = "mistborn",
        ).getOrThrow()

        assertEquals("https://books.example.com/opds/search?q=mistborn", searchUrl)
    }

    @Test
    fun `downloadAcquisition streams bytes to sink and reports progress`() = runTest {
        val prefs = FakePreferencesManager()
        val tokens = FakeTokenStorage()
        val payload = "PK\u0003\u0004fake-epub-bytes".encodeToByteArray()
        val engine = MockEngine { _ ->
            respond(
                content = payload,
                status = HttpStatusCode.OK,
                headers = headersOf(
                    HttpHeaders.ContentType to listOf(ContentType.Application.OctetStream.toString()),
                    HttpHeaders.ContentLength to listOf(payload.size.toString()),
                ),
            )
        }
        val factory = HttpClientFactory(createKavitaJson(), tokens, prefs, AuthEventBus())
        val dataSource = OpdsRemoteDataSource(factory.createOpdsClient(engine), prefs, tokens)

        val sink = Buffer()
        var lastBytesRead = 0L
        val result = dataSource.downloadAcquisition(
            url = "https://books.example.com/book.epub",
            sink = sink,
            onProgress = { read, _ -> lastBytesRead = read },
        ).getOrThrow()

        assertEquals(payload.size.toLong(), result.bytesWritten)
        assertEquals(payload.size.toLong(), lastBytesRead)
        assertTrue(payload.contentEquals(sink.readByteArray()))
    }

    @Test
    fun `SanitizedKtorLogger redacts Basic auth headers`() {
        val sanitized = SanitizedKtorLogger.sanitize("-> Authorization: Basic dXNlcjpwYXNz\n-> Accept: */*")
        assertTrue(sanitized.contains("Authorization: ***"))
        assertTrue(!sanitized.contains("dXNlcjpwYXNz"))
    }
}
