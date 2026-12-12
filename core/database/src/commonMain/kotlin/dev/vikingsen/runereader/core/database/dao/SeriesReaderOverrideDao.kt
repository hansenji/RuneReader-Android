package dev.vikingsen.runereader.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import dev.vikingsen.runereader.core.database.entity.SeriesReaderOverrideEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SeriesReaderOverrideDao {
    @Upsert
    suspend fun upsert(override: SeriesReaderOverrideEntity)

    @Query("SELECT * FROM series_reader_override WHERE serverId = :serverId AND seriesId = :seriesId LIMIT 1")
    suspend fun getBySeriesId(serverId: String, seriesId: Int): SeriesReaderOverrideEntity?

    @Query("SELECT * FROM series_reader_override WHERE serverId = :serverId AND seriesId = :seriesId LIMIT 1")
    fun observeBySeriesId(serverId: String, seriesId: Int): Flow<SeriesReaderOverrideEntity?>

    @Query("SELECT * FROM series_reader_override WHERE localComicId = :localComicId LIMIT 1")
    suspend fun getByLocalComicId(localComicId: Long): SeriesReaderOverrideEntity?

    @Query("SELECT * FROM series_reader_override WHERE localComicId = :localComicId LIMIT 1")
    fun observeByLocalComicId(localComicId: Long): Flow<SeriesReaderOverrideEntity?>

    @Query("DELETE FROM series_reader_override WHERE serverId = :serverId AND seriesId = :seriesId")
    suspend fun deleteBySeriesId(serverId: String, seriesId: Int)

    @Query("DELETE FROM series_reader_override WHERE localComicId = :localComicId")
    suspend fun deleteByLocalComicId(localComicId: Long)

    @Query("DELETE FROM series_reader_override WHERE serverId = :serverId")
    suspend fun deleteByServerId(serverId: String)

    @Query("DELETE FROM series_reader_override WHERE localComicId IS NULL")
    suspend fun deleteAllKavitaOverrides()
}
