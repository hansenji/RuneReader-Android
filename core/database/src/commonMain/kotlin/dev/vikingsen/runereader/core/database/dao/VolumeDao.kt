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

    @Query("SELECT * FROM volumes WHERE seriesId = :seriesId ORDER BY number ASC, minNumber ASC")
    fun observeBySeriesId(seriesId: Int): Flow<List<VolumeEntity>>

    @Query("SELECT * FROM volumes WHERE seriesId = :seriesId ORDER BY number ASC, minNumber ASC")
    suspend fun getBySeriesId(seriesId: Int): List<VolumeEntity>

    @Query("SELECT * FROM volumes WHERE id = :volumeId")
    suspend fun getById(volumeId: Int): VolumeEntity?

    @Query("DELETE FROM volumes WHERE seriesId = :seriesId")
    suspend fun deleteBySeriesId(seriesId: Int)

    @Query("DELETE FROM volumes")
    suspend fun deleteAll()
}
