package dev.vikingsen.runereader.core.model

data class ReadingProgress(
    val id: String,
    val serverId: String? = null,
    val chapterId: Int? = null,
    val localComicId: Long? = null,
    val seriesId: Int? = null,
    val volumeId: Int? = null,
    val libraryId: Int? = null,
    val pageNum: Int,
    val totalPages: Int,
    val locator: String? = null,
    val updatedAtEpochMs: Long,
    val isDirty: Boolean = false,
    val isCompleted: Boolean = false,
)

data class SeriesReaderOverride(
    val id: String,
    val serverId: String? = null,
    val seriesId: Int? = null,
    val localComicId: Long? = null,
    val readerMode: ReaderMode? = null,
    val fitMode: FitMode? = null,
    val doublePageMode: DoublePageMode? = null,
    val coverOffsetEnabled: Boolean? = null,
    val guidedViewMode: GuidedViewMode? = null,
    val updatedAtEpochMs: Long = 0L,
) {
    val hasAnyOverride: Boolean
        get() = readerMode != null ||
            fitMode != null ||
            doublePageMode != null ||
            coverOffsetEnabled != null ||
            guidedViewMode != null
}

data class PageDimension(
    val pageNumber: Int,
    val width: Int,
    val height: Int,
    val isWide: Boolean,
)

data class ReaderChapterInfo(
    val chapterId: Int,
    val seriesId: Int,
    val volumeId: Int,
    val libraryId: Int,
    val seriesName: String,
    val chapterTitle: String,
    val format: ContentFormat,
    val pageCount: Int,
    val pageDimensions: List<PageDimension>,
    val nextChapterId: Int?,
    val prevChapterId: Int?,
    val isLocal: Boolean = false,
    val localComicId: Long? = null,
    val localUri: String? = null,
    val doublePairs: Map<String, Int> = emptyMap(),
    val detectedReaderMode: ReaderMode? = null,
    val serverId: String = DEFAULT_LEGACY_SERVER_ID,
)

sealed interface PageSource {
    val pageNumber: Int

    data class LocalFile(
        override val pageNumber: Int,
        val filePath: String,
    ) : PageSource

    data class KavitaStream(
        override val pageNumber: Int,
        val chapterId: Int,
        val serverId: String = DEFAULT_LEGACY_SERVER_ID,
    ) : PageSource

    data class LocalCbzArchive(
        override val pageNumber: Int,
        val localComicId: Long,
        val uri: String,
        val entryName: String,
    ) : PageSource

    data class PdfPage(
        override val pageNumber: Int,
        val documentId: Long,
        val uri: String,
    ) : PageSource
}

sealed interface ReaderSpread {
    val primaryPageIndex: Int

    data class Single(val pageIndex: Int) : ReaderSpread {
        override val primaryPageIndex: Int = pageIndex
    }

    data class Double(
        val leadingPageIndex: Int,
        val trailingPageIndex: Int,
    ) : ReaderSpread {
        override val primaryPageIndex: Int = leadingPageIndex
    }
}
