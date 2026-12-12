package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID

@Entity(
    tableName = "chapter_downloads",
    primaryKeys = ["serverId", "chapterId"],
    indices = [
        Index(value = ["serverId", "seriesId"]),
        Index(value = ["serverId", "volumeId"]),
    ],
)
data class ChapterDownloadEntity(
    val serverId: String = DEFAULT_LEGACY_SERVER_ID,
    val chapterId: Int,
    val seriesId: Int,
    val volumeId: Int,
    val seriesName: String,
    val chapterTitle: String,
    val statusValue: String,
    val totalPages: Int,
    val downloadedPages: Int,
    val updatedAtEpochMs: Long,
)
