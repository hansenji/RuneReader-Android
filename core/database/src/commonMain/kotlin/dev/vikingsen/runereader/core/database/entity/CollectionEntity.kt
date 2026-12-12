package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID

@Entity(
    tableName = "collections",
    primaryKeys = ["serverId", "id"],
)
data class CollectionEntity(
    val serverId: String = DEFAULT_LEGACY_SERVER_ID,
    val id: Int,
    val title: String,
    val summary: String?,
    val seriesCount: Int,
    val promoted: Boolean,
    val sortIndex: Int,
)
