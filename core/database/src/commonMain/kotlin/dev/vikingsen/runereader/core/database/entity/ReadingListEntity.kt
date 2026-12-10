package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "reading_lists")
data class ReadingListEntity(
    @PrimaryKey val id: Int,
    val title: String,
    val summary: String?,
    val itemCount: Int,
    val promoted: Boolean,
    val sortIndex: Int,
)
