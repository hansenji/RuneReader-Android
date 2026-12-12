package dev.vikingsen.runereader.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import dev.vikingsen.runereader.core.database.entity.CollectionEntity
import dev.vikingsen.runereader.core.database.entity.CollectionSeriesEntity
import dev.vikingsen.runereader.core.database.entity.HomeShelfSeriesEntity
import dev.vikingsen.runereader.core.database.entity.ReadingListEntity
import dev.vikingsen.runereader.core.database.entity.ReadingListItemEntity
import dev.vikingsen.runereader.core.database.entity.SeriesEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface HomeShelfDao {
    @Query(
        """
        SELECT series.* FROM series
        INNER JOIN home_shelf_series
          ON series.serverId = home_shelf_series.serverId AND series.id = home_shelf_series.seriesId
        WHERE home_shelf_series.shelfType = :shelfType
          AND (:serverId IS NULL OR home_shelf_series.serverId = :serverId)
        ORDER BY home_shelf_series.position ASC, series.lastModifiedEpochMs DESC, series.serverId ASC, series.id ASC
        """,
    )
    fun observeShelfSeries(shelfType: String, serverId: String? = null): Flow<List<SeriesEntity>>

    @Upsert
    suspend fun upsertShelfEntries(entries: List<HomeShelfSeriesEntity>)

    @Upsert
    suspend fun upsertShelfEntry(entry: HomeShelfSeriesEntity)

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM home_shelf_series WHERE serverId = :serverId AND shelfType = :shelfType")
    suspend fun nextShelfPosition(serverId: String, shelfType: String): Int

    @Query("DELETE FROM home_shelf_series WHERE serverId = :serverId AND shelfType = :shelfType")
    suspend fun deleteShelf(serverId: String, shelfType: String)

    @Query("DELETE FROM home_shelf_series WHERE serverId = :serverId AND shelfType = :shelfType AND seriesId = :seriesId")
    suspend fun deleteShelfEntry(serverId: String, shelfType: String, seriesId: Int)

    @Query("DELETE FROM home_shelf_series WHERE serverId = :serverId")
    suspend fun deleteShelvesByServerId(serverId: String)

    @Query("DELETE FROM home_shelf_series")
    suspend fun deleteAllShelves()

    @Transaction
    suspend fun replaceShelf(serverId: String, shelfType: String, entries: List<HomeShelfSeriesEntity>) {
        deleteShelf(serverId, shelfType)
        if (entries.isNotEmpty()) {
            upsertShelfEntries(entries)
        }
    }

    @Query(
        """
        SELECT * FROM collections
        WHERE (:serverId IS NULL OR serverId = :serverId)
        ORDER BY sortIndex ASC, serverId ASC, id ASC
        """,
    )
    fun observeCollections(serverId: String? = null): Flow<List<CollectionEntity>>

    @Upsert
    suspend fun upsertCollections(collections: List<CollectionEntity>)

    @Query("DELETE FROM collections WHERE serverId = :serverId")
    suspend fun deleteCollectionsByServerId(serverId: String)

    @Query("DELETE FROM collections")
    suspend fun deleteAllCollections()

    @Transaction
    suspend fun replaceCollections(serverId: String, collections: List<CollectionEntity>) {
        deleteCollectionsByServerId(serverId)
        if (collections.isNotEmpty()) {
            upsertCollections(collections)
        }
    }

    @Query(
        """
        SELECT * FROM reading_lists
        WHERE (:serverId IS NULL OR serverId = :serverId)
        ORDER BY sortIndex ASC, serverId ASC, id ASC
        """,
    )
    fun observeReadingLists(serverId: String? = null): Flow<List<ReadingListEntity>>

    @Upsert
    suspend fun upsertReadingLists(readingLists: List<ReadingListEntity>)

    @Query("DELETE FROM reading_lists WHERE serverId = :serverId")
    suspend fun deleteReadingListsByServerId(serverId: String)

    @Query("DELETE FROM reading_lists")
    suspend fun deleteAllReadingLists()

    @Transaction
    suspend fun replaceReadingLists(serverId: String, readingLists: List<ReadingListEntity>) {
        deleteReadingListsByServerId(serverId)
        if (readingLists.isNotEmpty()) {
            upsertReadingLists(readingLists)
        }
    }

    @Query(
        """
        SELECT series.* FROM series
        INNER JOIN collection_series
          ON series.serverId = collection_series.serverId AND series.id = collection_series.seriesId
        WHERE collection_series.serverId = :serverId AND collection_series.collectionId = :collectionId
        ORDER BY collection_series.position ASC
        """,
    )
    fun observeCollectionSeries(serverId: String, collectionId: Int): Flow<List<SeriesEntity>>

    @Upsert
    suspend fun upsertCollectionSeries(entries: List<CollectionSeriesEntity>)

    @Query("DELETE FROM collection_series WHERE serverId = :serverId AND collectionId = :collectionId")
    suspend fun deleteCollectionSeries(serverId: String, collectionId: Int)

    @Query("DELETE FROM collection_series WHERE serverId = :serverId")
    suspend fun deleteCollectionSeriesByServerId(serverId: String)

    @Query("DELETE FROM collection_series")
    suspend fun deleteAllCollectionSeries()

    @Transaction
    suspend fun replaceCollectionSeries(serverId: String, collectionId: Int, entries: List<CollectionSeriesEntity>) {
        deleteCollectionSeries(serverId, collectionId)
        if (entries.isNotEmpty()) {
            upsertCollectionSeries(entries)
        }
    }

    @Query("SELECT * FROM reading_list_items WHERE serverId = :serverId AND readingListId = :readingListId ORDER BY sortOrder ASC, id ASC")
    fun observeReadingListItems(serverId: String, readingListId: Int): Flow<List<ReadingListItemEntity>>

    @Upsert
    suspend fun upsertReadingListItems(items: List<ReadingListItemEntity>)

    @Query("DELETE FROM reading_list_items WHERE serverId = :serverId AND readingListId = :readingListId")
    suspend fun deleteReadingListItems(serverId: String, readingListId: Int)

    @Query("DELETE FROM reading_list_items WHERE serverId = :serverId")
    suspend fun deleteReadingListItemsByServerId(serverId: String)

    @Query("DELETE FROM reading_list_items")
    suspend fun deleteAllReadingListItems()

    @Transaction
    suspend fun replaceReadingListItems(serverId: String, readingListId: Int, items: List<ReadingListItemEntity>) {
        deleteReadingListItems(serverId, readingListId)
        if (items.isNotEmpty()) {
            upsertReadingListItems(items)
        }
    }
}
