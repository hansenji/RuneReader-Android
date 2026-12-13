package dev.vikingsen.runereader.coil

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.request.crossfade
import dev.vikingsen.runereader.core.archive.LocalCbzPageFetcherFactory
import dev.vikingsen.runereader.core.archive.PdfPageFetcherFactory
import dev.vikingsen.runereader.core.archive.PdfPageKeyer
import dev.vikingsen.runereader.core.epub.EpubResourceFetcherFactory
import dev.vikingsen.runereader.core.epub.EpubResourceKeyer
import dev.vikingsen.runereader.core.network.coil.KavitaImageFetcher
import dev.vikingsen.runereader.core.network.coil.KavitaImageKeyer
import dev.vikingsen.runereader.core.network.coil.OpdsImageFetcher
import dev.vikingsen.runereader.core.network.coil.OpdsImageKeyer
import dev.vikingsen.runereader.feature.reader.impl.MarginCropInterceptor
import okio.Path
import org.koin.core.Koin

fun createRuneReaderImageLoader(
    context: PlatformContext,
    koin: Koin,
    diskCacheDir: Path,
    maxMemoryCacheBytes: Long? = null,
): ImageLoader {
    val kavitaImageKeyer: KavitaImageKeyer = koin.get()
    val kavitaImageFetcherFactory: KavitaImageFetcher.Factory = koin.get()
    val opdsImageKeyer: OpdsImageKeyer = koin.get()
    val opdsImageFetcherFactory: OpdsImageFetcher.Factory = koin.get()
    val localCbzPageFetcherFactory: LocalCbzPageFetcherFactory = koin.get()
    val pdfPageKeyer: PdfPageKeyer = koin.get()
    val pdfPageFetcherFactory: PdfPageFetcherFactory = koin.get()
    val epubResourceKeyer: EpubResourceKeyer = koin.get()
    val epubResourceFetcherFactory: EpubResourceFetcherFactory = koin.get()

    return ImageLoader.Builder(context)
        .components {
            add(kavitaImageKeyer)
            add(kavitaImageFetcherFactory)
            add(opdsImageKeyer)
            add(opdsImageFetcherFactory)
            add(localCbzPageFetcherFactory)
            add(pdfPageKeyer)
            add(pdfPageFetcherFactory)
            add(epubResourceKeyer)
            add(epubResourceFetcherFactory)
            add(MarginCropInterceptor)
        }
        .memoryCache {
            MemoryCache.Builder().apply {
                if (maxMemoryCacheBytes != null) {
                    maxSizeBytes(maxMemoryCacheBytes)
                } else {
                    maxSizePercent(context, 0.25)
                }
            }.build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(diskCacheDir)
                .maxSizeBytes(256L * 1024 * 1024)
                .build()
        }
        .crossfade(true)
        .build()
}
