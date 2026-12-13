package dev.vikingsen.runereader.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import dev.vikingsen.runereader.core.database.entity.LocalComicEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface LocalComicDao {
    @Query("SELECT * FROM local_comics ORDER BY lastOpenedAtEpochMs DESC")
    fun observeAll(): Flow<List<LocalComicEntity>>

    @Query("SELECT * FROM local_comics ORDER BY lastOpenedAtEpochMs DESC")
    suspend fun getAll(): List<LocalComicEntity>

    @Query("SELECT * FROM local_comics WHERE id = :id")
    suspend fun getById(id: Long): LocalComicEntity?

    @Query("SELECT * FROM local_comics WHERE uri = :uri LIMIT 1")
    suspend fun getByUri(uri: String): LocalComicEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(comic: LocalComicEntity): Long

    @Update
    suspend fun update(comic: LocalComicEntity)

    @Query("UPDATE local_comics SET lastOpenedAtEpochMs = :lastOpenedAtEpochMs WHERE id = :id")
    suspend fun updateLastOpened(id: Long, lastOpenedAtEpochMs: Long)

    @Query("UPDATE local_comics SET kosyncHash = :kosyncHash WHERE id = :id")
    suspend fun updateKosyncHash(id: Long, kosyncHash: String)

    @Query("DELETE FROM local_comics WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Transaction
    suspend fun upsertPreservingId(comic: LocalComicEntity): Long {
        val existing = getByUri(comic.uri)
        return if (existing != null) {
            update(
                comic.copy(
                    id = existing.id,
                    createdAtEpochMs = if (existing.createdAtEpochMs > 0L) {
                        existing.createdAtEpochMs
                    } else {
                        comic.createdAtEpochMs
                    },
                    kosyncHash = comic.kosyncHash ?: existing.kosyncHash,
                    sourceOpdsCatalogId = comic.sourceOpdsCatalogId ?: existing.sourceOpdsCatalogId,
                ),
            )
            existing.id
        } else {
            insert(comic.copy(id = 0L))
        }
    }
}
