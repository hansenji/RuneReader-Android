package dev.vikingsen.runereader.core.archive

import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.plugin.module.dsl.single

val coreArchiveModule = module {
    single<AndroidImageBoundsDecoder>() bind ImageBoundsDecoder::class
    single<CbzArchiveExtractor>() bind ArchivePageExtractor::class
    single<LocalCbzPageFetcherFactory>()
}
