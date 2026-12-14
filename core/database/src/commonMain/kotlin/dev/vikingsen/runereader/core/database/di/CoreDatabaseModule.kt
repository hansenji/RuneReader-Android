package dev.vikingsen.runereader.core.database.di

import dev.vikingsen.runereader.core.database.RuneReaderDatabase
import org.koin.core.module.Module
import org.koin.dsl.module

internal expect val coreDatabasePlatformModule: Module

val coreDatabaseModule = module {
    includes(coreDatabasePlatformModule)
    single { get<RuneReaderDatabase>().libraryDao() }
    single { get<RuneReaderDatabase>().seriesDao() }
    single { get<RuneReaderDatabase>().volumeDao() }
    single { get<RuneReaderDatabase>().chapterDao() }
    single { get<RuneReaderDatabase>().readingProgressDao() }
    single { get<RuneReaderDatabase>().offlineCacheDao() }
    single { get<RuneReaderDatabase>().localComicDao() }
    single { get<RuneReaderDatabase>().seriesReaderOverrideDao() }
    single { get<RuneReaderDatabase>().homeShelfDao() }
    single { get<RuneReaderDatabase>().dictionaryDao() }
}
