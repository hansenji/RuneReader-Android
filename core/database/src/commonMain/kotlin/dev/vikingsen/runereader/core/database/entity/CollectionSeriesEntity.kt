package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "collection_series",
    primaryKeys = ["collectionId", "seriesId"],
    foreignKeys = [
        ForeignKey(
            entity = SeriesEntity::class,
            parentColumns = ["id"],
            childColumns = ["seriesId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["seriesId"]),
        Index(value = ["collectionId", "position"]),
    ],
)
data class CollectionSeriesEntity(
    val collectionId: Int,
    val seriesId: Int,
    val position: Int,
)
