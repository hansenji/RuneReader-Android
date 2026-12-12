package dev.vikingsen.runereader.core.network.coil

import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import dev.vikingsen.runereader.core.model.KavitaImage
import dev.vikingsen.runereader.core.network.KavitaHttpException
import dev.vikingsen.runereader.core.network.KavitaServerIdAttribute
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.core.preferences.TokenStorage
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.readRawBytes
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import okio.Buffer

class KavitaImageFetcher(
    private val data: KavitaImage,
    private val options: Options,
    private val httpClient: HttpClient,
    private val preferencesManager: PreferencesManager,
    private val tokenStorage: TokenStorage,
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        val serverUrl = preferencesManager.getServerUrl(data.serverId)?.trimEnd('/')
        val tokens = tokenStorage.getTokens(data.serverId)
        if (serverUrl.isNullOrBlank() || tokens.accessToken.isNullOrBlank()) {
            return null
        }

        val apiKey = tokens.apiKey
        val response = httpClient.get(resolveEndpointUrl(serverUrl, data)) {
            attributes.put(KavitaServerIdAttribute, data.serverId)
            when (data) {
                is KavitaImage.SeriesCover -> parameter("seriesId", data.seriesId)
                is KavitaImage.VolumeCover -> parameter("volumeId", data.volumeId)
                is KavitaImage.ChapterCover -> parameter("chapterId", data.chapterId)
                is KavitaImage.CollectionCover -> parameter("collectionTagId", data.collectionId)
                is KavitaImage.ReadingListCover -> parameter("readingListId", data.readingListId)
                is KavitaImage.ReaderPage -> {
                    parameter("chapterId", data.chapterId)
                    parameter("page", data.page)
                    parameter("extractPdf", false)
                }
                is KavitaImage.ReaderThumbnail -> {
                    parameter("chapterId", data.chapterId)
                    parameter("page", data.page)
                    parameter("extractPdf", false)
                }
            }
            if (!apiKey.isNullOrBlank()) {
                parameter("apiKey", apiKey)
            }
        }

        if (!response.status.isSuccess()) {
            throw KavitaHttpException(
                statusCode = response.status.value,
                message = "Image fetch failed with HTTP ${response.status.value}",
            )
        }

        val bytes = response.readRawBytes()
        val buffer = Buffer().write(bytes)
        val mimeType = response.contentType()?.withoutParameters()?.toString()

        return SourceFetchResult(
            source = ImageSource(source = buffer, fileSystem = options.fileSystem),
            mimeType = mimeType,
            dataSource = DataSource.NETWORK,
        )
    }

    private fun resolveEndpointUrl(baseUrl: String, image: KavitaImage): String = when (image) {
        is KavitaImage.SeriesCover -> "$baseUrl/api/Image/series-cover"
        is KavitaImage.VolumeCover -> "$baseUrl/api/Image/volume-cover"
        is KavitaImage.ChapterCover -> "$baseUrl/api/Image/chapter-cover"
        is KavitaImage.CollectionCover -> "$baseUrl/api/Image/collection-cover"
        is KavitaImage.ReadingListCover -> "$baseUrl/api/Image/readinglist-cover"
        is KavitaImage.ReaderPage -> "$baseUrl/api/Reader/image"
        is KavitaImage.ReaderThumbnail -> "$baseUrl/api/Reader/thumbnail"
    }

    class Factory(
        private val httpClient: HttpClient,
        private val preferencesManager: PreferencesManager,
        private val tokenStorage: TokenStorage,
    ) : Fetcher.Factory<KavitaImage> {
        override fun create(
            data: KavitaImage,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher = KavitaImageFetcher(
            data = data,
            options = options,
            httpClient = httpClient,
            preferencesManager = preferencesManager,
            tokenStorage = tokenStorage,
        )
    }
}
