package dev.vikingsen.runereader.domain.model

import dev.vikingsen.runereader.core.model.Chapter
import dev.vikingsen.runereader.core.model.Series
import dev.vikingsen.runereader.core.model.Volume

data class SeriesDetail(
    val series: Series,
    val volumes: List<Volume> = emptyList(),
    val chapters: List<Chapter> = emptyList(),
    val specials: List<Chapter> = emptyList(),
    val storylineChapters: List<Chapter> = emptyList(),
)
