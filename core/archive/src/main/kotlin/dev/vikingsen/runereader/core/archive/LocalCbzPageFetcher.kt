package dev.vikingsen.runereader.core.archive

import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import dev.vikingsen.runereader.core.model.PageSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.Buffer
import okio.FileSystem
import okio.source

class LocalCbzPageFetcherFactory(
    private val extractor: ArchivePageExtractor,
) : Fetcher.Factory<PageSource.LocalCbzArchive> {

    override fun create(
        data: PageSource.LocalCbzArchive,
        options: Options,
        imageLoader: ImageLoader,
    ): Fetcher = LocalCbzPageFetcher(data, extractor)
}

internal class LocalCbzPageFetcher(
    private val data: PageSource.LocalCbzArchive,
    private val extractor: ArchivePageExtractor,
) : Fetcher {

    override suspend fun fetch(): FetchResult = withContext(Dispatchers.IO) {
        val buffer = Buffer()
        extractor.openPageStream(data.uri, data.entryName).getOrThrow().use { stream ->
            stream.source().use { okioSource ->
                buffer.writeAll(okioSource)
            }
        }
        SourceFetchResult(
            source = ImageSource(
                source = buffer,
                fileSystem = FileSystem.SYSTEM,
            ),
            mimeType = mimeTypeForEntry(data.entryName),
            dataSource = DataSource.DISK,
        )
    }

    private fun mimeTypeForEntry(entryName: String): String? {
        val dotIndex = entryName.lastIndexOf('.')
        if (dotIndex < 0 || dotIndex == entryName.length - 1) return null
        return when (entryName.substring(dotIndex + 1).lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "avif" -> "image/avif"
            "gif" -> "image/gif"
            else -> null
        }
    }
}
