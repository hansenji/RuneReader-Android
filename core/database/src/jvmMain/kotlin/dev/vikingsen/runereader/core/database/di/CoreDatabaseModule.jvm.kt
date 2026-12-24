package dev.vikingsen.runereader.core.database.di

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import dev.vikingsen.runereader.core.database.RuneReaderDatabase
import java.io.File
import kotlinx.coroutines.Dispatchers
import org.koin.core.module.Module
import org.koin.dsl.module

internal actual val coreDatabasePlatformModule: Module = module {
    single<RuneReaderDatabase> {
        val dbFile = File(defaultJvmDatabaseDir(), "${RuneReaderDatabase.DATABASE_NAME}.db")
        dbFile.parentFile?.mkdirs()
        Room.databaseBuilder<RuneReaderDatabase>(name = dbFile.absolutePath)
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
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

private fun defaultJvmDatabaseDir(): File {
    val os = System.getProperty("os.name").orEmpty().lowercase()
    val home = System.getProperty("user.home").orEmpty()
    return when {
        os.contains("mac") -> File(home, "Library/Application Support/RuneReader")
        os.contains("win") -> {
            val appData = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() } ?: home
            File(appData, "RuneReader")
        }
        else -> {
            val xdg = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
                ?: File(home, ".local/share").path
            File(xdg, "runereader")
        }
    }
}
