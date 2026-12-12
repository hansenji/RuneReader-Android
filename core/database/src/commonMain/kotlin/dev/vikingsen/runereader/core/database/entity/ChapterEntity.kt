package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID

@Entity(
    tableName = "chapters",
    primaryKeys = ["serverId", "id"],
    indices = [
        Index(value = ["serverId", "volumeId"]),
        Index(value = ["serverId", "seriesId"]),
    ],
)
data class ChapterEntity(
    val serverId: String = DEFAULT_LEGACY_SERVER_ID,
    val id: Int,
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
