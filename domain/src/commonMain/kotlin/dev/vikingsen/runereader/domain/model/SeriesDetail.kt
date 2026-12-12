package dev.vikingsen.runereader.domain.model

import dev.vikingsen.runereader.core.model.Chapter
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID
import dev.vikingsen.runereader.core.model.Series
import dev.vikingsen.runereader.core.model.Volume

data class SeriesDetail(
    val series: Series,
    val volumes: List<Volume> = emptyList(),
    val chapters: List<Chapter> = emptyList(),
    val specials: List<Chapter> = emptyList(),
    val storylineChapters: List<Chapter> = emptyList(),
) {
    /**
     * Resolves the chapter to open when starting or resuming reading this series:
     * prefers the first in-progress chapter, then the first unread chapter, then the first chapter overall.
     */
    fun resolvePrimaryChapter(): Chapter? {
        val ordered = buildList {
            volumes.sortedBy { it.number }.forEach { vol ->
                addAll(vol.chapters.sortedBy { it.minNumber })
            }
            addAll(chapters.sortedBy { it.minNumber })
            addAll(storylineChapters.sortedBy { it.minNumber })
            addAll(specials.sortedBy { it.minNumber })
        }.distinctBy { it.id }

        if (ordered.isEmpty()) return null
        return ordered.firstOrNull { it.pages > 0 && it.pagesRead in 1 until it.pages }
            ?: ordered.firstOrNull { it.pagesRead == 0 }
            ?: ordered.firstOrNull()
    }
}

data class QuickLaunchTarget(
    val chapterId: Int,
    val seriesId: Int,
    val volumeId: Int,
    val libraryId: Int,
    val serverId: String = DEFAULT_LEGACY_SERVER_ID,
)
