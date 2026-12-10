package dev.vikingsen.runereader.core.epub

import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.Options
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.Buffer

class EpubResourceKeyer : Keyer<EpubResourceRequest> {
    override fun key(data: EpubResourceRequest, options: Options): String =
        "epub:${data.epubUri}#${data.resourcePath}"
}

class EpubResourceFetcherFactory(
    private val parser: EpubDocumentParser,
) : Fetcher.Factory<EpubResourceRequest> {
    override fun create(
        data: EpubResourceRequest,
        options: Options,
        imageLoader: ImageLoader,
    ): Fetcher = EpubResourceFetcher(data, options, parser)
}

internal class EpubResourceFetcher(
    private val data: EpubResourceRequest,
    private val options: Options,
    private val parser: EpubDocumentParser,
) : Fetcher {
    override suspend fun fetch(): FetchResult = withContext(Dispatchers.IO) {
        val bytes = parser.readResource(data.epubUri, data.resourcePath).getOrThrow()
        val buffer = Buffer().write(bytes)
        SourceFetchResult(
            source = ImageSource(source = buffer, fileSystem = options.fileSystem),
            mimeType = guessMimeType(data.resourcePath),
            dataSource = DataSource.DISK,
        )
    }

    private fun guessMimeType(path: String): String? = when (path.substringAfterLast('.', "").lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "avif" -> "image/avif"
        "svg" -> "image/svg+xml"
        else -> null
    }
}
