package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "volumes",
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
    ],
)
data class VolumeEntity(
    @PrimaryKey val id: Int,
    val seriesId: Int,
    val number: Int,
    val minNumber: Float,
    val maxNumber: Float,
    val name: String,
    val pages: Int,
    val pagesRead: Int,
)
