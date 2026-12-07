package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "libraries")
data class LibraryEntity(
    @PrimaryKey val id: Int,
    val name: String,
    val typeValue: Int,
)
