package dev.vikingsen.runereader.data.di

import dev.vikingsen.runereader.data.offline.ChapterArchiveDownloader
import dev.vikingsen.runereader.data.offline.OfflineStorageHelper
import dev.vikingsen.runereader.data.offline.OpdsDownloadManager
import dev.vikingsen.runereader.data.offline.PinnedDownloadManager
import dev.vikingsen.runereader.data.offline.TwoTierPrefetchEngine
import dev.vikingsen.runereader.data.repository.AuthRepositoryImpl
import dev.vikingsen.runereader.data.repository.DictionaryRepositoryImpl
import dev.vikingsen.runereader.data.repository.KosyncRepositoryImpl
import dev.vikingsen.runereader.data.repository.LibraryRepositoryImpl
import dev.vikingsen.runereader.data.repository.LocalComicRepositoryImpl
import dev.vikingsen.runereader.data.repository.OfflineRepositoryImpl
import dev.vikingsen.runereader.data.repository.OpdsRepositoryImpl
import dev.vikingsen.runereader.data.repository.ReaderRepositoryImpl
import dev.vikingsen.runereader.data.repository.SettingsRepositoryImpl
import dev.vikingsen.runereader.data.repository.SourceRepositoryImpl
import dev.vikingsen.runereader.data.sync.AppSyncCoordinator
import dev.vikingsen.runereader.data.sync.ProgressSyncEngine
import dev.vikingsen.runereader.domain.repository.AuthRepository
import dev.vikingsen.runereader.domain.repository.DictionaryRepository
import dev.vikingsen.runereader.domain.repository.KosyncRepository
import dev.vikingsen.runereader.domain.repository.LibraryRepository
import dev.vikingsen.runereader.domain.repository.LocalComicRepository
import dev.vikingsen.runereader.domain.repository.OfflineRepository
import dev.vikingsen.runereader.domain.repository.OpdsRepository
import dev.vikingsen.runereader.domain.repository.ReaderRepository
import dev.vikingsen.runereader.domain.repository.SettingsRepository
import dev.vikingsen.runereader.domain.repository.SourceRepository
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.plugin.module.dsl.single

internal expect val dataPlatformModule: Module

val dataModule = module {
    includes(dataPlatformModule)

    single<KosyncRepository> {
        KosyncRepositoryImpl(
            remoteDataSource = get(),
            preferencesManager = get(),
            tokenStorage = get(),
            localComicDao = get(),
            readingProgressDao = get(),
            uriHandler = get(),
        )
    }

    single {
        ProgressSyncEngine(
            readingProgressDao = get(),
            chapterDao = get(),
            remoteDataSource = get(),
            syncScheduler = get(),
            kosyncRepository = get(),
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
            pdfPageRenderer = get(),
            epubParser = getOrNull(),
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

    single {
        OpdsDownloadManager(
            opdsRepository = get(),
            preferencesManager = get(),
            downloadScheduler = get(),
        )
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
            opdsDownloadManager = get(),
        )
    }

    single<AuthRepository> {
        AuthRepositoryImpl(
            remoteDataSource = get(),
            preferencesManager = get(),
            tokenStorage = get(),
            authEventBus = get(),
            database = get(),
            progressSyncEngine = get(),
            storageProvider = get(),
            onClearKavitaDownloads = { serverId ->
                val dm = get<PinnedDownloadManager>()
                if (serverId != null) {
                    dm.cancelPendingDownloadsForServer(serverId)
                } else {
                    dm.cancelAllPendingDownloads()
                }
            },
        )
    }
    single<LibraryRepositoryImpl>() bind LibraryRepository::class
    single<ReaderRepository> {
        val downloader = get<ChapterArchiveDownloader>()
        val offlineCacheDao = get<dev.vikingsen.runereader.core.database.dao.OfflineCacheDao>()
        ReaderRepositoryImpl(
            remoteDataSource = get(),
            chapterDao = get(),
            seriesDao = get(),
            libraryDao = get(),
            offlineCacheDao = offlineCacheDao,
            readingProgressDao = get(),
            localComicDao = get(),
            seriesReaderOverrideDao = get(),
            archiveExtractor = get(),
            progressSyncEngine = get(),
            pdfPageRenderer = get(),
            ensureKavitaPdfCached = { serverId, chapterId, seriesId, volumeId ->
                val outcome = downloader.downloadChapterPdf(
                    serverId = serverId,
                    chapterId = chapterId,
                    seriesId = seriesId,
                    volumeId = volumeId,
                    isPinned = false,
                )
                if (outcome == dev.vikingsen.runereader.data.offline.ChapterArchiveDownloadOutcome.DOWNLOADED) {
                    offlineCacheDao.getChapterArchive(serverId, chapterId)?.filePath
                } else {
                    null
                }
            },
            epubParser = getOrNull(),
            ensureKavitaEpubCached = { serverId, chapterId, seriesId, volumeId ->
                val outcome = downloader.downloadChapterEpub(
                    serverId = serverId,
                    chapterId = chapterId,
                    seriesId = seriesId,
                    volumeId = volumeId,
                    isPinned = false,
                )
                if (outcome == dev.vikingsen.runereader.data.offline.ChapterArchiveDownloadOutcome.DOWNLOADED) {
                    offlineCacheDao.getChapterArchive(serverId, chapterId)?.filePath
                } else {
                    null
                }
            },
        )
    }
    single<OfflineRepositoryImpl>() bind OfflineRepository::class
    single<LocalComicRepository> {
        LocalComicRepositoryImpl(
            localComicDao = get(),
            readingProgressDao = get(),
            seriesReaderOverrideDao = get(),
            archiveExtractor = get(),
            storageProvider = get(),
            uriHandler = get(),
            pdfPageRenderer = get(),
            epubParser = getOrNull(),
        )
    }
    single<SettingsRepositoryImpl>() bind SettingsRepository::class
    single<OpdsRepository> {
        OpdsRepositoryImpl(
            remoteDataSource = get(),
            preferencesManager = get(),
            tokenStorage = get(),
            localComicRepository = get(),
            storageProvider = get(),
        )
    }
    single<SourceRepository> {
        SourceRepositoryImpl(
            preferencesManager = get(),
            offlineRepository = get(),
            opdsDownloadManager = get(),
        )
    }
    single<DictionaryRepository> {
        DictionaryRepositoryImpl(
            dictionaryDao = get(),
            starDictEngine = get(),
            remoteDataSource = get(),
            storageProvider = get(),
            uriHandler = get(),
            preferencesManager = get(),
        )
    }
}
