package dev.vikingsen.runereader.data.di

import dev.vikingsen.runereader.data.network.JvmNetworkMonitor
import dev.vikingsen.runereader.data.offline.AppStorageProvider
import dev.vikingsen.runereader.data.offline.JvmAppStorageProvider
import dev.vikingsen.runereader.data.offline.NoOpPinnedDownloadScheduler
import dev.vikingsen.runereader.data.offline.PinnedDownloadScheduler
import dev.vikingsen.runereader.data.repository.JvmLocalComicUriHandler
import dev.vikingsen.runereader.data.repository.LocalComicUriHandler
import dev.vikingsen.runereader.data.sync.NoOpProgressSyncScheduler
import dev.vikingsen.runereader.data.sync.ProgressSyncScheduler
import dev.vikingsen.runereader.domain.network.NetworkMonitor
import org.koin.core.module.Module
import org.koin.dsl.module

internal actual val dataPlatformModule: Module = module {
    single<NetworkMonitor> { JvmNetworkMonitor() }
    single<ProgressSyncScheduler> { NoOpProgressSyncScheduler }
    single<AppStorageProvider> { JvmAppStorageProvider() }
    single<PinnedDownloadScheduler> { NoOpPinnedDownloadScheduler }
    single<LocalComicUriHandler> { JvmLocalComicUriHandler(storageProvider = get()) }
}
