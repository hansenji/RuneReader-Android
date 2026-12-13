package dev.vikingsen.runereader.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import dev.vikingsen.runereader.core.database.entity.ReadingProgressEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ReadingProgressDao {
    @Upsert
    suspend fun upsert(progress: ReadingProgressEntity)

    @Upsert
    suspend fun upsertAll(progressList: List<ReadingProgressEntity>)

    @Query("SELECT * FROM reading_progress WHERE id = :id")
    suspend fun getById(id: String): ReadingProgressEntity?

    @Query("SELECT * FROM reading_progress WHERE serverId = :serverId AND chapterId = :chapterId LIMIT 1")
    suspend fun getByChapterId(serverId: String, chapterId: Int): ReadingProgressEntity?

    @Query("SELECT * FROM reading_progress WHERE serverId = :serverId AND chapterId = :chapterId LIMIT 1")
    fun observeByChapterId(serverId: String, chapterId: Int): Flow<ReadingProgressEntity?>

    @Query("SELECT * FROM reading_progress WHERE localComicId = :localComicId LIMIT 1")
    suspend fun getByLocalComicId(localComicId: Long): ReadingProgressEntity?

    @Query("SELECT * FROM reading_progress WHERE localComicId = :localComicId LIMIT 1")
    fun observeByLocalComicId(localComicId: Long): Flow<ReadingProgressEntity?>

    @Query("SELECT * FROM reading_progress WHERE isDirty = 1 ORDER BY updatedAtEpochMs ASC")
    suspend fun getDirtyProgress(): List<ReadingProgressEntity>

    @Query("SELECT * FROM reading_progress WHERE isDirty = 1 AND serverId = :serverId ORDER BY updatedAtEpochMs ASC")
    suspend fun getDirtyProgressForServer(serverId: String): List<ReadingProgressEntity>

    @Query("SELECT * FROM reading_progress WHERE isDirty = 1 AND localComicId IS NOT NULL ORDER BY updatedAtEpochMs ASC")
    suspend fun getDirtyLocalProgress(): List<ReadingProgressEntity>

    @Query("UPDATE reading_progress SET isDirty = 0 WHERE id = :id")
    suspend fun markClean(id: String)

    @Query("DELETE FROM reading_progress WHERE serverId = :serverId AND chapterId = :chapterId")
    suspend fun deleteByChapterId(serverId: String, chapterId: Int)

    @Query("DELETE FROM reading_progress WHERE localComicId = :localComicId")
    suspend fun deleteByLocalComicId(localComicId: Long)

    @Query("DELETE FROM reading_progress WHERE serverId = :serverId")
    suspend fun deleteByServerId(serverId: String)

    @Query("DELETE FROM reading_progress WHERE localComicId IS NULL")
    suspend fun deleteAllKavitaProgress()
}
