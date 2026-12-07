package dev.vikingsen.runereader.core.database.di

import androidx.room.Room
import dev.vikingsen.runereader.core.database.RuneReaderDatabase
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val coreDatabaseModule = module {
    single<RuneReaderDatabase> {
        Room.databaseBuilder(
            androidContext(),
            RuneReaderDatabase::class.java,
            RuneReaderDatabase.DATABASE_NAME,
        )
            .addMigrations(
                RuneReaderDatabase.MIGRATION_1_2,
                RuneReaderDatabase.MIGRATION_2_3,
            )
            .build()
    }
    single { get<RuneReaderDatabase>().libraryDao() }
    single { get<RuneReaderDatabase>().seriesDao() }
    single { get<RuneReaderDatabase>().volumeDao() }
    single { get<RuneReaderDatabase>().chapterDao() }
    single { get<RuneReaderDatabase>().readingProgressDao() }
    single { get<RuneReaderDatabase>().offlineCacheDao() }
    single { get<RuneReaderDatabase>().localComicDao() }
    single { get<RuneReaderDatabase>().seriesReaderOverrideDao() }
}
