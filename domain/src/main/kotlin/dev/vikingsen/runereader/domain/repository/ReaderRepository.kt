package dev.vikingsen.runereader.domain.repository

import dev.vikingsen.runereader.core.model.PageSource
import dev.vikingsen.runereader.core.model.ReaderChapterInfo
import dev.vikingsen.runereader.core.model.ReadingProgress
import kotlinx.coroutines.flow.Flow

interface ReaderRepository {
    suspend fun loadKavitaChapter(
        chapterId: Int,
        seriesId: Int,
        volumeId: Int,
        libraryId: Int,
    ): Result<ReaderChapterInfo>

    suspend fun loadLocalComic(localComicId: Long): Result<ReaderChapterInfo>

    suspend fun resolvePage(chapterInfo: ReaderChapterInfo, pageIndex: Int): PageSource

    fun observeProgress(
        chapterId: Int? = null,
        localComicId: Long? = null,
    ): Flow<ReadingProgress?>

    suspend fun saveProgress(progress: ReadingProgress, immediate: Boolean = false)

    suspend fun flushDirtyProgress(): Result<Int>
}
