package dev.vikingsen.runereader.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import dev.vikingsen.runereader.core.database.entity.VolumeEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface VolumeDao {
    @Upsert
    suspend fun upsertAll(volumes: List<VolumeEntity>)

    @Upsert
    suspend fun upsert(volume: VolumeEntity)

    @Query("SELECT * FROM volumes WHERE serverId = :serverId AND seriesId = :seriesId ORDER BY number ASC, minNumber ASC")
    fun observeBySeriesId(serverId: String, seriesId: Int): Flow<List<VolumeEntity>>

    @Query("SELECT * FROM volumes WHERE serverId = :serverId AND seriesId = :seriesId ORDER BY number ASC, minNumber ASC")
    suspend fun getBySeriesId(serverId: String, seriesId: Int): List<VolumeEntity>

    @Query("SELECT * FROM volumes WHERE serverId = :serverId AND id = :volumeId")
    suspend fun getById(serverId: String, volumeId: Int): VolumeEntity?

    @Query("DELETE FROM volumes WHERE serverId = :serverId AND seriesId = :seriesId")
    suspend fun deleteBySeriesId(serverId: String, seriesId: Int)

    @Query("DELETE FROM volumes WHERE serverId = :serverId")
    suspend fun deleteByServerId(serverId: String)

    @Query("DELETE FROM volumes")
    suspend fun deleteAll()
}
