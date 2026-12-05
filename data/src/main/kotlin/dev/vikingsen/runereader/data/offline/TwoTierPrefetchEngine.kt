package dev.vikingsen.runereader.data.offline

import dev.vikingsen.runereader.core.database.dao.ChapterDao
import dev.vikingsen.runereader.core.database.dao.OfflineCacheDao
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
import java.io.File

internal class TwoTierPrefetchEngine(
    private val offlineCacheDao: OfflineCacheDao,
    private val chapterDao: ChapterDao,
    private val remoteDataSource: KavitaRemoteDataSource,
    private val preferencesManager: PreferencesManager,
    private val networkMonitor: NetworkMonitor,
    private val storageHelper: OfflineStorageHelper,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private var tier1Job: Job? = null
    private var tier2Job: Job? = null
    private var tier2ChapterId: Int? = null
    private var tier2LookaheadJob: Job? = null
    private var tier2LookaheadChapterId: Int? = null

    fun startPrefetch(
        chapterInfo: ReaderChapterInfo,
        currentPage: Int,
    ) {
        if (chapterInfo.isLocal || chapterInfo.pageCount <= 0) return
        if (!networkMonitor.isOnline.value) return

        val chapterId = chapterInfo.chapterId
        val startPage = currentPage.coerceIn(0, chapterInfo.pageCount - 1)
        val endPage = (startPage + IMMEDIATE_WINDOW_AHEAD).coerceAtMost(chapterInfo.pageCount - 1)

        // Tier 1 (High Priority): currentPage and currentPage + 1..3
        tier1Job?.cancel()
        tier1Job = scope.launch {
            try {
                for (page in startPage..endPage) {
                    currentCoroutineContext().ensureActive()
                    val ok = prefetchSinglePage(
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

        // Tier 2a (Low Priority Background): remaining pages of active chapter only
        if (tier2ChapterId != chapterId) {
            tier2Job?.cancel()
            tier2LookaheadJob?.cancel()
            tier2LookaheadChapterId = null
            tier2ChapterId = chapterId
            tier2Job = scope.launch {
                try {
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
                    runTier2ActiveChapterPrefetch(chapterInfo)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    // Prefetch failures are non-fatal
                }
            }
        }

        // Tier 2b (Lookahead): next chapter / remaining volume chapters only when near the end
        if (isNearEnd(startPage, chapterInfo.pageCount) && tier2LookaheadChapterId != chapterId) {
            tier2LookaheadJob?.cancel()
            tier2LookaheadChapterId = chapterId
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

        prefetchChapterPages(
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

        when (prefs.prefetchScope) {
            PrefetchScope.ACTIVE_CHAPTER -> Unit
            PrefetchScope.NEXT_CHAPTER -> {
                prefetchNextChapter(chapterInfo, prefs.prefetchWifiOnly)
            }
            PrefetchScope.CURRENT_VOLUME -> {
                val cachedChapters = chapterDao.getByVolumeId(chapterInfo.volumeId)
                val targetIds = if (cachedChapters.isNotEmpty()) {
                    cachedChapters
                        .filter { it.id != chapterInfo.chapterId }
                        .map { it.id to it.pages }
                } else {
                    runCatching { remoteDataSource.getVolumes(chapterInfo.seriesId) }
                        .getOrNull()
                        ?.firstOrNull { it.id == chapterInfo.volumeId }
                        ?.chapters
                        ?.filter { it.id != chapterInfo.chapterId }
                        ?.map { it.id to it.pages }
                        .orEmpty()
                }
                if (targetIds.isEmpty()) {
                    // Single-chapter volume or last chapter in volume: prefetch next volume's first chapter
                    prefetchNextChapter(chapterInfo, prefs.prefetchWifiOnly)
                } else {
                    for ((chapId, knownPages) in targetIds) {
                        currentCoroutineContext().ensureActive()
                        val pageCount = if (knownPages > 0) {
                            knownPages
                        } else {
                            runCatching {
                                remoteDataSource.getChapterInfo(chapId, includeDimensions = false).pages
                            }.getOrDefault(0)
                        }
                        if (pageCount > 0) {
                            prefetchChapterPages(
                                chapterId = chapId,
                                seriesId = chapterInfo.seriesId,
                                volumeId = chapterInfo.volumeId,
                                pageCount = pageCount,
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
        val nextChapterId = chapterInfo.nextChapterId
            ?: runCatching {
                remoteDataSource.getNextChapter(
                    seriesId = chapterInfo.seriesId,
                    volumeId = chapterInfo.volumeId,
                    currentChapterId = chapterInfo.chapterId,
                )
            }.getOrNull()?.takeIf { it > 0 }
        if (nextChapterId != null) {
            val info = runCatching {
                remoteDataSource.getChapterInfo(nextChapterId, includeDimensions = false)
            }.getOrNull()
            if (info != null && info.pages > 0) {
                prefetchChapterPages(
                    chapterId = nextChapterId,
                    seriesId = info.seriesId.takeIf { it > 0 } ?: chapterInfo.seriesId,
                    volumeId = info.volumeId.takeIf { it > 0 } ?: chapterInfo.volumeId,
                    pageCount = info.pages,
                    prefsWifiOnly = prefsWifiOnly,
                )
            }
        }
    }

    private suspend fun prefetchChapterPages(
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
                chapterId = chapterId,
                pageNumber = page,
                seriesId = seriesId,
                volumeId = volumeId,
            )
            if (!ok) return
            storageHelper.evictUnpinnedToLimit()
        }
    }

    /**
     * Returns `true` if prefetching may continue, or `false` if disk headroom is exhausted.
     */
    private suspend fun prefetchSinglePage(
        chapterId: Int,
        pageNumber: Int,
        seriesId: Int,
        volumeId: Int,
    ): Boolean {
        return try {
            storageHelper.withPageLock(chapterId, pageNumber) {
                val existing = offlineCacheDao.getPage(chapterId, pageNumber)
                if (existing != null && File(existing.filePath).exists()) {
                    if (!existing.isPinned) {
                        offlineCacheDao.touchPage(chapterId, pageNumber, clock())
                    }
                    return@withPageLock true
                }
                if (!storageHelper.hasSufficientFreeSpace()) {
                    storageHelper.evictUnpinnedToLimit()
                    if (!storageHelper.hasSufficientFreeSpace()) {
                        return@withPageLock false
                    }
                }
                val bytes = remoteDataSource.getReaderImage(chapterId, pageNumber)
                if (!storageHelper.hasSufficientFreeSpace(bytes.size.toLong())) {
                    storageHelper.evictUnpinnedToLimit()
                    if (!storageHelper.hasSufficientFreeSpace(bytes.size.toLong())) {
                        return@withPageLock false
                    }
                }
                val file = storageHelper.writePageBytes(chapterId, pageNumber, bytes)
                storageHelper.upsertPageRecord(
                    chapterId = chapterId,
                    pageNumber = pageNumber,
                    seriesId = seriesId,
                    volumeId = volumeId,
                    file = file,
                    isPinned = false,
                )
                true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Prefetch failures are non-fatal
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
