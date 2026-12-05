package dev.vikingsen.runereader.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.vikingsen.runereader.core.archive.coreArchiveModule
import dev.vikingsen.runereader.core.database.RuneReaderDatabase
import dev.vikingsen.runereader.core.database.di.coreDatabaseModule
import dev.vikingsen.runereader.core.network.di.coreNetworkModule
import dev.vikingsen.runereader.core.preferences.di.corePreferencesModule
import dev.vikingsen.runereader.data.di.dataModule
import dev.vikingsen.runereader.domain.di.domainModule
import dev.vikingsen.runereader.domain.network.NetworkMonitor
import dev.vikingsen.runereader.domain.repository.AuthRepository
import dev.vikingsen.runereader.domain.repository.LibraryRepository
import dev.vikingsen.runereader.domain.repository.LocalComicRepository
import dev.vikingsen.runereader.domain.repository.OfflineRepository
import dev.vikingsen.runereader.domain.repository.ReaderRepository
import dev.vikingsen.runereader.domain.repository.SettingsRepository
import dev.vikingsen.runereader.domain.usecase.ComputeReaderSpreadsUseCase
import dev.vikingsen.runereader.domain.usecase.LoginUseCase
import dev.vikingsen.runereader.domain.usecase.NormalizeServerUrlUseCase
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.annotation.Config

@RunWith(OfflineRobolectricRunner::class)
@Config(sdk = [34])
class DataModuleKoinTest {

    @After
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun `domainModule and dataModule resolve all domain repositories and use cases`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val koinApp = startKoin {
            androidContext(context)
            modules(
                corePreferencesModule,
                coreNetworkModule,
                coreDatabaseModule,
                coreArchiveModule,
                domainModule,
                dataModule,
            )
        }
        val koin = koinApp.koin
        assertNotNull(koin.get<NormalizeServerUrlUseCase>())
        assertNotNull(koin.get<LoginUseCase>())
        assertNotNull(koin.get<ComputeReaderSpreadsUseCase>())
        assertNotNull(koin.get<NetworkMonitor>())
        assertNotNull(koin.get<AuthRepository>())
        assertNotNull(koin.get<LibraryRepository>())
        assertNotNull(koin.get<ReaderRepository>())
        assertNotNull(koin.get<OfflineRepository>())
        assertNotNull(koin.get<LocalComicRepository>())
        assertNotNull(koin.get<SettingsRepository>())
        koin.get<RuneReaderDatabase>().close()
    }
}
