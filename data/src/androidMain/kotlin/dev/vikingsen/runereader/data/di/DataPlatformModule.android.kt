package dev.vikingsen.runereader.data.di

import dev.vikingsen.runereader.data.network.ConnectivityNetworkMonitor
import dev.vikingsen.runereader.data.offline.AndroidAppStorageProvider
import dev.vikingsen.runereader.data.offline.AppStorageProvider
import dev.vikingsen.runereader.data.offline.PinnedDownloadScheduler
import dev.vikingsen.runereader.data.offline.WorkManagerPinnedDownloadScheduler
import dev.vikingsen.runereader.data.repository.AndroidLocalComicUriHandler
import dev.vikingsen.runereader.data.repository.LocalComicUriHandler
import dev.vikingsen.runereader.data.sync.ProgressSyncScheduler
import dev.vikingsen.runereader.data.sync.WorkManagerProgressSyncScheduler
import dev.vikingsen.runereader.domain.network.NetworkMonitor
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.plugin.module.dsl.single

internal actual val dataPlatformModule: Module = module {
    single<ConnectivityNetworkMonitor>() bind NetworkMonitor::class
    single<ProgressSyncScheduler> {
        WorkManagerProgressSyncScheduler(context = androidContext())
    }
    single<AppStorageProvider> {
        AndroidAppStorageProvider(context = androidContext())
    }
    single<PinnedDownloadScheduler> {
        WorkManagerPinnedDownloadScheduler(context = androidContext())
    }
    single<LocalComicUriHandler> {
        AndroidLocalComicUriHandler(
            context = androidContext(),
            storageProvider = get(),
        )
    }
}
