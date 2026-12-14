package dev.vikingsen.runereader.core.dictionary

import okio.FileSystem
import org.koin.dsl.module

val coreDictionaryModule = module {
    single { StarDictSqliteIndex() }
    single { StarDictEngine(fileSystem = FileSystem.SYSTEM, sqliteIndex = get()) }
}
