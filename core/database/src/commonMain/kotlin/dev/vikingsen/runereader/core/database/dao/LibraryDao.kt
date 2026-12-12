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

    @Query("SELECT * FROM libraries WHERE serverId = :serverId ORDER BY name ASC")
    fun observeAll(serverId: String): Flow<List<LibraryEntity>>

    @Query("SELECT * FROM libraries WHERE serverId = :serverId ORDER BY name ASC")
    suspend fun getAll(serverId: String): List<LibraryEntity>

    @Query("SELECT * FROM libraries WHERE serverId = :serverId AND id = :id")
    suspend fun getById(serverId: String, id: Int): LibraryEntity?

    @Query("DELETE FROM libraries WHERE serverId = :serverId AND id NOT IN (:ids)")
    suspend fun deleteNotIn(serverId: String, ids: List<Int>)

    @Query("DELETE FROM libraries WHERE serverId = :serverId")
    suspend fun deleteByServerId(serverId: String)

    @Query("DELETE FROM libraries")
    suspend fun deleteAll()
}
