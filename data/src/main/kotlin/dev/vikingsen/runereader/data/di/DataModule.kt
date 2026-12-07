package dev.vikingsen.runereader.data.di

import dev.vikingsen.runereader.data.network.ConnectivityNetworkMonitor
import dev.vikingsen.runereader.data.offline.AndroidAppStorageProvider
import dev.vikingsen.runereader.data.offline.AppStorageProvider
import dev.vikingsen.runereader.data.offline.ChapterArchiveDownloader
import dev.vikingsen.runereader.data.offline.OfflineStorageHelper
import dev.vikingsen.runereader.data.offline.PinnedDownloadManager
import dev.vikingsen.runereader.data.offline.PinnedDownloadScheduler
import dev.vikingsen.runereader.data.offline.TwoTierPrefetchEngine
import dev.vikingsen.runereader.data.offline.WorkManagerPinnedDownloadScheduler
import dev.vikingsen.runereader.data.repository.AuthRepositoryImpl
import dev.vikingsen.runereader.data.repository.LibraryRepositoryImpl
import dev.vikingsen.runereader.data.repository.LocalComicRepositoryImpl
import dev.vikingsen.runereader.data.repository.OfflineRepositoryImpl
import dev.vikingsen.runereader.data.repository.ReaderRepositoryImpl
import dev.vikingsen.runereader.data.repository.SettingsRepositoryImpl
import dev.vikingsen.runereader.data.sync.AppSyncCoordinator
import dev.vikingsen.runereader.data.sync.ProgressSyncEngine
import dev.vikingsen.runereader.data.sync.ProgressSyncScheduler
import dev.vikingsen.runereader.data.sync.WorkManagerProgressSyncScheduler
import dev.vikingsen.runereader.domain.network.NetworkMonitor
import dev.vikingsen.runereader.domain.repository.AuthRepository
import dev.vikingsen.runereader.domain.repository.LibraryRepository
import dev.vikingsen.runereader.domain.repository.LocalComicRepository
import dev.vikingsen.runereader.domain.repository.OfflineRepository
import dev.vikingsen.runereader.domain.repository.ReaderRepository
import dev.vikingsen.runereader.domain.repository.SettingsRepository
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.plugin.module.dsl.single

val dataModule = module {
    single<ConnectivityNetworkMonitor>() bind NetworkMonitor::class

    single<ProgressSyncScheduler> {
        WorkManagerProgressSyncScheduler(context = androidContext())
    }

    single {
        ProgressSyncEngine(
            readingProgressDao = get(),
            chapterDao = get(),
            remoteDataSource = get(),
            syncScheduler = get(),
        )
    }

    single {
        AppSyncCoordinator(
            networkMonitor = get(),
            progressSyncEngine = get(),
            onResumePendingDownloads = {
                get<PinnedDownloadManager>().resumePendingDownloadsIfAny()
            },
        ).apply { start() }
    }

    single<AppStorageProvider> {
        AndroidAppStorageProvider(context = androidContext())
    }

    single {
        OfflineStorageHelper(
            storageProvider = get(),
            offlineCacheDao = get(),
            preferencesManager = get(),
        )
    }

    single {
        ChapterArchiveDownloader(
            offlineCacheDao = get(),
            remoteDataSource = get(),
            archiveExtractor = get(),
            storageHelper = get(),
        )
    }

    single {
        TwoTierPrefetchEngine(
            offlineCacheDao = get(),
            chapterDao = get(),
            remoteDataSource = get(),
            preferencesManager = get(),
            networkMonitor = get(),
            storageHelper = get(),
            archiveDownloader = get(),
        )
    }

    single<PinnedDownloadScheduler> {
        WorkManagerPinnedDownloadScheduler(context = androidContext())
    }

    single {
        PinnedDownloadManager(
            offlineCacheDao = get(),
            chapterDao = get(),
            seriesDao = get(),
            remoteDataSource = get(),
            storageHelper = get(),
            archiveDownloader = get(),
            preferencesManager = get(),
            downloadScheduler = get(),
        )
    }

    single<AuthRepository> {
        AuthRepositoryImpl(
            context = androidContext(),
            remoteDataSource = get(),
            preferencesManager = get(),
            tokenStorage = get(),
            authEventBus = get(),
            database = get(),
            progressSyncEngine = get(),
            storageProvider = get(),
            onClearKavitaDownloads = {
                get<PinnedDownloadManager>().cancelAllPendingDownloads()
            },
        )
    }
    single<LibraryRepositoryImpl>() bind LibraryRepository::class
    single<ReaderRepositoryImpl>() bind ReaderRepository::class
    single<OfflineRepositoryImpl>() bind OfflineRepository::class
    single<LocalComicRepositoryImpl>() bind LocalComicRepository::class
    single<SettingsRepositoryImpl>() bind SettingsRepository::class
}
