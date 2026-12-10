package dev.vikingsen.runereader.data.repository

import androidx.paging.ExperimentalPagingApi
import androidx.paging.LoadType
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingState
import androidx.paging.RemoteMediator
import androidx.paging.map
import dev.vikingsen.runereader.core.database.dao.ChapterDao
import dev.vikingsen.runereader.core.database.dao.HomeShelfDao
import dev.vikingsen.runereader.core.database.dao.LibraryDao
import dev.vikingsen.runereader.core.database.dao.OfflineCacheDao
import dev.vikingsen.runereader.core.database.dao.SeriesDao
import dev.vikingsen.runereader.core.database.dao.VolumeDao
import dev.vikingsen.runereader.core.database.entity.ChapterDownloadEntity
import dev.vikingsen.runereader.core.database.entity.CollectionSeriesEntity
import dev.vikingsen.runereader.core.database.entity.HomeShelfSeriesEntity
import dev.vikingsen.runereader.core.database.entity.SeriesEntity
import dev.vikingsen.runereader.core.model.Collection
import dev.vikingsen.runereader.core.model.Library
import dev.vikingsen.runereader.core.model.ReadStatusFilter
import dev.vikingsen.runereader.core.model.ReadingList
import dev.vikingsen.runereader.core.model.ReadingListItem
import dev.vikingsen.runereader.core.model.Series
import dev.vikingsen.runereader.core.model.SeriesSortField
import dev.vikingsen.runereader.core.network.KavitaRemoteDataSource
import dev.vikingsen.runereader.core.network.dto.FilterStatementDto
import dev.vikingsen.runereader.core.network.dto.FilterV2Dto
import dev.vikingsen.runereader.core.network.dto.KavitaFilterConstants
import dev.vikingsen.runereader.core.network.dto.MarkMultipleDto
import dev.vikingsen.runereader.core.network.dto.ProgressDto
import dev.vikingsen.runereader.core.network.dto.SeriesDto
import dev.vikingsen.runereader.core.network.dto.SortOptionsDto
import dev.vikingsen.runereader.data.mapper.aggregateDownloadStatus
import dev.vikingsen.runereader.data.mapper.parseKavitaIsoEpochMs
import dev.vikingsen.runereader.data.mapper.toDomain
import dev.vikingsen.runereader.data.mapper.toDownloadStatus
import dev.vikingsen.runereader.data.mapper.toEntity
import dev.vikingsen.runereader.domain.model.QuickLaunchTarget
import dev.vikingsen.runereader.domain.model.SeriesDetail
import dev.vikingsen.runereader.domain.repository.LibraryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlin.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

class LibraryRepositoryImpl(
    private val remoteDataSource: KavitaRemoteDataSource,
    private val libraryDao: LibraryDao,
    private val seriesDao: SeriesDao,
    private val volumeDao: VolumeDao,
    private val chapterDao: ChapterDao,
    private val offlineCacheDao: OfflineCacheDao,
    private val homeShelfDao: HomeShelfDao,
    private val json: Json,
) : LibraryRepository {

    override fun observeLibraries(): Flow<List<Library>> =
        libraryDao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun refreshLibraries(): Result<List<Library>> = runCatchingCancellable {
        val dtos = remoteDataSource.getLibraries()
        val entities = dtos.map { it.toEntity() }
        libraryDao.upsertAll(entities)
        val ids = entities.map { it.id }
        if (ids.isEmpty()) {
            libraryDao.deleteAll()
        } else {
            libraryDao.deleteNotIn(ids)
        }
        entities.map { it.toDomain() }
    }

    @OptIn(ExperimentalPagingApi::class)
    override fun observePagedSeries(
        libraryId: Int?,
        query: String,
        sortField: SeriesSortField,
        ascending: Boolean,
        readFilter: ReadStatusFilter,
    ): Flow<PagingData<Series>> {
        return Pager(
            config = PagingConfig(
                pageSize = PAGE_SIZE,
                enablePlaceholders = false,
            ),
            remoteMediator = SeriesRemoteMediator(
                libraryId = libraryId,
                query = query,
                sortField = sortField,
                ascending = ascending,
                readFilter = readFilter,
            ),
            pagingSourceFactory = {
                seriesDao.pagingSource(
                    libraryId = libraryId,
                    query = query,
                    sortField = sortField,
                    ascending = ascending,
                    readFilter = readFilter,
                )
            },
        ).flow.map { pagingData ->
            pagingData.map { entity -> entity.toDomain(json = json) }
        }
    }

    override fun observeOnDeck(): Flow<List<Series>> =
        observeSeriesShelf(HomeShelfSeriesEntity.SHELF_ON_DECK)

    override fun observeRecentlyUpdated(): Flow<List<Series>> =
        observeSeriesShelf(HomeShelfSeriesEntity.SHELF_RECENTLY_UPDATED)

    override fun observeRecentlyAdded(): Flow<List<Series>> =
        observeSeriesShelf(HomeShelfSeriesEntity.SHELF_RECENTLY_ADDED)

    override fun observeWantToRead(): Flow<List<Series>> =
        observeSeriesShelf(HomeShelfSeriesEntity.SHELF_WANT_TO_READ)

    override fun observeCollections(): Flow<List<Collection>> =
        homeShelfDao.observeCollections().map { list -> list.map { it.toDomain() } }

    override fun observeReadingLists(): Flow<List<ReadingList>> =
        homeShelfDao.observeReadingLists().map { list -> list.map { it.toDomain() } }

    override suspend fun getOnDeck(libraryId: Int): Result<List<Series>> = runCatchingCancellable {
        val dtos = remoteDataSource.getOnDeck(libraryId = libraryId, pageNumber = 1, pageSize = 20)
        val series = cacheSeriesList(dtos)
        replaceSeriesShelf(HomeShelfSeriesEntity.SHELF_ON_DECK, series.map { it.id })
        series
    }

    override suspend fun getRecentlyUpdated(): Result<List<Series>> = runCatchingCancellable {
        val dtos = remoteDataSource.getRecentlyUpdatedSeries(pageNumber = 1, pageSize = 20)
        if (dtos.isEmpty()) {
            replaceSeriesShelf(HomeShelfSeriesEntity.SHELF_RECENTLY_UPDATED, emptyList())
            return@runCatchingCancellable emptyList()
        }
        val entities = dtos.mapIndexed { idx, dto ->
            val existing = seriesDao.getById(dto.id)
            if (existing != null) {
                val dtoModifiedMs = parseKavitaIsoEpochMs(dto.created)
                existing.copy(
                    name = dto.name,
                    localizedName = dto.localizedName ?: existing.localizedName,
                    formatValue = dto.format,
                    sortIndex = idx,
                    lastModifiedEpochMs = maxOf(existing.lastModifiedEpochMs, dtoModifiedMs),
                )
            } else {
                dto.toEntity(json = json, sortIndex = idx, existing = null)
            }
        }
        val series = persistAndMapSeriesEntities(entities)
        replaceSeriesShelf(HomeShelfSeriesEntity.SHELF_RECENTLY_UPDATED, series.map { it.id })
        series
    }

    override suspend fun getRecentlyAdded(libraryId: Int): Result<List<Series>> = runCatchingCancellable {
        val dtos = remoteDataSource.getRecentlyAddedSeries(libraryId = libraryId, pageNumber = 1, pageSize = 20)
        val series = cacheSeriesList(dtos)
        replaceSeriesShelf(HomeShelfSeriesEntity.SHELF_RECENTLY_ADDED, series.map { it.id })
        series
    }

    override suspend fun getWantToRead(): Result<List<Series>> = runCatchingCancellable {
        val dtos = remoteDataSource.getWantToRead(pageNumber = 1, pageSize = 50)
        val series = cacheSeriesList(dtos, forceWantToRead = true)
        replaceSeriesShelf(HomeShelfSeriesEntity.SHELF_WANT_TO_READ, series.map { it.id })
        series
    }

    override suspend fun setWantToRead(seriesId: Int, wantToRead: Boolean): Result<Unit> =
        runCatchingCancellable {
            if (wantToRead) {
                remoteDataSource.addWantToRead(listOf(seriesId))
            } else {
                remoteDataSource.removeWantToRead(listOf(seriesId))
            }
            seriesDao.updateWantToRead(seriesId, wantToRead)
            if (wantToRead) {
                if (seriesDao.getById(seriesId) != null) {
                    val position = homeShelfDao.nextShelfPosition(HomeShelfSeriesEntity.SHELF_WANT_TO_READ)
                    homeShelfDao.upsertShelfEntry(
                        HomeShelfSeriesEntity(
                            shelfType = HomeShelfSeriesEntity.SHELF_WANT_TO_READ,
                            seriesId = seriesId,
                            position = position,
                        ),
                    )
                }
            } else {
                homeShelfDao.deleteShelfEntry(HomeShelfSeriesEntity.SHELF_WANT_TO_READ, seriesId)
            }
        }

    override suspend fun getCollections(): Result<List<Collection>> = runCatchingCancellable {
        val entities = remoteDataSource.getCollections(ownedOnly = false)
            .mapIndexed { idx, dto -> dto.toEntity(sortIndex = idx) }
        homeShelfDao.replaceCollections(entities)
        entities.map { it.toDomain() }
    }

    override fun observeSeriesInCollection(collectionId: Int): Flow<List<Series>> = combine(
        homeShelfDao.observeCollectionSeries(collectionId),
        offlineCacheDao.observeAllChapterDownloads(),
    ) { seriesEntities, allDownloads ->
        val downloadsBySeries = allDownloads.groupBy { it.seriesId }
        seriesEntities.map { entity ->
            val status = aggregateDownloadStatus(
                downloadsBySeries[entity.id].orEmpty().map { it.toDownloadStatus() },
            )
            entity.toDomain(json = json, downloadStatus = status)
        }
    }

    override suspend fun getSeriesInCollection(collectionId: Int): Result<List<Series>> =
        runCatchingCancellable {
            val filter = FilterV2Dto(
                statements = listOf(
                    FilterStatementDto(
                        comparison = KavitaFilterConstants.COMPARISON_CONTAINS,
                        field = KavitaFilterConstants.FIELD_COLLECTION_TAGS,
                        value = collectionId.toString(),
                    ),
                ),
            )
            val response = remoteDataSource.getSeriesAllV2(
                pageNumber = 1,
                pageSize = 100,
                filter = filter,
            )
            val series = cacheSeriesList(response.items)
            val entries = series.map { it.id }.distinct().mapIndexed { idx, seriesId ->
                CollectionSeriesEntity(
                    collectionId = collectionId,
                    seriesId = seriesId,
                    position = idx,
                )
            }
            homeShelfDao.replaceCollectionSeries(collectionId, entries)
            series
        }

    override suspend fun getReadingLists(): Result<List<ReadingList>> = runCatchingCancellable {
        val entities = remoteDataSource.getReadingLists()
            .mapIndexed { idx, dto -> dto.toEntity(sortIndex = idx) }
        homeShelfDao.replaceReadingLists(entities)
        entities.map { it.toDomain() }
    }

    override fun observeReadingListItems(readingListId: Int): Flow<List<ReadingListItem>> =
        homeShelfDao.observeReadingListItems(readingListId).map { list ->
            list.map { it.toDomain() }
        }

    override suspend fun getReadingListItems(readingListId: Int): Result<List<ReadingListItem>> =
        runCatchingCancellable {
            val entities = remoteDataSource.getReadingListItems(readingListId)
                .map { it.toEntity(fallbackReadingListId = readingListId) }
                .sortedBy { it.sortOrder }
            homeShelfDao.replaceReadingListItems(readingListId, entities)
            entities.map { it.toDomain() }
        }

    override fun observeSeriesDetail(seriesId: Int): Flow<SeriesDetail?> = combine(
        seriesDao.observeById(seriesId),
        volumeDao.observeBySeriesId(seriesId),
        chapterDao.observeBySeriesId(seriesId),
        offlineCacheDao.observeDownloadsBySeriesId(seriesId),
    ) { seriesEntity, volumeEntities, chapterEntities, downloads ->
        seriesEntity?.let {
            assembleSeriesDetail(
                seriesEntity = it,
                volumeEntities = volumeEntities,
                chapterEntities = chapterEntities,
                downloads = downloads,
            )
        }
    }

    override suspend fun getSeriesDetail(seriesId: Int): Result<SeriesDetail> =
        try {
            val (seriesDto, metadataDto, detailDto) = coroutineScope {
                val seriesDeferred = async { remoteDataSource.getSeries(seriesId) }
                val metadataDeferred = async {
                    runCatching { remoteDataSource.getSeriesMetadata(seriesId) }.getOrNull()
                }
                val detailDeferred = async { remoteDataSource.getSeriesDetail(seriesId) }
                Triple(seriesDeferred.await(), metadataDeferred.await(), detailDeferred.await())
            }

            val existingSeries = seriesDao.getById(seriesId)
            val seriesEntity = seriesDto.toEntity(
                metadata = metadataDto,
                json = json,
                existing = existingSeries,
            )
            seriesDao.upsert(seriesEntity)

            val volumeEntities = detailDto.volumes.map { it.toEntity(seriesId) }
            if (volumeEntities.isNotEmpty()) {
                volumeDao.upsertAll(volumeEntities)
            }

            val volumeChapters = detailDto.volumes.flatMap { vol ->
                vol.chapters.map { it.toEntity(fallbackVolumeId = vol.id, fallbackSeriesId = seriesId) }
            }
            val looseChapters = detailDto.chapters.map {
                it.toEntity(fallbackVolumeId = it.volumeId, fallbackSeriesId = seriesId)
            }
            val specials = detailDto.specials.map {
                it.toEntity(fallbackVolumeId = it.volumeId, fallbackSeriesId = seriesId)
            }
            val storylineChapters = detailDto.storylineChapters.map {
                it.toEntity(fallbackVolumeId = it.volumeId, fallbackSeriesId = seriesId)
            }

            val allChapters = (volumeChapters + looseChapters + specials + storylineChapters)
                .distinctBy { it.id }
            if (allChapters.isNotEmpty()) {
                chapterDao.upsertAll(allChapters)
            }

            val downloadsByChapter = offlineCacheDao.getDownloadsBySeriesId(seriesId)
                .associateBy { it.chapterId }

            val domainVolumes = volumeEntities.map { volEntity ->
                val chaps = detailDto.volumes
                    .firstOrNull { it.id == volEntity.id }
                    ?.chapters
                    .orEmpty()
                    .map { chDto ->
                        val chEntity = chDto.toEntity(volEntity.id, seriesId)
                        val dl = downloadsByChapter[chEntity.id]
                        chEntity.toDomain(
                            downloadStatus = dl.toDownloadStatus(),
                            downloadedPages = dl?.downloadedPages ?: 0,
                        )
                    }
                volEntity.toDomain(chapters = chaps)
            }

            val domainLooseChapters = looseChapters.map { ch ->
                val dl = downloadsByChapter[ch.id]
                ch.toDomain(dl.toDownloadStatus(), dl?.downloadedPages ?: 0)
            }
            val domainSpecials = specials.map { ch ->
                val dl = downloadsByChapter[ch.id]
                ch.toDomain(dl.toDownloadStatus(), dl?.downloadedPages ?: 0)
            }
            val domainStoryline = storylineChapters.map { ch ->
                val dl = downloadsByChapter[ch.id]
                ch.toDomain(dl.toDownloadStatus(), dl?.downloadedPages ?: 0)
            }

            val allDomainChapters = (domainVolumes.flatMap { it.chapters } +
                domainLooseChapters + domainSpecials + domainStoryline).distinctBy { it.id }
            val seriesDownloadStatus = aggregateDownloadStatus(allDomainChapters.map { it.downloadStatus })

            Result.success(
                SeriesDetail(
                    series = seriesEntity.toDomain(json = json, downloadStatus = seriesDownloadStatus),
                    volumes = domainVolumes,
                    chapters = domainLooseChapters,
                    specials = domainSpecials,
                    storylineChapters = domainStoryline,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            buildOfflineSeriesDetail(seriesId)?.let { Result.success(it) } ?: Result.failure(t)
        }

    override suspend fun resolveQuickLaunchTarget(seriesId: Int): Result<QuickLaunchTarget?> {
        val localDetail = buildOfflineSeriesDetail(seriesId)
        val localChapter = localDetail?.resolvePrimaryChapter()
        if (localDetail != null && localChapter != null) {
            return Result.success(
                QuickLaunchTarget(
                    chapterId = localChapter.id,
                    seriesId = localDetail.series.id,
                    volumeId = localChapter.volumeId,
                    libraryId = localDetail.series.libraryId,
                ),
            )
        }

        val continuePoint = try {
            remoteDataSource.getContinuePoint(seriesId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
        if (continuePoint != null && continuePoint.id > 0) {
            val cachedSeries = seriesDao.getById(seriesId)
            return Result.success(
                QuickLaunchTarget(
                    chapterId = continuePoint.id,
                    seriesId = seriesId,
                    volumeId = continuePoint.volumeId,
                    libraryId = cachedSeries?.libraryId ?: 0,
                ),
            )
        }

        return getSeriesDetail(seriesId).map { detail ->
            detail.resolvePrimaryChapter()?.let { chapter ->
                QuickLaunchTarget(
                    chapterId = chapter.id,
                    seriesId = detail.series.id,
                    volumeId = chapter.volumeId,
                    libraryId = detail.series.libraryId,
                )
            }
        }
    }

    override suspend fun markSeriesRead(seriesId: Int, read: Boolean): Result<Unit> =
        runCatchingCancellable {
            if (read) {
                remoteDataSource.markSeriesRead(seriesId)
            } else {
                remoteDataSource.markSeriesUnread(seriesId)
            }
            val series = seriesDao.getById(seriesId)
            if (series != null) {
                seriesDao.updatePagesRead(seriesId, if (read) series.pages else 0)
            }
            val chapters = chapterDao.getBySeriesId(seriesId)
            val now = Clock.System.now().toEpochMilliseconds()
            chapters.forEach { ch ->
                chapterDao.updatePagesRead(ch.id, if (read) ch.pages else 0, now)
            }
        }

    override suspend fun markVolumeRead(
        seriesId: Int,
        volumeId: Int,
        read: Boolean,
    ): Result<Unit> = runCatchingCancellable {
        val request = MarkMultipleDto(seriesId = seriesId, volumeIds = listOf(volumeId))
        if (read) {
            remoteDataSource.markMultipleRead(request)
        } else {
            remoteDataSource.markMultipleUnread(request)
        }
        val chapters = chapterDao.getByVolumeId(volumeId)
        val now = Clock.System.now().toEpochMilliseconds()
        chapters.forEach { ch ->
            chapterDao.updatePagesRead(ch.id, if (read) ch.pages else 0, now)
        }
    }

    override suspend fun markChapterRead(
        seriesId: Int,
        volumeId: Int,
        chapterId: Int,
        read: Boolean,
    ): Result<Unit> = runCatchingCancellable {
        val request = MarkMultipleDto(seriesId = seriesId, chapterIds = listOf(chapterId))
        if (read) {
            remoteDataSource.markMultipleRead(request)
        } else {
            remoteDataSource.markMultipleUnread(request)
        }
        val chapter = chapterDao.getById(chapterId)
        if (chapter != null) {
            chapterDao.updatePagesRead(
                chapterId = chapterId,
                pagesRead = if (read) chapter.pages else 0,
                updatedAtEpochMs = Clock.System.now().toEpochMilliseconds(),
            )
        }
    }

    override suspend fun resetProgress(
        seriesId: Int,
        volumeId: Int?,
        chapterId: Int?,
    ): Result<Unit> = runCatchingCancellable {
        when {
            chapterId != null -> {
                remoteDataSource.saveProgress(
                    ProgressDto(
                        chapterId = chapterId,
                        pageNum = 0,
                        volumeId = volumeId ?: 0,
                        seriesId = seriesId,
                    ),
                )
                chapterDao.updatePagesRead(chapterId, 0, Clock.System.now().toEpochMilliseconds())
            }
            volumeId != null -> {
                remoteDataSource.markMultipleUnread(
                    MarkMultipleDto(seriesId = seriesId, volumeIds = listOf(volumeId)),
                )
                val now = Clock.System.now().toEpochMilliseconds()
                chapterDao.getByVolumeId(volumeId).forEach { ch ->
                    chapterDao.updatePagesRead(ch.id, 0, now)
                }
            }
            else -> {
                remoteDataSource.markSeriesUnread(seriesId)
                seriesDao.updatePagesRead(seriesId, 0)
                val now = Clock.System.now().toEpochMilliseconds()
                chapterDao.getBySeriesId(seriesId).forEach { ch ->
                    chapterDao.updatePagesRead(ch.id, 0, now)
                }
            }
        }
    }

    private fun observeSeriesShelf(shelfType: String): Flow<List<Series>> = combine(
        homeShelfDao.observeShelfSeries(shelfType),
        offlineCacheDao.observeAllChapterDownloads(),
    ) { seriesEntities, allDownloads ->
        val downloadsBySeries = allDownloads.groupBy { it.seriesId }
        seriesEntities.map { entity ->
            val status = aggregateDownloadStatus(
                downloadsBySeries[entity.id].orEmpty().map { it.toDownloadStatus() },
            )
            entity.toDomain(json = json, downloadStatus = status)
        }
    }

    private suspend fun replaceSeriesShelf(shelfType: String, seriesIds: List<Int>) {
        val entries = seriesIds.distinct().mapIndexed { idx, seriesId ->
            HomeShelfSeriesEntity(
                shelfType = shelfType,
                seriesId = seriesId,
                position = idx,
            )
        }
        homeShelfDao.replaceShelf(shelfType, entries)
    }

    private suspend fun cacheSeriesList(
        dtos: List<SeriesDto>,
        forceWantToRead: Boolean = false,
    ): List<Series> {
        if (dtos.isEmpty()) return emptyList()
        val entities = dtos.mapIndexed { idx, dto ->
            val existing = seriesDao.getById(dto.id)
            dto.toEntity(json = json, sortIndex = idx, existing = existing).let {
                if (forceWantToRead) it.copy(isWantToRead = true) else it
            }
        }
        return persistAndMapSeriesEntities(entities)
    }

    private suspend fun persistAndMapSeriesEntities(entities: List<SeriesEntity>): List<Series> {
        seriesDao.upsertAll(entities)
        val allDownloads = offlineCacheDao.getDownloadsBySeriesIdListOrEmpty(entities.map { it.id })
        return entities.map { entity ->
            val status = aggregateDownloadStatus(
                allDownloads[entity.id].orEmpty().map { it.toDownloadStatus() },
            )
            entity.toDomain(json = json, downloadStatus = status)
        }
    }

    private suspend fun OfflineCacheDao.getDownloadsBySeriesIdListOrEmpty(
        seriesIds: List<Int>,
    ): Map<Int, List<ChapterDownloadEntity>> =
        seriesIds.associateWith { id -> getDownloadsBySeriesId(id) }

    private suspend fun buildOfflineSeriesDetail(seriesId: Int): SeriesDetail? {
        val seriesEntity = seriesDao.getById(seriesId) ?: return null
        val volumeEntities = volumeDao.getBySeriesId(seriesId)
        val chapterEntities = chapterDao.getBySeriesId(seriesId)
        val downloads = offlineCacheDao.getDownloadsBySeriesId(seriesId)
        return assembleSeriesDetail(
            seriesEntity = seriesEntity,
            volumeEntities = volumeEntities,
            chapterEntities = chapterEntities,
            downloads = downloads,
        )
    }

    private fun assembleSeriesDetail(
        seriesEntity: SeriesEntity,
        volumeEntities: List<dev.vikingsen.runereader.core.database.entity.VolumeEntity>,
        chapterEntities: List<dev.vikingsen.runereader.core.database.entity.ChapterEntity>,
        downloads: List<ChapterDownloadEntity>,
    ): SeriesDetail {
        val downloadsByChapter = downloads.associateBy { it.chapterId }

        val volumeIds = volumeEntities.map { it.id }.toSet()
        val domainVolumes = volumeEntities.map { volEntity ->
            val volChapters = chapterEntities
                .filter { it.volumeId == volEntity.id && !it.isSpecial }
                .map { ch ->
                    val dl = downloadsByChapter[ch.id]
                    ch.toDomain(dl.toDownloadStatus(), dl?.downloadedPages ?: 0)
                }
            volEntity.toDomain(chapters = volChapters)
        }
        val specials = chapterEntities
            .filter { it.isSpecial }
            .map { ch ->
                val dl = downloadsByChapter[ch.id]
                ch.toDomain(dl.toDownloadStatus(), dl?.downloadedPages ?: 0)
            }
        val looseChapters = chapterEntities
            .filter { !it.isSpecial && it.volumeId !in volumeIds }
            .map { ch ->
                val dl = downloadsByChapter[ch.id]
                ch.toDomain(dl.toDownloadStatus(), dl?.downloadedPages ?: 0)
            }

        val allDomainChapters = (domainVolumes.flatMap { it.chapters } + looseChapters + specials)
            .distinctBy { it.id }
        val seriesDownloadStatus = aggregateDownloadStatus(allDomainChapters.map { it.downloadStatus })

        return SeriesDetail(
            series = seriesEntity.toDomain(json = json, downloadStatus = seriesDownloadStatus),
            volumes = domainVolumes,
            chapters = looseChapters,
            specials = specials,
            storylineChapters = emptyList(),
        )
    }

    @OptIn(ExperimentalPagingApi::class)
    private inner class SeriesRemoteMediator(
        private val libraryId: Int?,
        private val query: String,
        private val sortField: SeriesSortField,
        private val ascending: Boolean,
        private val readFilter: ReadStatusFilter,
    ) : RemoteMediator<Int, SeriesEntity>() {

        private var nextPage: Int? = 1

        override suspend fun load(
            loadType: LoadType,
            state: PagingState<Int, SeriesEntity>,
        ): MediatorResult {
            val page = when (loadType) {
                LoadType.REFRESH -> 1
                LoadType.PREPEND -> return MediatorResult.Success(endOfPaginationReached = true)
                LoadType.APPEND -> nextPage ?: return MediatorResult.Success(endOfPaginationReached = true)
            }

            return try {
                val filter = buildFilterV2(
                    libraryId = libraryId,
                    query = query,
                    sortField = sortField,
                    ascending = ascending,
                    readFilter = readFilter,
                )
                val response = remoteDataSource.getSeriesAllV2(
                    pageNumber = page,
                    pageSize = state.config.pageSize,
                    filter = filter,
                )

                val baseSortIndex = (page - 1) * state.config.pageSize
                val entities = response.items.mapIndexed { index, dto ->
                    val existing = seriesDao.getById(dto.id)
                    dto.toEntity(
                        json = json,
                        sortIndex = baseSortIndex + index,
                        existing = existing,
                    )
                }
                if (entities.isNotEmpty()) {
                    seriesDao.upsertAll(entities)
                }

                val endReached = response.items.isEmpty() || page >= response.pagination.totalPages
                nextPage = if (endReached) null else page + 1
                MediatorResult.Success(endOfPaginationReached = endReached)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                MediatorResult.Error(t)
            }
        }
    }

    private fun buildFilterV2(
        libraryId: Int?,
        query: String,
        sortField: SeriesSortField,
        ascending: Boolean,
        readFilter: ReadStatusFilter,
    ): FilterV2Dto {
        val statements = buildList {
            if (libraryId != null) {
                add(
                    FilterStatementDto(
                        comparison = KavitaFilterConstants.COMPARISON_EQUAL,
                        field = KavitaFilterConstants.FIELD_LIBRARIES,
                        value = libraryId.toString(),
                    ),
                )
            }
            if (query.isNotBlank()) {
                add(
                    FilterStatementDto(
                        comparison = KavitaFilterConstants.COMPARISON_MATCHES,
                        field = KavitaFilterConstants.FIELD_SERIES_NAME,
                        value = query.trim(),
                    ),
                )
            }
            when (readFilter) {
                ReadStatusFilter.ALL -> Unit
                ReadStatusFilter.UNREAD -> add(
                    FilterStatementDto(
                        comparison = KavitaFilterConstants.COMPARISON_EQUAL,
                        field = KavitaFilterConstants.FIELD_READ_PROGRESS,
                        value = "0",
                    ),
                )
                ReadStatusFilter.IN_PROGRESS -> {
                    add(
                        FilterStatementDto(
                            comparison = KavitaFilterConstants.COMPARISON_GREATER_THAN,
                            field = KavitaFilterConstants.FIELD_READ_PROGRESS,
                            value = "0",
                        ),
                    )
                    add(
                        FilterStatementDto(
                            comparison = KavitaFilterConstants.COMPARISON_LESS_THAN,
                            field = KavitaFilterConstants.FIELD_READ_PROGRESS,
                            value = "100",
                        ),
                    )
                }
                ReadStatusFilter.COMPLETED -> add(
                    FilterStatementDto(
                        comparison = KavitaFilterConstants.COMPARISON_EQUAL,
                        field = KavitaFilterConstants.FIELD_READ_PROGRESS,
                        value = "100",
                    ),
                )
            }
        }
        return FilterV2Dto(
            statements = statements,
            combination = KavitaFilterConstants.COMBINATION_AND,
            sortOptions = SortOptionsDto(
                sortField = sortField.kavitaValue,
                isAscending = ascending,
            ),
        )
    }

    private inline fun <T> runCatchingCancellable(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }

    companion object {
        private const val PAGE_SIZE = 20
    }
}
