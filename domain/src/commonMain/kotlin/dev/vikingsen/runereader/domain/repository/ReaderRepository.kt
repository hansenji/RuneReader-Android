package dev.vikingsen.runereader.domain.repository

import dev.vikingsen.runereader.core.model.PageSource
import dev.vikingsen.runereader.core.model.ReaderChapterInfo
import dev.vikingsen.runereader.core.model.ReaderTarget
import dev.vikingsen.runereader.core.model.ReadingProgress
import dev.vikingsen.runereader.core.model.SeriesReaderOverride
import kotlinx.coroutines.flow.Flow

interface ReaderRepository {
    suspend fun loadTarget(target: ReaderTarget): Result<ReaderChapterInfo> = when (target) {
        is ReaderTarget.KavitaChapter -> loadKavitaChapter(
            serverId = target.serverId,
            chapterId = target.chapterId,
            seriesId = target.seriesId,
            volumeId = target.volumeId,
            libraryId = target.libraryId,
        )
        is ReaderTarget.LocalComic -> loadLocalComic(target.localComicId)
    }

    fun observeProgress(target: ReaderTarget): Flow<ReadingProgress?> = when (target) {
        is ReaderTarget.KavitaChapter -> observeProgress(
            serverId = target.serverId,
            chapterId = target.chapterId,
        )
        is ReaderTarget.LocalComic -> observeProgress(
            localComicId = target.localComicId,
        )
    }

    suspend fun getReaderOverride(target: ReaderTarget): SeriesReaderOverride? = when (target) {
        is ReaderTarget.KavitaChapter -> getSeriesReaderOverride(
            serverId = target.serverId,
            seriesId = target.seriesId,
        )
        is ReaderTarget.LocalComic -> getSeriesReaderOverride(
            localComicId = target.localComicId,
        )
    }

    suspend fun clearReaderOverride(target: ReaderTarget) = when (target) {
        is ReaderTarget.KavitaChapter -> clearSeriesReaderOverride(
            serverId = target.serverId,
            seriesId = target.seriesId,
        )
        is ReaderTarget.LocalComic -> clearSeriesReaderOverride(
            localComicId = target.localComicId,
        )
    }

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
