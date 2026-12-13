package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "local_comics",
    indices = [
        Index(value = ["uri"], unique = true),
    ],
)
data class LocalComicEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val uri: String,
    val title: String,
    val pageCount: Int,
    val coverCachePath: String? = null,
    val lastOpenedAtEpochMs: Long,
    val createdAtEpochMs: Long,
    val kosyncHash: String? = null,
    val sourceOpdsCatalogId: String? = null,
)
