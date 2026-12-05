package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "chapters",
    indices = [
        Index(value = ["volumeId"]),
        Index(value = ["seriesId"]),
    ],
)
data class ChapterEntity(
    @PrimaryKey val id: Int,
    val volumeId: Int,
    val seriesId: Int,
    val number: String,
    val minNumber: Float,
    val maxNumber: Float,
    val range: String,
    val title: String,
    val pages: Int,
    val pagesRead: Int,
    val isSpecial: Boolean,
    val fileCount: Int,
    val lastReadingProgressUtcEpochMs: Long,
)
