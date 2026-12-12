package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID

@Entity(
    tableName = "reading_list_items",
    primaryKeys = ["serverId", "id"],
    indices = [
        Index(value = ["serverId", "readingListId", "sortOrder"]),
    ],
)
data class ReadingListItemEntity(
    val serverId: String = DEFAULT_LEGACY_SERVER_ID,
    val id: Int,
    val readingListId: Int,
    val seriesId: Int,
    val seriesName: String,
    val volumeId: Int,
    val volumeNumber: String?,
    val chapterId: Int,
    val chapterNumber: String?,
    val title: String?,
    val sortOrder: Int,
)
