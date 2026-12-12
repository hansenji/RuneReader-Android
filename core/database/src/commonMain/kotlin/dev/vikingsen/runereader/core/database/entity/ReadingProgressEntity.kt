package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "reading_progress",
    indices = [
        Index(value = ["chapterId"]),
        Index(value = ["localComicId"]),
        Index(value = ["serverId", "chapterId"]),
    ],
)
data class ReadingProgressEntity(
    @PrimaryKey val id: String,
    val serverId: String? = null,
    val chapterId: Int? = null,
    val localComicId: Long? = null,
    val seriesId: Int? = null,
    val volumeId: Int? = null,
    val libraryId: Int? = null,
    val pageNum: Int,
    val totalPages: Int,
    val locator: String? = null,
    val updatedAtEpochMs: Long,
    val isDirty: Boolean = false,
    val isCompleted: Boolean = false,
) {
    companion object {
        fun kavitaKey(serverId: String, chapterId: Int): String = "kavita_${serverId}_$chapterId"
        fun localKey(localComicId: Long): String = "local_$localComicId"
    }
}
