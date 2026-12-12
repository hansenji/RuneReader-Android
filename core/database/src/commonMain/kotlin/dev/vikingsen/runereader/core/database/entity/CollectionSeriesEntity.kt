package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID

@Entity(
    tableName = "collection_series",
    primaryKeys = ["serverId", "collectionId", "seriesId"],
    foreignKeys = [
        ForeignKey(
            entity = SeriesEntity::class,
            parentColumns = ["serverId", "id"],
            childColumns = ["serverId", "seriesId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["serverId", "seriesId"]),
        Index(value = ["serverId", "collectionId", "position"]),
    ],
)
data class CollectionSeriesEntity(
    val serverId: String = DEFAULT_LEGACY_SERVER_ID,
    val collectionId: Int,
    val seriesId: Int,
    val position: Int,
)
