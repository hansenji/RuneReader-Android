package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "home_shelf_series",
    primaryKeys = ["shelfType", "seriesId"],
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
        Index(value = ["shelfType", "position"]),
    ],
)
data class HomeShelfSeriesEntity(
    val shelfType: String,
    val seriesId: Int,
    val position: Int,
) {
    companion object {
        const val SHELF_ON_DECK = "ON_DECK"
        const val SHELF_RECENTLY_UPDATED = "RECENTLY_UPDATED"
        const val SHELF_RECENTLY_ADDED = "RECENTLY_ADDED"
        const val SHELF_WANT_TO_READ = "WANT_TO_READ"
    }
}
