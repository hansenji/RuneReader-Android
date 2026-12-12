package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID

@Entity(
    tableName = "home_shelf_series",
    primaryKeys = ["serverId", "shelfType", "seriesId"],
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
        Index(value = ["serverId", "shelfType", "position"]),
    ],
)
data class HomeShelfSeriesEntity(
    val serverId: String = DEFAULT_LEGACY_SERVER_ID,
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
