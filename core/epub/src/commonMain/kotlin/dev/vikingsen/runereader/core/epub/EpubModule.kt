package dev.vikingsen.runereader.core.epub

import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.plugin.module.dsl.single

val coreEpubModule = module {
    single {
        OkioEpubDocumentParser(
            uriResolver = get(),
        )
    } bind EpubDocumentParser::class
    single<EpubResourceKeyer>()
    single<EpubResourceFetcherFactory>()
}
