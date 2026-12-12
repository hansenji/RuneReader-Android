package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID

@Entity(
    tableName = "series",
    primaryKeys = ["serverId", "id"],
    indices = [
        Index(value = ["serverId", "libraryId"]),
    ],
)
data class SeriesEntity(
    val serverId: String = DEFAULT_LEGACY_SERVER_ID,
    val id: Int,
    val libraryId: Int,
    val libraryName: String?,
    val name: String,
    val localizedName: String?,
    val sortName: String?,
    val summary: String?,
    val formatValue: Int,
    val pages: Int,
    val pagesRead: Int,
    val minNumber: Float,
    val maxNumber: Float,
    val publicationStatus: Int,
    val genresJson: String,
    val tagsJson: String,
    val writersJson: String,
    val isWantToRead: Boolean,
    val lastModifiedEpochMs: Long,
    val sortIndex: Int,
)
