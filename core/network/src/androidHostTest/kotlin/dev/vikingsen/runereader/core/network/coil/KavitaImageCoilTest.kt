package dev.vikingsen.runereader.core.network.coil

import android.content.Context
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID
import dev.vikingsen.runereader.core.model.KavitaImage
import dev.vikingsen.runereader.core.network.AuthEventBus
import dev.vikingsen.runereader.core.network.FakePreferencesManager
import dev.vikingsen.runereader.core.network.FakeTokenStorage
import dev.vikingsen.runereader.core.network.HttpClientFactory
import dev.vikingsen.runereader.core.network.createKavitaJson
import dev.vikingsen.runereader.core.network.createTestJwt
import dev.vikingsen.runereader.core.preferences.SecureTokens
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KavitaImageCoilTest {

    private val context: Context = mockk(relaxed = true)
    private val imageLoader: ImageLoader = mockk(relaxed = true)
    private val options: Options = Options(context = context, fileSystem = FileSystem.SYSTEM)

    @Test
    fun `KavitaImageKeyer includes serverId and cacheId but never apiKey or token`() {
        val keyer = KavitaImageKeyer()

        val seriesKey = keyer.key(KavitaImage.SeriesCover(42, "server-a"), options)
        assertEquals("server-a|series_42", seriesKey)
        assertFalse(seriesKey.contains("apiKey", ignoreCase = true))
        assertFalse(seriesKey.contains("token", ignoreCase = true))

        val pageKey = keyer.key(KavitaImage.ReaderPage(chapterId = 7, page = 3, serverId = "server-b"), options)
        assertEquals("server-b|page_7_3", pageKey)
    }

    @Test
    fun `KavitaImageKeyer distinguishes identical IDs across servers`() {
        val keyer = KavitaImageKeyer()

        assertEquals("server-a|thumb_9_4", keyer.key(KavitaImage.ReaderThumbnail(9, 4, "server-a"), options))
        assertEquals("server-b|thumb_9_4", keyer.key(KavitaImage.ReaderThumbnail(9, 4, "server-b"), options))
    }

    @Test
    fun `KavitaImageFetcher returns null when unauthenticated or serverUrl is missing`() = runTest {
        val engine = MockEngine { error("Network must not be hit when unauthenticated") }
        val prefs = FakePreferencesManager(AppPreferences(serverUrl = "https://kavita.example"))
        val tokenStorage = FakeTokenStorage(SecureTokens(accessToken = null, refreshToken = null, apiKey = "secret-key"))
        val client = HttpClientFactory(
            json = createKavitaJson(),
            tokenStorage = tokenStorage,
            preferencesManager = prefs,
            authEventBus = AuthEventBus(),
        ).create(engine = engine, logLevel = LogLevel.NONE)

        val factory = KavitaImageFetcher.Factory(client, prefs, tokenStorage)
        val result = factory.create(KavitaImage.SeriesCover(1, DEFAULT_LEGACY_SERVER_ID), options, imageLoader).fetch()
        assertNull(result)
    }

    @Test
    fun `KavitaImageFetcher resolves all image routes with Bearer token and apiKey`() = runTest {
        val validJwt = createTestJwt(iatEpochSeconds = 1_000L, expEpochSeconds = 10_000L)
        val expectedBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
        val capturedUrls = mutableListOf<String>()

        val prefs = FakePreferencesManager(AppPreferences(serverUrl = "https://kavita.example/sub/"))
        val tokenStorage = FakeTokenStorage(SecureTokens(accessToken = validJwt, refreshToken = "r", apiKey = "img-key"))
        val engine = MockEngine { request ->
            assertEquals("Bearer $validJwt", request.headers[HttpHeaders.Authorization])
            capturedUrls.add(request.url.toString())
            respond(
                content = expectedBytes,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Image.PNG.toString()),
            )
        }
        val client = HttpClientFactory(
            json = createKavitaJson(),
            tokenStorage = tokenStorage,
            preferencesManager = prefs,
            authEventBus = AuthEventBus(),
            nowEpochSeconds = { 1_500L },
        ).create(engine = engine, logLevel = LogLevel.NONE)

        val factory = KavitaImageFetcher.Factory(client, prefs, tokenStorage)

        val s = DEFAULT_LEGACY_SERVER_ID
        val cases = listOf(
            KavitaImage.SeriesCover(1, s) to "/sub/api/Image/series-cover?seriesId=1&apiKey=img-key",
            KavitaImage.VolumeCover(2, s) to "/sub/api/Image/volume-cover?volumeId=2&apiKey=img-key",
            KavitaImage.ChapterCover(3, s) to "/sub/api/Image/chapter-cover?chapterId=3&apiKey=img-key",
            KavitaImage.CollectionCover(4, s) to "/sub/api/Image/collection-cover?collectionTagId=4&apiKey=img-key",
            KavitaImage.ReadingListCover(5, s) to "/sub/api/Image/readinglist-cover?readingListId=5&apiKey=img-key",
            KavitaImage.ReaderPage(6, 0, s) to "/sub/api/Reader/image?chapterId=6&page=0&extractPdf=false&apiKey=img-key",
            KavitaImage.ReaderThumbnail(6, 1, s) to "/sub/api/Reader/thumbnail?chapterId=6&page=1&extractPdf=false&apiKey=img-key",
        )

        for ((image, expectedSuffix) in cases) {
            val result = factory.create(image, options, imageLoader).fetch() as SourceFetchResult
            assertEquals(DataSource.NETWORK, result.dataSource)
            assertEquals("image/png", result.mimeType)
            assertArrayEquals(expectedBytes, result.source.source().readByteArray())
            assertTrue("Expected suffix $expectedSuffix in ${capturedUrls.last()}", capturedUrls.last().endsWith(expectedSuffix))
        }
    }
}
