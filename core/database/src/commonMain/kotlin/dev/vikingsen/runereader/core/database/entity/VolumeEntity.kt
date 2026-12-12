package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID

@Entity(
    tableName = "volumes",
    primaryKeys = ["serverId", "id"],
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
    ],
)
data class VolumeEntity(
    val serverId: String = DEFAULT_LEGACY_SERVER_ID,
    val id: Int,
    val seriesId: Int,
    val number: Int,
    val minNumber: Float,
    val maxNumber: Float,
    val name: String,
    val pages: Int,
    val pagesRead: Int,
)
