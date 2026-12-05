package dev.vikingsen.runereader.feature.reader.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

sealed interface ReaderRoute : NavKey {
    @Serializable
    data class KavitaChapter(
        val chapterId: Int,
        val seriesId: Int,
        val volumeId: Int,
        val libraryId: Int,
    ) : ReaderRoute

    @Serializable
    data class LocalComic(
        val localComicId: Long,
    ) : ReaderRoute
}
