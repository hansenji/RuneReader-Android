package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "collections")
data class CollectionEntity(
    @PrimaryKey val id: Int,
    val title: String,
    val summary: String?,
    val seriesCount: Int,
    val promoted: Boolean,
    val sortIndex: Int,
)
