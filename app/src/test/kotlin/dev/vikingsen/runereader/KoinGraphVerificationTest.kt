package dev.vikingsen.runereader

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.vikingsen.runereader.core.archive.LocalCbzPageFetcherFactory
import dev.vikingsen.runereader.core.archive.coreArchiveModule
import dev.vikingsen.runereader.core.epub.EpubDocumentParser
import dev.vikingsen.runereader.core.epub.EpubResourceFetcherFactory
import dev.vikingsen.runereader.core.epub.EpubResourceKeyer
import dev.vikingsen.runereader.core.dictionary.coreDictionaryModule
import dev.vikingsen.runereader.core.epub.coreEpubModule
import dev.vikingsen.runereader.core.database.RuneReaderDatabase
import dev.vikingsen.runereader.core.database.di.coreDatabaseModule
import dev.vikingsen.runereader.core.network.coil.KavitaImageFetcher
import dev.vikingsen.runereader.core.network.coil.KavitaImageKeyer
import dev.vikingsen.runereader.core.network.di.coreNetworkModule
import dev.vikingsen.runereader.core.preferences.di.corePreferencesModule
import dev.vikingsen.runereader.data.di.dataModule
import dev.vikingsen.runereader.data.sync.AppSyncCoordinator
import dev.vikingsen.runereader.di.appModule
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
import dev.vikingsen.runereader.feature.home.impl.HomeViewModel
import dev.vikingsen.runereader.feature.home.impl.di.featureHomeModule
import dev.vikingsen.runereader.feature.library.impl.di.featureLibraryModule
import dev.vikingsen.runereader.feature.library.impl.ui.CollectionDetailViewModel
import dev.vikingsen.runereader.feature.library.impl.ui.LibraryViewModel
import dev.vikingsen.runereader.feature.library.impl.ui.ReadingListDetailViewModel
import dev.vikingsen.runereader.feature.library.impl.ui.SeriesDetailViewModel
import dev.vikingsen.runereader.feature.login.api.LoginRoute
import dev.vikingsen.runereader.feature.login.impl.LoginViewModel
import dev.vikingsen.runereader.feature.login.impl.di.featureLoginModule
import dev.vikingsen.runereader.feature.reader.api.ReaderRoute
import dev.vikingsen.runereader.feature.reader.impl.di.featureReaderModule
import dev.vikingsen.runereader.feature.settings.impl.SettingsViewModel
import dev.vikingsen.runereader.feature.settings.impl.di.featureSettingsModule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.parameter.parametersOf
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KoinGraphVerificationTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        stopKoin()
    }

    @After
    fun tearDown() {
        stopKoin()
        Dispatchers.resetMain()
    }

    @Test
    fun `all 12 Koin modules load and resolve repositories, Coil components, use cases, and ViewModels`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val koinApp = startKoin {
            androidContext(context)
            modules(
                corePreferencesModule,
                coreNetworkModule,
                coreDatabaseModule,
                coreArchiveModule,
                coreEpubModule,
                coreDictionaryModule,
                domainModule,
                dataModule,
                featureLoginModule,
                featureHomeModule,
                featureLibraryModule,
                featureReaderModule,
                featureSettingsModule,
                appModule,
            )
        }

        val koin = koinApp.koin

        // Core & Data infrastructure
        assertNotNull(koin.get<KavitaImageKeyer>())
        assertNotNull(koin.get<KavitaImageFetcher.Factory>())
        assertNotNull(koin.get<LocalCbzPageFetcherFactory>())
        assertNotNull(koin.get<EpubDocumentParser>())
        assertNotNull(koin.get<EpubResourceKeyer>())
        assertNotNull(koin.get<EpubResourceFetcherFactory>())
        assertNotNull(koin.get<AppSyncCoordinator>())
        assertNotNull(koin.get<NetworkMonitor>())

        // Repositories
        assertNotNull(koin.get<AuthRepository>())
        assertNotNull(koin.get<LibraryRepository>())
        assertNotNull(koin.get<ReaderRepository>())
        assertNotNull(koin.get<OfflineRepository>())
        assertNotNull(koin.get<LocalComicRepository>())
        assertNotNull(koin.get<SettingsRepository>())

        // Use cases
        assertNotNull(koin.get<NormalizeServerUrlUseCase>())
        assertNotNull(koin.get<LoginUseCase>())
        assertNotNull(koin.get<ComputeReaderSpreadsUseCase>())

        // ViewModels
        assertNotNull(koin.get<AppNavViewModel>())
        assertNotNull(koin.get<LoginViewModel> { parametersOf(LoginRoute()) })
        assertNotNull(koin.get<HomeViewModel>())
        assertNotNull(koin.get<LibraryViewModel> { parametersOf(false) })
        assertNotNull(koin.get<SeriesDetailViewModel> { parametersOf("default", 1) })
        assertNotNull(koin.get<CollectionDetailViewModel> { parametersOf("default", 1, "Collection") })
        assertNotNull(koin.get<ReadingListDetailViewModel> { parametersOf("default", 1, "Reading List") })
        assertNotNull(koin.get<SettingsViewModel>())

        val readerViewModelClass = Class.forName(
            "dev.vikingsen.runereader.feature.reader.impl.ReaderViewModel",
        ).kotlin
        assertNotNull(
            koin.get<Any>(
                clazz = readerViewModelClass,
                parameters = { parametersOf(ReaderRoute.LocalComic(1L)) },
            ),
        )
        assertNotNull(
            koin.get<Any>(
                clazz = readerViewModelClass,
                parameters = { parametersOf(ReaderRoute.KavitaChapter(1, 2, 3, 4)) },
            ),
        )

        val database = koin.get<RuneReaderDatabase>()
        assertNotNull(database)
        database.javaClass.getMethod("close").invoke(database)
    }
}
