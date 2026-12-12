package dev.vikingsen.runereader.core.network.coil

import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import dev.vikingsen.runereader.core.model.OpdsImage
import dev.vikingsen.runereader.core.network.OpdsHttpException
import dev.vikingsen.runereader.core.network.OpdsRemoteDataSource
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.core.preferences.TokenStorage
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.readRawBytes
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import okio.Buffer

class OpdsImageFetcher(
    private val data: OpdsImage,
    private val options: Options,
    private val httpClient: HttpClient,
    private val preferencesManager: PreferencesManager,
    private val tokenStorage: TokenStorage,
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        if (data.url.isBlank()) return null

        val profile = preferencesManager.getOpdsCatalog(data.catalogId)
        val username = profile?.username?.takeIf { it.isNotBlank() }
        val password = if (username != null) tokenStorage.getOpdsPassword(data.catalogId).orEmpty() else null

        val response = httpClient.get(data.url) {
            if (username != null && password != null) {
                header(HttpHeaders.Authorization, OpdsRemoteDataSource.encodeBasicAuth(username, password))
            }
        }

        if (!response.status.isSuccess()) {
            throw OpdsHttpException(
                statusCode = response.status.value,
                message = "OPDS image fetch failed with HTTP ${response.status.value}",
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

    class Factory(
        private val httpClient: HttpClient,
        private val preferencesManager: PreferencesManager,
        private val tokenStorage: TokenStorage,
    ) : Fetcher.Factory<OpdsImage> {
        override fun create(
            data: OpdsImage,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher = OpdsImageFetcher(
            data = data,
            options = options,
            httpClient = httpClient,
            preferencesManager = preferencesManager,
            tokenStorage = tokenStorage,
        )
    }
}
