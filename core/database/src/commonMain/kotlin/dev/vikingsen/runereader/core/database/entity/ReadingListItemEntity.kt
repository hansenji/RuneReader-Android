package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "reading_list_items",
    indices = [
        Index(value = ["readingListId", "sortOrder"]),
    ],
)
data class ReadingListItemEntity(
    @PrimaryKey val id: Int,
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
