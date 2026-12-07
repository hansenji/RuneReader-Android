package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "series",
    indices = [
        Index(value = ["libraryId"]),
    ],
)
data class SeriesEntity(
    @PrimaryKey val id: Int,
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
