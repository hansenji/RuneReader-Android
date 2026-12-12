package dev.vikingsen.runereader.core.model

data class OfflineStorageStats(
    val pinnedBytes: Long,
    val prefetchBytes: Long,
    val pinnedChapterCount: Int,
    val prefetchCacheLimitMb: Int,
)

data class PinnedChapterSummary(
    val chapterId: Int,
    val seriesId: Int,
    val volumeId: Int,
    val seriesName: String,
    val chapterTitle: String,
    val totalPages: Int,
    val downloadedPages: Int,
    val totalBytes: Long,
    val status: DownloadStatus,
    val serverId: String = DEFAULT_LEGACY_SERVER_ID,
)
