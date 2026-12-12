package dev.vikingsen.runereader.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import dev.vikingsen.runereader.core.database.entity.ChapterEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ChapterDao {
    @Upsert
    suspend fun upsertAll(chapters: List<ChapterEntity>)

    @Upsert
    suspend fun upsert(chapter: ChapterEntity)

    @Query("SELECT * FROM chapters WHERE serverId = :serverId AND seriesId = :seriesId ORDER BY minNumber ASC, id ASC")
    fun observeBySeriesId(serverId: String, seriesId: Int): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapters WHERE serverId = :serverId AND seriesId = :seriesId ORDER BY minNumber ASC, id ASC")
    suspend fun getBySeriesId(serverId: String, seriesId: Int): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE serverId = :serverId AND volumeId = :volumeId ORDER BY minNumber ASC, id ASC")
    fun observeByVolumeId(serverId: String, volumeId: Int): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapters WHERE serverId = :serverId AND volumeId = :volumeId ORDER BY minNumber ASC, id ASC")
    suspend fun getByVolumeId(serverId: String, volumeId: Int): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE serverId = :serverId AND id = :chapterId")
    suspend fun getById(serverId: String, chapterId: Int): ChapterEntity?

    @Query("UPDATE chapters SET pagesRead = :pagesRead, lastReadingProgressUtcEpochMs = :updatedAtEpochMs WHERE serverId = :serverId AND id = :chapterId")
    suspend fun updatePagesRead(serverId: String, chapterId: Int, pagesRead: Int, updatedAtEpochMs: Long)

    @Query("DELETE FROM chapters WHERE serverId = :serverId AND seriesId = :seriesId")
    suspend fun deleteBySeriesId(serverId: String, seriesId: Int)

    @Query("DELETE FROM chapters WHERE serverId = :serverId")
    suspend fun deleteByServerId(serverId: String)

    @Query("DELETE FROM chapters")
    suspend fun deleteAll()
}
