package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID

@Entity(
    tableName = "offline_page_cache",
    primaryKeys = ["serverId", "chapterId", "pageNumber"],
    indices = [
        Index(value = ["serverId", "seriesId"]),
        Index(value = ["serverId", "volumeId"]),
        Index(value = ["lastAccessedAtEpochMs"]),
        Index(value = ["isPinned"]),
    ],
)
data class OfflinePageCacheEntity(
    val serverId: String = DEFAULT_LEGACY_SERVER_ID,
    val chapterId: Int,
    val pageNumber: Int,
    val seriesId: Int,
    val volumeId: Int,
    val filePath: String,
    val sizeBytes: Long,
    val lastAccessedAtEpochMs: Long,
    val isPinned: Boolean,
)
