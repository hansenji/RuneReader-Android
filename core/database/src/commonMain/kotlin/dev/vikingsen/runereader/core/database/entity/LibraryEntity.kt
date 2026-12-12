package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID

@Entity(
    tableName = "libraries",
    primaryKeys = ["serverId", "id"],
)
data class LibraryEntity(
    val serverId: String = DEFAULT_LEGACY_SERVER_ID,
    val id: Int,
    val name: String,
    val typeValue: Int,
)
