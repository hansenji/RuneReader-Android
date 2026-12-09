package dev.vikingsen.runereader.core.archive

import android.content.Context
import okio.FileSystem
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module

actual fun defaultImageBoundsDecoder(): ImageBoundsDecoder = AndroidImageBoundsDecoder()

internal actual inline fun <R> platformSynchronized(lock: Any, block: () -> R): R =
    synchronized(lock, block)

internal actual val coreArchivePlatformModule: Module = module {
    single { AndroidImageBoundsDecoder() } bind ImageBoundsDecoder::class
    single { AndroidArchiveUriResolver(context = get()) } bind ArchiveUriResolver::class
    single { AndroidPdfPageRenderer(uriResolver = get()) } bind PdfPageRenderer::class
}

fun CbzArchiveExtractor(
    context: Context,
    fileSystem: FileSystem = FileSystem.SYSTEM,
    imageBoundsDecoder: ImageBoundsDecoder = AndroidImageBoundsDecoder(),
): CbzArchiveExtractor = CbzArchiveExtractor(
    uriResolver = AndroidArchiveUriResolver(context = context, fileSystem = fileSystem),
    imageBoundsDecoder = imageBoundsDecoder,
    fileSystem = fileSystem,
)
