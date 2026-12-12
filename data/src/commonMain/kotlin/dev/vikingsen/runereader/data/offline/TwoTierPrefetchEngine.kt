package dev.vikingsen.runereader.data.offline

import dev.vikingsen.runereader.core.database.dao.ChapterDao
import dev.vikingsen.runereader.core.database.dao.OfflineCacheDao
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.PrefetchScope
import dev.vikingsen.runereader.core.model.ReaderChapterInfo
import dev.vikingsen.runereader.core.network.KavitaRemoteDataSource
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.domain.network.NetworkMonitor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlin.time.Clock

internal class TwoTierPrefetchEngine(
    private val offlineCacheDao: OfflineCacheDao,
    private val chapterDao: ChapterDao,
    private val remoteDataSource: KavitaRemoteDataSource,
    private val preferencesManager: PreferencesManager,
    private val networkMonitor: NetworkMonitor,
    private val storageHelper: OfflineStorageHelper,
    private val archiveDownloader: ChapterArchiveDownloader,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private var tier1Job: Job? = null
    private var tier2Job: Job? = null
    private var tier2ChapterKey: Pair<String, Int>? = null
    private var tier2LookaheadJob: Job? = null
    private var tier2LookaheadChapterKey: Pair<String, Int>? = null

    fun startPrefetch(
        chapterInfo: ReaderChapterInfo,
        currentPage: Int,
    ) {
        if (chapterInfo.isLocal || chapterInfo.pageCount <= 0) return
        if (!networkMonitor.isOnline.value) return

        val serverId = chapterInfo.serverId
        val chapterId = chapterInfo.chapterId
        val chapterKey = serverId to chapterId
        val startPage = currentPage.coerceIn(0, chapterInfo.pageCount - 1)
        val endPage = (startPage + IMMEDIATE_WINDOW_AHEAD).coerceAtMost(chapterInfo.pageCount - 1)

        if (chapterInfo.format == ContentFormat.PDF || chapterInfo.format == ContentFormat.EPUB) {
            if (isNearEnd(startPage, chapterInfo.pageCount) && tier2LookaheadChapterKey != chapterKey) {
                tier2LookaheadJob?.cancel()
                tier2LookaheadChapterKey = chapterKey
                tier2LookaheadJob = scope.launch {
                    try {
                        runTier2LookaheadPrefetch(chapterInfo)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        // Prefetch failures are non-fatal
                    }
                }
            }
            return
        }

        // Tier 1 (High Priority): currentPage and currentPage + 1..3 for speedy startup
        tier1Job?.cancel()
        tier1Job = scope.launch {
            try {
                if (hasCachedChapterArchive(serverId, chapterId)) {
                    return@launch
                }
                for (page in startPage..endPage) {
                    currentCoroutineContext().ensureActive()
                    if (hasCachedChapterArchive(serverId, chapterId)) {
                        return@launch
                    }
                    val ok = prefetchSinglePage(
                        serverId = serverId,
                        chapterId = chapterId,
                        pageNumber = page,
                        seriesId = chapterInfo.seriesId,
                        volumeId = chapterInfo.volumeId,
                    )
                    if (!ok) break
                }
                storageHelper.evictUnpinnedToLimit()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Prefetch failures (including low-storage / SQLiteFullException) are non-fatal
            }
        }

        val activeTier1 = tier1Job
        if (tier2ChapterKey != chapterKey) {
            tier2Job?.cancel()
            tier2LookaheadJob?.cancel()
            tier2LookaheadChapterKey = null
            tier2ChapterKey = chapterKey
            tier2Job = scope.launch {
                try {
                    activeTier1?.join()
                    runTier2ActiveChapterPrefetch(chapterInfo)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    // Prefetch failures are non-fatal
                }
            }
        } else if (tier2Job?.isActive != true) {
            tier2Job = scope.launch {
                try {
                    activeTier1?.join()
                    runTier2ActiveChapterPrefetch(chapterInfo)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    // Prefetch failures are non-fatal
                }
            }
        }

        if (isNearEnd(startPage, chapterInfo.pageCount) && tier2LookaheadChapterKey != chapterKey) {
            tier2LookaheadJob?.cancel()
            tier2LookaheadChapterKey = chapterKey
            tier2LookaheadJob = scope.launch {
                try {
                    runTier2LookaheadPrefetch(chapterInfo)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    // Prefetch failures are non-fatal
                }
            }
        }
    }

    private suspend fun runTier2ActiveChapterPrefetch(chapterInfo: ReaderChapterInfo) {
        val prefs = preferencesManager.getPreferences()
        if (!networkMonitor.isOnline.value) return
        if (prefs.prefetchWifiOnly && !networkMonitor.isUnmetered) return

        prefetchChapterCbzOrFallback(
            serverId = chapterInfo.serverId,
            chapterId = chapterInfo.chapterId,
            seriesId = chapterInfo.seriesId,
            volumeId = chapterInfo.volumeId,
            pageCount = chapterInfo.pageCount,
            prefsWifiOnly = prefs.prefetchWifiOnly,
        )
    }

    private suspend fun runTier2LookaheadPrefetch(chapterInfo: ReaderChapterInfo) {
        val prefs = preferencesManager.getPreferences()
        if (!networkMonitor.isOnline.value) return
        if (prefs.prefetchWifiOnly && !networkMonitor.isUnmetered) return
        val serverId = chapterInfo.serverId

        when (prefs.prefetchScope) {
            PrefetchScope.ACTIVE_CHAPTER -> Unit
            PrefetchScope.NEXT_CHAPTER -> {
                prefetchNextChapter(chapterInfo, prefs.prefetchWifiOnly)
            }
            PrefetchScope.CURRENT_VOLUME -> {
                val cachedChapters = chapterDao.getByVolumeId(serverId, chapterInfo.volumeId)
                val targetIds = if (cachedChapters.isNotEmpty()) {
                    cachedChapters
                        .filter { it.id != chapterInfo.chapterId }
                        .map { it.id to it.pages }
                } else {
                    runCatching { remoteDataSource.getVolumes(serverId, chapterInfo.seriesId) }
                        .getOrNull()
                        ?.firstOrNull { it.id == chapterInfo.volumeId }
                        ?.chapters
                        ?.filter { it.id != chapterInfo.chapterId }
                        ?.map { it.id to it.pages }
                        .orEmpty()
                }
                if (targetIds.isEmpty()) {
                    prefetchNextChapter(chapterInfo, prefs.prefetchWifiOnly)
                } else {
                    for ((chapId, knownPages) in targetIds) {
                        currentCoroutineContext().ensureActive()
                        val pageCount = if (knownPages > 0) {
                            knownPages
                        } else {
                            runCatching {
                                remoteDataSource.getChapterInfo(serverId, chapId, includeDimensions = false).pages
                            }.getOrDefault(0)
                        }
                        if (pageCount > 0) {
                            prefetchChapterCbzOrFallback(
                                serverId = serverId,
                                chapterId = chapId,
                                seriesId = chapterInfo.seriesId,
                                volumeId = chapterInfo.volumeId,
                                pageCount = pageCount,
                                format = chapterInfo.format,
                                prefsWifiOnly = prefs.prefetchWifiOnly,
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun prefetchNextChapter(
        chapterInfo: ReaderChapterInfo,
        prefsWifiOnly: Boolean,
    ) {
        val serverId = chapterInfo.serverId
        val nextChapterId = chapterInfo.nextChapterId
            ?: runCatching {
                remoteDataSource.getNextChapter(
                    serverId = serverId,
                    seriesId = chapterInfo.seriesId,
                    volumeId = chapterInfo.volumeId,
                    currentChapterId = chapterInfo.chapterId,
                )
            }.getOrNull()?.takeIf { it > 0 }
        if (nextChapterId != null) {
            val info = runCatching {
                remoteDataSource.getChapterInfo(serverId, nextChapterId, includeDimensions = false)
            }.getOrNull()
            val resolvedSeriesId = info?.seriesId?.takeIf { it > 0 } ?: chapterInfo.seriesId
            val resolvedVolumeId = info?.volumeId?.takeIf { it > 0 } ?: chapterInfo.volumeId
            val resolvedPages = info?.pages ?: 0
            val resolvedFormat = info?.seriesFormat?.let { ContentFormat.fromKavitaInt(it) }
                ?: chapterInfo.format
            prefetchChapterCbzOrFallback(
                serverId = serverId,
                chapterId = nextChapterId,
                seriesId = resolvedSeriesId,
                volumeId = resolvedVolumeId,
                pageCount = resolvedPages,
                format = resolvedFormat,
                prefsWifiOnly = prefsWifiOnly,
            )
        }
    }

    private suspend fun hasCachedChapterArchive(serverId: String, chapterId: Int): Boolean {
        val archive = offlineCacheDao.getChapterArchive(serverId, chapterId) ?: return false
        if (!storageHelper.exists(archive.filePath)) return false
        if (!archive.isPinned) {
            offlineCacheDao.touchChapterArchive(serverId, chapterId, clock())
        }
        return true
    }

    private suspend fun prefetchChapterCbzOrFallback(
        serverId: String,
        chapterId: Int,
        seriesId: Int,
        volumeId: Int,
        pageCount: Int,
        format: ContentFormat = ContentFormat.ARCHIVE,
        prefsWifiOnly: Boolean,
    ) {
        if (!networkMonitor.isOnline.value) return
        if (prefsWifiOnly && !networkMonitor.isUnmetered) return

        if (format == ContentFormat.PDF) {
            archiveDownloader.downloadChapterPdf(
                serverId = serverId,
                chapterId = chapterId,
                seriesId = seriesId,
                volumeId = volumeId,
                isPinned = false,
                canContinue = { networkMonitor.isOnline.value && (!prefsWifiOnly || networkMonitor.isUnmetered) },
            )
            return
        }

        if (format == ContentFormat.EPUB) {
            archiveDownloader.downloadChapterEpub(
                serverId = serverId,
                chapterId = chapterId,
                seriesId = seriesId,
                volumeId = volumeId,
                isPinned = false,
                canContinue = { networkMonitor.isOnline.value && (!prefsWifiOnly || networkMonitor.isUnmetered) },
            )
            return
        }

        val outcome = archiveDownloader.downloadChapterCbz(
            serverId = serverId,
            chapterId = chapterId,
            seriesId = seriesId,
            volumeId = volumeId,
            isPinned = false,
            canContinue = { networkMonitor.isOnline.value && (!prefsWifiOnly || networkMonitor.isUnmetered) },
        )
        if (outcome == ChapterArchiveDownloadOutcome.FALLBACK_TO_PAGES && pageCount > 0) {
            prefetchChapterPages(
                serverId = serverId,
                chapterId = chapterId,
                seriesId = seriesId,
                volumeId = volumeId,
                pageCount = pageCount,
                prefsWifiOnly = prefsWifiOnly,
            )
        }
    }

    private suspend fun prefetchChapterPages(
        serverId: String,
        chapterId: Int,
        seriesId: Int,
        volumeId: Int,
        pageCount: Int,
        prefsWifiOnly: Boolean,
    ) {
        for (page in 0 until pageCount) {
            currentCoroutineContext().ensureActive()
            if (!networkMonitor.isOnline.value) return
            if (prefsWifiOnly && !networkMonitor.isUnmetered) return
            val ok = prefetchSinglePage(
                serverId = serverId,
                chapterId = chapterId,
                pageNumber = page,
                seriesId = seriesId,
                volumeId = volumeId,
            )
            if (!ok) return
            storageHelper.evictUnpinnedToLimit()
        }
    }

    private suspend fun prefetchSinglePage(
        serverId: String,
        chapterId: Int,
        pageNumber: Int,
        seriesId: Int,
        volumeId: Int,
    ): Boolean {
        return try {
            storageHelper.withPageLock(serverId, chapterId, pageNumber) {
                val existing = offlineCacheDao.getPage(serverId, chapterId, pageNumber)
                if (existing != null && storageHelper.exists(existing.filePath)) {
                    if (!existing.isPinned) {
                        offlineCacheDao.touchPage(serverId, chapterId, pageNumber, clock())
                    }
                    return@withPageLock true
                }
                if (!storageHelper.hasSufficientFreeSpace()) {
                    storageHelper.evictUnpinnedToLimit()
                    if (!storageHelper.hasSufficientFreeSpace()) {
                        return@withPageLock false
                    }
                }
                val bytes = remoteDataSource.getReaderImage(serverId, chapterId, pageNumber)
                if (!storageHelper.hasSufficientFreeSpace(bytes.size.toLong())) {
                    storageHelper.evictUnpinnedToLimit()
                    if (!storageHelper.hasSufficientFreeSpace(bytes.size.toLong())) {
                        return@withPageLock false
                    }
                }
                val path = storageHelper.writePageBytes(serverId, chapterId, pageNumber, bytes)
                storageHelper.upsertPageRecord(
                    serverId = serverId,
                    chapterId = chapterId,
                    pageNumber = pageNumber,
                    seriesId = seriesId,
                    volumeId = volumeId,
                    path = path,
                    isPinned = false,
                )
                true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            storageHelper.hasSufficientFreeSpace()
        }
    }

    companion object {
        private const val IMMEDIATE_WINDOW_AHEAD = 3
        private const val NEAR_END_MAX_PAGES = 10
        private const val NEAR_END_FRACTION = 0.20f

        internal fun isNearEnd(currentPage: Int, pageCount: Int): Boolean {
            if (pageCount <= 1) return pageCount == 1
            val remaining = (pageCount - 1) - currentPage.coerceIn(0, pageCount - 1)
            val threshold = minOf(NEAR_END_MAX_PAGES, maxOf(1, (pageCount * NEAR_END_FRACTION).toInt()))
            return remaining <= threshold
        }
    }
}
