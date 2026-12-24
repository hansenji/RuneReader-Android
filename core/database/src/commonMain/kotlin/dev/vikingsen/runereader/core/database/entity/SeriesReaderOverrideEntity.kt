package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "series_reader_override",
    indices = [
        Index(value = ["seriesId"]),
        Index(value = ["localComicId"]),
        Index(value = ["serverId", "seriesId"]),
    ],
)
data class SeriesReaderOverrideEntity(
    @PrimaryKey val id: String,
    val serverId: String? = null,
    val seriesId: Int? = null,
    val localComicId: Long? = null,
    val readerModeValue: String? = null,
    val fitModeValue: String? = null,
    val doublePageModeValue: String? = null,
    val coverOffsetEnabled: Boolean? = null,
    val guidedViewModeValue: String? = null,
    val updatedAtEpochMs: Long,
) {
    companion object {
        fun kavitaKey(serverId: String, seriesId: Int): String = "kavita_${serverId}_series_$seriesId"
        fun localKey(localComicId: Long): String = "local_$localComicId"
    }
}
