package dev.vikingsen.runereader.feature.reader.api

import androidx.navigation3.runtime.NavKey
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID
import kotlinx.serialization.Serializable

@Serializable
enum class ChapterStartPosition {
    RESUME,
    FIRST_PAGE,
    LAST_PAGE,
}

sealed interface ReaderRoute : NavKey {
    @Serializable
    data class KavitaChapter(
        val chapterId: Int,
        val seriesId: Int,
        val volumeId: Int,
        val libraryId: Int,
        val startPosition: ChapterStartPosition = ChapterStartPosition.RESUME,
        val showTransitionBanner: Boolean = false,
        val serverId: String = DEFAULT_LEGACY_SERVER_ID,
    ) : ReaderRoute

    @Serializable
    data class LocalComic(
        val localComicId: Long,
    ) : ReaderRoute
}
