package dev.vikingsen.runereader.core.database.dao

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import dev.vikingsen.runereader.core.database.entity.SeriesEntity
import dev.vikingsen.runereader.core.model.ReadStatusFilter
import dev.vikingsen.runereader.core.model.SeriesSortField
import kotlinx.coroutines.flow.Flow

@Dao
interface SeriesDao {
    @Upsert
    suspend fun upsertAll(series: List<SeriesEntity>)

    @Upsert
    suspend fun upsert(series: SeriesEntity)

    @Query("SELECT * FROM series WHERE serverId = :serverId AND id = :seriesId")
    suspend fun getById(serverId: String, seriesId: Int): SeriesEntity?

    @Query("SELECT * FROM series WHERE serverId = :serverId AND id = :seriesId")
    fun observeById(serverId: String, seriesId: Int): Flow<SeriesEntity?>

    @Query(
        """
        SELECT * FROM series
        WHERE serverId = :serverId
          AND (:libraryId IS NULL OR libraryId = :libraryId)
          AND (
            :query = ''
            OR name LIKE '%' || :query || '%'
            OR COALESCE(localizedName, '') LIKE '%' || :query || '%'
            OR COALESCE(sortName, '') LIKE '%' || :query || '%'
          )
          AND (
            :readFilter = 'ALL'
            OR (:readFilter = 'UNREAD' AND pagesRead <= 0)
            OR (:readFilter = 'IN_PROGRESS' AND pagesRead > 0 AND pagesRead < pages)
            OR (:readFilter = 'COMPLETED' AND pages > 0 AND pagesRead >= pages)
          )
        ORDER BY
          CASE WHEN :sortField = 'SORT_NAME' AND :ascending = 1 THEN LOWER(COALESCE(NULLIF(sortName, ''), name)) END ASC,
          CASE WHEN :sortField = 'SORT_NAME' AND :ascending = 0 THEN LOWER(COALESCE(NULLIF(sortName, ''), name)) END DESC,
          CASE WHEN :sortField IN ('CREATED_DATE', 'LAST_MODIFIED_DATE', 'LAST_CHAPTER_ADDED') AND :ascending = 1 THEN lastModifiedEpochMs END ASC,
          CASE WHEN :sortField IN ('CREATED_DATE', 'LAST_MODIFIED_DATE', 'LAST_CHAPTER_ADDED') AND :ascending = 0 THEN lastModifiedEpochMs END DESC,
          CASE WHEN :sortField = 'TIME_TO_READ' AND :ascending = 1 THEN (pages - pagesRead) END ASC,
          CASE WHEN :sortField = 'TIME_TO_READ' AND :ascending = 0 THEN (pages - pagesRead) END DESC,
          CASE WHEN :sortField = 'RELEASE_YEAR' AND :ascending = 1 THEN minNumber END ASC,
          CASE WHEN :sortField = 'RELEASE_YEAR' AND :ascending = 0 THEN minNumber END DESC,
          CASE WHEN :sortField = 'READ_PROGRESS' AND :ascending = 1 THEN CASE WHEN pages > 0 THEN CAST(pagesRead AS REAL) / pages ELSE 0.0 END END ASC,
          CASE WHEN :sortField = 'READ_PROGRESS' AND :ascending = 0 THEN CASE WHEN pages > 0 THEN CAST(pagesRead AS REAL) / pages ELSE 0.0 END END DESC,
          sortIndex ASC,
          id ASC
        """,
    )
    fun pagingSource(
        serverId: String,
        libraryId: Int? = null,
        query: String = "",
        sortField: SeriesSortField = SeriesSortField.SORT_NAME,
        ascending: Boolean = true,
        readFilter: ReadStatusFilter = ReadStatusFilter.ALL,
    ): PagingSource<Int, SeriesEntity>

    @Query("UPDATE series SET isWantToRead = :wantToRead WHERE serverId = :serverId AND id = :seriesId")
    suspend fun updateWantToRead(serverId: String, seriesId: Int, wantToRead: Boolean)

    @Query("UPDATE series SET pagesRead = :pagesRead WHERE serverId = :serverId AND id = :seriesId")
    suspend fun updatePagesRead(serverId: String, seriesId: Int, pagesRead: Int)

    @Query("DELETE FROM series WHERE serverId = :serverId AND libraryId = :libraryId")
    suspend fun deleteByLibraryId(serverId: String, libraryId: Int)

    @Query("DELETE FROM series WHERE serverId = :serverId")
    suspend fun deleteByServerId(serverId: String)

    @Query("DELETE FROM series")
    suspend fun deleteAll()
}
