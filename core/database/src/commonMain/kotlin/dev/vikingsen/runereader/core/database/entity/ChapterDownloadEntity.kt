package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "chapter_downloads",
    indices = [
        Index(value = ["seriesId"]),
        Index(value = ["volumeId"]),
    ],
)
data class ChapterDownloadEntity(
    @PrimaryKey val chapterId: Int,
    val seriesId: Int,
    val volumeId: Int,
    val seriesName: String,
    val chapterTitle: String,
    val statusValue: String,
    val totalPages: Int,
    val downloadedPages: Int,
    val updatedAtEpochMs: Long,
)
