package dev.vikingsen.runereader.desktop

import coil3.PlatformContext
import dev.vikingsen.runereader.AppNavViewModel
import dev.vikingsen.runereader.coil.createRuneReaderImageLoader
import dev.vikingsen.runereader.data.offline.AppStorageProvider
import dev.vikingsen.runereader.di.sharedAppModules
import dev.vikingsen.runereader.feature.home.impl.HomeViewModel
import dev.vikingsen.runereader.feature.library.impl.ui.CollectionDetailViewModel
import dev.vikingsen.runereader.feature.library.impl.ui.LibraryViewModel
import dev.vikingsen.runereader.feature.library.impl.ui.ReadingListDetailViewModel
import dev.vikingsen.runereader.feature.library.impl.ui.SeriesDetailViewModel
import dev.vikingsen.runereader.domain.repository.ReaderRepository
import dev.vikingsen.runereader.feature.login.api.LoginRoute
import dev.vikingsen.runereader.feature.login.impl.LoginViewModel
import dev.vikingsen.runereader.feature.settings.impl.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.koin.core.parameter.parametersOf
import org.koin.dsl.koinApplication

@OptIn(ExperimentalCoroutinesApi::class)
class DesktopAppKoinAndImageLoaderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private var previousDataDir: String? = null
    private var previousCacheDir: String? = null

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        previousDataDir = System.getProperty("runereader.data.dir")
        previousCacheDir = System.getProperty("runereader.cache.dir")
        System.setProperty("runereader.data.dir", tempFolder.newFolder("data").absolutePath)
        System.setProperty("runereader.cache.dir", tempFolder.newFolder("cache").absolutePath)
    }

    @After
    fun tearDown() {
        if (previousDataDir != null) {
            System.setProperty("runereader.data.dir", previousDataDir!!)
        } else {
            System.clearProperty("runereader.data.dir")
        }
        if (previousCacheDir != null) {
            System.setProperty("runereader.cache.dir", previousCacheDir!!)
        } else {
            System.clearProperty("runereader.cache.dir")
        }
        Dispatchers.resetMain()
    }

    @Test
    fun `desktop Koin graph resolves all ViewModels and Coil ImageLoader`() {
        val koinApp = koinApplication {
            modules(sharedAppModules)
        }
        try {
            val koin = koinApp.koin
            assertNotNull(koin.get<AppNavViewModel>())
            assertNotNull(koin.get<LoginViewModel> { parametersOf(LoginRoute()) })
            assertNotNull(koin.get<HomeViewModel>())
            assertNotNull(koin.get<LibraryViewModel> { parametersOf(null, false) })
            assertNotNull(koin.get<SeriesDetailViewModel> { parametersOf("default", 1) })
            assertNotNull(koin.get<CollectionDetailViewModel> { parametersOf("default", 1, "Collection") })
            assertNotNull(koin.get<ReadingListDetailViewModel> { parametersOf("default", 1, "List") })
            assertNotNull(koin.get<ReaderRepository>())
            assertNotNull(koin.get<SettingsViewModel>())

            val storageProvider = koin.get<AppStorageProvider>()
            val imageLoader = createRuneReaderImageLoader(
                context = PlatformContext.INSTANCE,
                koin = koin,
                diskCacheDir = storageProvider.cacheDir / "coil_image_cache",
            )
            assertNotNull(imageLoader)
            imageLoader.shutdown()
        } finally {
            koinApp.close()
        }
    }
}
