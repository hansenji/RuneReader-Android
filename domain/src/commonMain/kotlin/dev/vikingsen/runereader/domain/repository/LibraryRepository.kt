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
    fun observeLibraries(serverId: String): Flow<List<Library>>

    suspend fun refreshLibraries(serverId: String): Result<List<Library>>

    fun observePagedSeries(
        serverId: String,
        libraryId: Int? = null,
        query: String = "",
        sortField: SeriesSortField = SeriesSortField.SORT_NAME,
        ascending: Boolean = true,
        readFilter: ReadStatusFilter = ReadStatusFilter.ALL,
    ): Flow<PagingData<Series>>

    fun observeOnDeck(serverId: String? = null): Flow<List<Series>>

    fun observeRecentlyUpdated(serverId: String? = null): Flow<List<Series>>

    fun observeRecentlyAdded(serverId: String? = null): Flow<List<Series>>

    fun observeWantToRead(serverId: String? = null): Flow<List<Series>>

    fun observeCollections(serverId: String? = null): Flow<List<Collection>>

    fun observeReadingLists(serverId: String? = null): Flow<List<ReadingList>>

    suspend fun getOnDeck(serverId: String, libraryId: Int = 0): Result<List<Series>>

    suspend fun getRecentlyUpdated(serverId: String): Result<List<Series>>

    suspend fun getRecentlyAdded(serverId: String, libraryId: Int = 0): Result<List<Series>>

    suspend fun getWantToRead(serverId: String): Result<List<Series>>

    suspend fun setWantToRead(serverId: String, seriesId: Int, wantToRead: Boolean): Result<Unit>

    suspend fun getCollections(serverId: String): Result<List<Collection>>

    fun observeSeriesInCollection(serverId: String, collectionId: Int): Flow<List<Series>>

    suspend fun getSeriesInCollection(serverId: String, collectionId: Int): Result<List<Series>>

    suspend fun getReadingLists(serverId: String): Result<List<ReadingList>>

    fun observeReadingListItems(serverId: String, readingListId: Int): Flow<List<ReadingListItem>>

    suspend fun getReadingListItems(serverId: String, readingListId: Int): Result<List<ReadingListItem>>

    fun observeSeriesDetail(serverId: String, seriesId: Int): Flow<SeriesDetail?>

    suspend fun getSeriesDetail(serverId: String, seriesId: Int): Result<SeriesDetail>

    suspend fun resolveQuickLaunchTarget(serverId: String, seriesId: Int): Result<QuickLaunchTarget?>

    suspend fun markSeriesRead(serverId: String, seriesId: Int, read: Boolean): Result<Unit>

    suspend fun markVolumeRead(serverId: String, seriesId: Int, volumeId: Int, read: Boolean): Result<Unit>

    suspend fun markChapterRead(
        serverId: String,
        seriesId: Int,
        volumeId: Int,
        chapterId: Int,
        read: Boolean,
    ): Result<Unit>

    suspend fun resetProgress(
        serverId: String,
        seriesId: Int,
        volumeId: Int? = null,
        chapterId: Int? = null,
    ): Result<Unit>
}
