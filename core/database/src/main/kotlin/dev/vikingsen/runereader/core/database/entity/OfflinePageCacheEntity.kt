package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "offline_page_cache",
    primaryKeys = ["chapterId", "pageNumber"],
    indices = [
        Index(value = ["seriesId"]),
        Index(value = ["volumeId"]),
        Index(value = ["lastAccessedAtEpochMs"]),
        Index(value = ["isPinned"]),
    ],
)
data class OfflinePageCacheEntity(
    val chapterId: Int,
    val pageNumber: Int,
    val seriesId: Int,
    val volumeId: Int,
    val filePath: String,
    val sizeBytes: Long,
    val lastAccessedAtEpochMs: Long,
    val isPinned: Boolean,
)
