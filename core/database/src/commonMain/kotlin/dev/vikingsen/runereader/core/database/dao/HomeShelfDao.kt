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
        INNER JOIN home_shelf_series ON series.id = home_shelf_series.seriesId
        WHERE home_shelf_series.shelfType = :shelfType
        ORDER BY home_shelf_series.position ASC
        """,
    )
    fun observeShelfSeries(shelfType: String): Flow<List<SeriesEntity>>

    @Upsert
    suspend fun upsertShelfEntries(entries: List<HomeShelfSeriesEntity>)

    @Upsert
    suspend fun upsertShelfEntry(entry: HomeShelfSeriesEntity)

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM home_shelf_series WHERE shelfType = :shelfType")
    suspend fun nextShelfPosition(shelfType: String): Int

    @Query("DELETE FROM home_shelf_series WHERE shelfType = :shelfType")
    suspend fun deleteShelf(shelfType: String)

    @Query("DELETE FROM home_shelf_series WHERE shelfType = :shelfType AND seriesId = :seriesId")
    suspend fun deleteShelfEntry(shelfType: String, seriesId: Int)

    @Query("DELETE FROM home_shelf_series")
    suspend fun deleteAllShelves()

    @Transaction
    suspend fun replaceShelf(shelfType: String, entries: List<HomeShelfSeriesEntity>) {
        deleteShelf(shelfType)
        if (entries.isNotEmpty()) {
            upsertShelfEntries(entries)
        }
    }

    @Query("SELECT * FROM collections ORDER BY sortIndex ASC, id ASC")
    fun observeCollections(): Flow<List<CollectionEntity>>

    @Upsert
    suspend fun upsertCollections(collections: List<CollectionEntity>)

    @Query("DELETE FROM collections")
    suspend fun deleteAllCollections()

    @Transaction
    suspend fun replaceCollections(collections: List<CollectionEntity>) {
        deleteAllCollections()
        if (collections.isNotEmpty()) {
            upsertCollections(collections)
        }
    }

    @Query("SELECT * FROM reading_lists ORDER BY sortIndex ASC, id ASC")
    fun observeReadingLists(): Flow<List<ReadingListEntity>>

    @Upsert
    suspend fun upsertReadingLists(readingLists: List<ReadingListEntity>)

    @Query("DELETE FROM reading_lists")
    suspend fun deleteAllReadingLists()

    @Transaction
    suspend fun replaceReadingLists(readingLists: List<ReadingListEntity>) {
        deleteAllReadingLists()
        if (readingLists.isNotEmpty()) {
            upsertReadingLists(readingLists)
        }
    }

    @Query(
        """
        SELECT series.* FROM series
        INNER JOIN collection_series ON series.id = collection_series.seriesId
        WHERE collection_series.collectionId = :collectionId
        ORDER BY collection_series.position ASC
        """,
    )
    fun observeCollectionSeries(collectionId: Int): Flow<List<SeriesEntity>>

    @Upsert
    suspend fun upsertCollectionSeries(entries: List<CollectionSeriesEntity>)

    @Query("DELETE FROM collection_series WHERE collectionId = :collectionId")
    suspend fun deleteCollectionSeries(collectionId: Int)

    @Query("DELETE FROM collection_series")
    suspend fun deleteAllCollectionSeries()

    @Transaction
    suspend fun replaceCollectionSeries(collectionId: Int, entries: List<CollectionSeriesEntity>) {
        deleteCollectionSeries(collectionId)
        if (entries.isNotEmpty()) {
            upsertCollectionSeries(entries)
        }
    }

    @Query("SELECT * FROM reading_list_items WHERE readingListId = :readingListId ORDER BY sortOrder ASC, id ASC")
    fun observeReadingListItems(readingListId: Int): Flow<List<ReadingListItemEntity>>

    @Upsert
    suspend fun upsertReadingListItems(items: List<ReadingListItemEntity>)

    @Query("DELETE FROM reading_list_items WHERE readingListId = :readingListId")
    suspend fun deleteReadingListItems(readingListId: Int)

    @Query("DELETE FROM reading_list_items")
    suspend fun deleteAllReadingListItems()

    @Transaction
    suspend fun replaceReadingListItems(readingListId: Int, items: List<ReadingListItemEntity>) {
        deleteReadingListItems(readingListId)
        if (items.isNotEmpty()) {
            upsertReadingListItems(items)
        }
    }
}
