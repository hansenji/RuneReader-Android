package dev.vikingsen.runereader.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import dev.vikingsen.runereader.core.database.entity.LibraryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface LibraryDao {
    @Upsert
    suspend fun upsertAll(libraries: List<LibraryEntity>)

    @Upsert
    suspend fun upsert(library: LibraryEntity)

    @Query("SELECT * FROM libraries ORDER BY name ASC")
    fun observeAll(): Flow<List<LibraryEntity>>

    @Query("SELECT * FROM libraries ORDER BY name ASC")
    suspend fun getAll(): List<LibraryEntity>

    @Query("SELECT * FROM libraries WHERE id = :id")
    suspend fun getById(id: Int): LibraryEntity?

    @Query("DELETE FROM libraries WHERE id NOT IN (:ids)")
    suspend fun deleteNotIn(ids: List<Int>)

    @Query("DELETE FROM libraries")
    suspend fun deleteAll()
}
