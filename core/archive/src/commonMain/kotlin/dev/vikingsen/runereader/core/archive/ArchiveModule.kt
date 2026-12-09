package dev.vikingsen.runereader.core.archive

import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.plugin.module.dsl.single

internal expect val coreArchivePlatformModule: Module

val coreArchiveModule = module {
    includes(coreArchivePlatformModule)
    single {
        CbzArchiveExtractor(
            uriResolver = get(),
            imageBoundsDecoder = get(),
        )
    } bind ArchivePageExtractor::class
    single<LocalCbzPageFetcherFactory>()
    single<PdfPageKeyer>()
    single<PdfPageFetcherFactory>()
}
