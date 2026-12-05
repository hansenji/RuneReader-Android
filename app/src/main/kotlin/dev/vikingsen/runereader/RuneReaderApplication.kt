package dev.vikingsen.runereader

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.request.crossfade
import dev.vikingsen.runereader.core.archive.LocalCbzPageFetcherFactory
import dev.vikingsen.runereader.core.archive.coreArchiveModule
import dev.vikingsen.runereader.core.database.di.coreDatabaseModule
import dev.vikingsen.runereader.core.network.coil.KavitaImageFetcher
import dev.vikingsen.runereader.core.network.coil.KavitaImageKeyer
import dev.vikingsen.runereader.core.network.di.coreNetworkModule
import dev.vikingsen.runereader.core.preferences.di.corePreferencesModule
import dev.vikingsen.runereader.data.di.dataModule
import dev.vikingsen.runereader.data.sync.AppSyncCoordinator
import dev.vikingsen.runereader.di.appModule
import dev.vikingsen.runereader.domain.di.domainModule
import dev.vikingsen.runereader.feature.home.impl.di.featureHomeModule
import dev.vikingsen.runereader.feature.library.impl.di.featureLibraryModule
import dev.vikingsen.runereader.feature.login.impl.di.featureLoginModule
import dev.vikingsen.runereader.feature.reader.impl.di.featureReaderModule
import dev.vikingsen.runereader.feature.settings.impl.di.featureSettingsModule
import okio.Path.Companion.toOkioPath
import org.koin.android.ext.android.get
import org.koin.android.ext.android.getKoin
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin

class RuneReaderApplication : Application(), SingletonImageLoader.Factory {

    override fun onCreate() {
        super.onCreate()
        if (GlobalContext.getOrNull() == null) {
            startKoin {
                androidContext(this@RuneReaderApplication)
                modules(
                    corePreferencesModule,
                    coreNetworkModule,
                    coreDatabaseModule,
                    coreArchiveModule,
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
        }
        get<AppSyncCoordinator>().start()
    }

    override fun newImageLoader(context: Context): ImageLoader {
        val koin = getKoin()
        val kavitaImageKeyer: KavitaImageKeyer = koin.get()
        val kavitaImageFetcherFactory: KavitaImageFetcher.Factory = koin.get()
        val localCbzPageFetcherFactory: LocalCbzPageFetcherFactory = koin.get()

        return ImageLoader.Builder(context)
            .components {
                add(kavitaImageKeyer)
                add(kavitaImageFetcherFactory)
                add(localCbzPageFetcherFactory)
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(context.cacheDir.resolve("coil_image_cache").toOkioPath())
                    .maxSizeBytes(256L * 1024 * 1024)
                    .build()
            }
            .crossfade(true)
            .build()
    }
}
