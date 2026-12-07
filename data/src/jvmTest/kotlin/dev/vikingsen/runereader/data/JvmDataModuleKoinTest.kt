package dev.vikingsen.runereader.data

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import dev.vikingsen.runereader.core.archive.coreArchiveModule
import dev.vikingsen.runereader.core.database.RuneReaderDatabase
import dev.vikingsen.runereader.core.database.di.coreDatabaseModule
import dev.vikingsen.runereader.core.network.di.coreNetworkModule
import dev.vikingsen.runereader.core.preferences.DataStorePreferencesManager
import dev.vikingsen.runereader.core.preferences.JvmTinkTokenStorage
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.core.preferences.TokenStorage
import dev.vikingsen.runereader.core.preferences.di.corePreferencesModule
import dev.vikingsen.runereader.data.di.dataModule
import dev.vikingsen.runereader.data.mapper.parseKavitaIsoEpochMs
import dev.vikingsen.runereader.data.offline.AppStorageProvider
import dev.vikingsen.runereader.data.offline.JvmAppStorageProvider
import dev.vikingsen.runereader.domain.di.domainModule
import dev.vikingsen.runereader.domain.repository.AuthRepository
import dev.vikingsen.runereader.domain.repository.LibraryRepository
import dev.vikingsen.runereader.domain.repository.LocalComicRepository
import dev.vikingsen.runereader.domain.repository.OfflineRepository
import dev.vikingsen.runereader.domain.repository.ReaderRepository
import dev.vikingsen.runereader.domain.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module

class JvmDataModuleKoinTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @After
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun fullSharedKmpKoinGraphResolvesOnJvm() {
        val tempRoot = tempFolder.newFolder("jvm-koin")
        val testOverrides = module {
            single<AppStorageProvider> {
                JvmAppStorageProvider(
                    dataRoot = tempRoot.resolve("data"),
                    cacheRoot = tempRoot.resolve("cache"),
                )
            }
            single<PreferencesManager> {
                DataStorePreferencesManager(
                    producePath = {
                        tempRoot.resolve("prefs").toOkioPath() / DataStorePreferencesManager.PREFS_FILE_NAME
                    },
                )
            }
            single<TokenStorage> {
                JvmTinkTokenStorage(configDir = tempRoot.resolve("prefs").toOkioPath())
            }
            single<RuneReaderDatabase> {
                Room.inMemoryDatabaseBuilder<RuneReaderDatabase>()
                    .setDriver(BundledSQLiteDriver())
                    .setQueryCoroutineContext(Dispatchers.IO)
                    .build()
            }
        }

        val koinApp = startKoin {
            allowOverride(true)
            modules(
                corePreferencesModule,
                coreNetworkModule,
                coreDatabaseModule,
                coreArchiveModule,
                domainModule,
                dataModule,
                testOverrides,
            )
        }
        val koin = koinApp.koin
        assertNotNull(koin.get<AuthRepository>())
        assertNotNull(koin.get<LibraryRepository>())
        assertNotNull(koin.get<ReaderRepository>())
        assertNotNull(koin.get<OfflineRepository>())
        assertNotNull(koin.get<LocalComicRepository>())
        assertNotNull(koin.get<SettingsRepository>())
        koin.get<RuneReaderDatabase>().close()
    }

    @Test
    fun parseKavitaIsoEpochMsHandlesUtcOffsetAndLocalDateTime() {
        val utc = parseKavitaIsoEpochMs("2026-01-01T00:00:00Z")
        val bare = parseKavitaIsoEpochMs("2026-01-01T00:00:00")
        assertTrue(utc > 0L)
        assertEquals(utc, bare)
        assertEquals(0L, parseKavitaIsoEpochMs("not-a-date"))
    }
}
