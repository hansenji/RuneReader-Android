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

    @Query("SELECT * FROM chapters WHERE seriesId = :seriesId ORDER BY minNumber ASC, id ASC")
    fun observeBySeriesId(seriesId: Int): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapters WHERE seriesId = :seriesId ORDER BY minNumber ASC, id ASC")
    suspend fun getBySeriesId(seriesId: Int): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE volumeId = :volumeId ORDER BY minNumber ASC, id ASC")
    fun observeByVolumeId(volumeId: Int): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapters WHERE volumeId = :volumeId ORDER BY minNumber ASC, id ASC")
    suspend fun getByVolumeId(volumeId: Int): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE id = :chapterId")
    suspend fun getById(chapterId: Int): ChapterEntity?

    @Query("UPDATE chapters SET pagesRead = :pagesRead, lastReadingProgressUtcEpochMs = :updatedAtEpochMs WHERE id = :chapterId")
    suspend fun updatePagesRead(chapterId: Int, pagesRead: Int, updatedAtEpochMs: Long)

    @Query("DELETE FROM chapters WHERE seriesId = :seriesId")
    suspend fun deleteBySeriesId(seriesId: Int)

    @Query("DELETE FROM chapters")
    suspend fun deleteAll()
}
