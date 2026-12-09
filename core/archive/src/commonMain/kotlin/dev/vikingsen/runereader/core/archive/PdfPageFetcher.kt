package dev.vikingsen.runereader.core.archive

import coil3.ImageLoader
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.key.Keyer
import coil3.request.Options
import coil3.size.Dimension
import dev.vikingsen.runereader.core.model.PageSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class PdfPageKeyer : Keyer<PageSource.PdfPage> {
    override fun key(data: PageSource.PdfPage, options: Options): String =
        "pdf:${data.uri}#${data.pageNumber}"
}

class PdfPageFetcherFactory(
    private val renderer: PdfPageRenderer,
) : Fetcher.Factory<PageSource.PdfPage> {

    override fun create(
        data: PageSource.PdfPage,
        options: Options,
        imageLoader: ImageLoader,
    ): Fetcher = PdfPageFetcher(data, options, renderer)
}

internal class PdfPageFetcher(
    private val data: PageSource.PdfPage,
    private val options: Options,
    private val renderer: PdfPageRenderer,
) : Fetcher {

    override suspend fun fetch(): FetchResult = withContext(Dispatchers.IO) {
        val maxDim = resolveMaxDimensionPx(options)
        renderPdfPageForCoil(
            renderer = renderer,
            uri = data.uri,
            pageIndex = data.pageNumber,
            maxDimensionPx = maxDim,
            options = options,
        )
    }

    private fun resolveMaxDimensionPx(options: Options): Int {
        val w = (options.size.width as? Dimension.Pixels)?.px
        val h = (options.size.height as? Dimension.Pixels)?.px
        val requested = maxOf(w ?: 0, h ?: 0)
        return if (requested > 0) {
            requested.coerceIn(256, PdfPageRenderer.DEFAULT_RENDER_MAX_DIMENSION_PX)
        } else {
            PdfPageRenderer.DEFAULT_RENDER_MAX_DIMENSION_PX
        }
    }
}

internal expect suspend fun renderPdfPageForCoil(
    renderer: PdfPageRenderer,
    uri: String,
    pageIndex: Int,
    maxDimensionPx: Int,
    options: Options,
): FetchResult
