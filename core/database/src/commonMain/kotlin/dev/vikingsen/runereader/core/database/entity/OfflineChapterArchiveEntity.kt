package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "offline_chapter_archive",
    indices = [
        Index(value = ["seriesId"]),
        Index(value = ["volumeId"]),
        Index(value = ["lastAccessedAtEpochMs"]),
        Index(value = ["isPinned"]),
    ],
)
data class OfflineChapterArchiveEntity(
    @PrimaryKey val chapterId: Int,
    val seriesId: Int,
    val volumeId: Int,
    val filePath: String,
    val sizeBytes: Long,
    val pageCount: Int,
    val lastAccessedAtEpochMs: Long,
    val isPinned: Boolean,
)
