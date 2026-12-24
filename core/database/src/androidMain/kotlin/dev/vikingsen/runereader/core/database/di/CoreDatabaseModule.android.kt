package dev.vikingsen.runereader.core.database.di

import androidx.room.Room
import dev.vikingsen.runereader.core.database.RuneReaderDatabase
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

internal actual val coreDatabasePlatformModule: Module = module {
    single<RuneReaderDatabase> {
        Room.databaseBuilder(
            androidContext(),
            RuneReaderDatabase::class.java,
            RuneReaderDatabase.DATABASE_NAME,
        )
            .addMigrations(
                RuneReaderDatabase.MIGRATION_1_2,
                RuneReaderDatabase.MIGRATION_2_3,
                RuneReaderDatabase.MIGRATION_3_4,
                RuneReaderDatabase.MIGRATION_4_5,
                RuneReaderDatabase.MIGRATION_5_6,
                RuneReaderDatabase.MIGRATION_6_7,
                RuneReaderDatabase.MIGRATION_7_8,
            )
            .build()
    }
}
