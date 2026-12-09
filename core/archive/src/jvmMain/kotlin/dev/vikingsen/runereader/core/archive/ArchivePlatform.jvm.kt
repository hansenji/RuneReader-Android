package dev.vikingsen.runereader.core.archive

import okio.FileSystem
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module

actual fun defaultImageBoundsDecoder(): ImageBoundsDecoder = JvmImageBoundsDecoder()

internal actual inline fun <R> platformSynchronized(lock: Any, block: () -> R): R =
    synchronized(lock, block)

internal actual val coreArchivePlatformModule: Module = module {
    single { JvmImageBoundsDecoder() } bind ImageBoundsDecoder::class
    single { JvmArchiveUriResolver() } bind ArchiveUriResolver::class
    single { JvmPdfPageRenderer(uriResolver = get()) } bind PdfPageRenderer::class
}

fun CbzArchiveExtractor(
    fileSystem: FileSystem = FileSystem.SYSTEM,
    imageBoundsDecoder: ImageBoundsDecoder = JvmImageBoundsDecoder(),
): CbzArchiveExtractor = CbzArchiveExtractor(
    uriResolver = JvmArchiveUriResolver(),
    imageBoundsDecoder = imageBoundsDecoder,
    fileSystem = fileSystem,
)
