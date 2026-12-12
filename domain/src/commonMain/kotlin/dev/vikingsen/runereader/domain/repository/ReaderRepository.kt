package dev.vikingsen.runereader.domain.repository

import dev.vikingsen.runereader.core.model.PageSource
import dev.vikingsen.runereader.core.model.ReaderChapterInfo
import dev.vikingsen.runereader.core.model.ReadingProgress
import dev.vikingsen.runereader.core.model.SeriesReaderOverride
import kotlinx.coroutines.flow.Flow

interface ReaderRepository {
    suspend fun loadKavitaChapter(
        serverId: String,
        chapterId: Int,
        seriesId: Int,
        volumeId: Int,
        libraryId: Int,
    ): Result<ReaderChapterInfo>

    suspend fun loadLocalComic(localComicId: Long): Result<ReaderChapterInfo>

    suspend fun resolvePage(chapterInfo: ReaderChapterInfo, pageIndex: Int): PageSource

    fun observeProgress(
        serverId: String? = null,
        chapterId: Int? = null,
        localComicId: Long? = null,
    ): Flow<ReadingProgress?>

    suspend fun saveProgress(progress: ReadingProgress, immediate: Boolean = false)

    suspend fun flushDirtyProgress(serverId: String? = null): Result<Int>

    suspend fun getSeriesReaderOverride(
        serverId: String? = null,
        seriesId: Int? = null,
        localComicId: Long? = null,
    ): SeriesReaderOverride?

    suspend fun saveSeriesReaderOverride(override: SeriesReaderOverride)

    suspend fun clearSeriesReaderOverride(
        serverId: String? = null,
        seriesId: Int? = null,
        localComicId: Long? = null,
    )
}
