package dev.vikingsen.runereader.domain.repository

import androidx.paging.PagingData
import dev.vikingsen.runereader.core.model.Collection
import dev.vikingsen.runereader.core.model.Library
import dev.vikingsen.runereader.core.model.ReadStatusFilter
import dev.vikingsen.runereader.core.model.ReadingList
import dev.vikingsen.runereader.core.model.ReadingListItem
import dev.vikingsen.runereader.core.model.Series
import dev.vikingsen.runereader.core.model.SeriesSortField
import dev.vikingsen.runereader.domain.model.QuickLaunchTarget
import dev.vikingsen.runereader.domain.model.SeriesDetail
import kotlinx.coroutines.flow.Flow

interface LibraryRepository {
    fun observeLibraries(): Flow<List<Library>>

    suspend fun refreshLibraries(): Result<List<Library>>

    fun observePagedSeries(
        libraryId: Int? = null,
        query: String = "",
        sortField: SeriesSortField = SeriesSortField.SORT_NAME,
        ascending: Boolean = true,
        readFilter: ReadStatusFilter = ReadStatusFilter.ALL,
    ): Flow<PagingData<Series>>

    suspend fun getOnDeck(libraryId: Int = 0): Result<List<Series>>

    suspend fun getRecentlyUpdated(): Result<List<Series>>

    suspend fun getRecentlyAdded(libraryId: Int = 0): Result<List<Series>>

    suspend fun getWantToRead(): Result<List<Series>>

    suspend fun setWantToRead(seriesId: Int, wantToRead: Boolean): Result<Unit>

    suspend fun getCollections(): Result<List<Collection>>

    suspend fun getSeriesInCollection(collectionId: Int): Result<List<Series>>

    suspend fun getReadingLists(): Result<List<ReadingList>>

    suspend fun getReadingListItems(readingListId: Int): Result<List<ReadingListItem>>

    suspend fun getSeriesDetail(seriesId: Int): Result<SeriesDetail>

    suspend fun resolveQuickLaunchTarget(seriesId: Int): Result<QuickLaunchTarget?>

    suspend fun markSeriesRead(seriesId: Int, read: Boolean): Result<Unit>

    suspend fun markVolumeRead(seriesId: Int, volumeId: Int, read: Boolean): Result<Unit>

    suspend fun markChapterRead(
        seriesId: Int,
        volumeId: Int,
        chapterId: Int,
        read: Boolean,
    ): Result<Unit>

    suspend fun resetProgress(
        seriesId: Int,
        volumeId: Int? = null,
        chapterId: Int? = null,
    ): Result<Unit>
}
