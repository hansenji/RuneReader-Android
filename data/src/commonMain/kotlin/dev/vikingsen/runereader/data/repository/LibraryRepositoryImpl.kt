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

    override fun observeLibraries(serverId: String): Flow<List<Library>> =
        libraryDao.observeAll(serverId).map { list -> list.map { it.toDomain() } }

    override suspend fun refreshLibraries(serverId: String): Result<List<Library>> = runCatchingCancellable {
        val dtos = remoteDataSource.getLibraries(serverId)
        val entities = dtos.map { it.toEntity(serverId) }
        libraryDao.upsertAll(entities)
        val ids = entities.map { it.id }
        if (ids.isEmpty()) {
            libraryDao.deleteByServerId(serverId)
        } else {
            libraryDao.deleteNotIn(serverId, ids)
        }
        entities.map { it.toDomain() }
    }

    @OptIn(ExperimentalPagingApi::class)
    override fun observePagedSeries(
        serverId: String,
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
                serverId = serverId,
                libraryId = libraryId,
                query = query,
                sortField = sortField,
                ascending = ascending,
                readFilter = readFilter,
            ),
            pagingSourceFactory = {
                seriesDao.pagingSource(
                    serverId = serverId,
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

    override fun observeOnDeck(serverId: String?): Flow<List<Series>> =
        observeSeriesShelf(HomeShelfSeriesEntity.SHELF_ON_DECK, serverId)

    override fun observeRecentlyUpdated(serverId: String?): Flow<List<Series>> =
        observeSeriesShelf(HomeShelfSeriesEntity.SHELF_RECENTLY_UPDATED, serverId)

    override fun observeRecentlyAdded(serverId: String?): Flow<List<Series>> =
        observeSeriesShelf(HomeShelfSeriesEntity.SHELF_RECENTLY_ADDED, serverId)

    override fun observeWantToRead(serverId: String?): Flow<List<Series>> =
        observeSeriesShelf(HomeShelfSeriesEntity.SHELF_WANT_TO_READ, serverId)

    override fun observeCollections(serverId: String?): Flow<List<Collection>> =
        homeShelfDao.observeCollections(serverId).map { list -> list.map { it.toDomain() } }

    override fun observeReadingLists(serverId: String?): Flow<List<ReadingList>> =
        homeShelfDao.observeReadingLists(serverId).map { list -> list.map { it.toDomain() } }

    override suspend fun getOnDeck(serverId: String, libraryId: Int): Result<List<Series>> = runCatchingCancellable {
        val dtos = remoteDataSource.getOnDeck(serverId = serverId, libraryId = libraryId, pageNumber = 1, pageSize = 20)
        val series = cacheSeriesList(serverId, dtos)
        replaceSeriesShelf(serverId, HomeShelfSeriesEntity.SHELF_ON_DECK, series.map { it.id })
        series
    }

    override suspend fun getRecentlyUpdated(serverId: String): Result<List<Series>> = runCatchingCancellable {
        val dtos = remoteDataSource.getRecentlyUpdatedSeries(serverId = serverId, pageNumber = 1, pageSize = 20)
        if (dtos.isEmpty()) {
            replaceSeriesShelf(serverId, HomeShelfSeriesEntity.SHELF_RECENTLY_UPDATED, emptyList())
            return@runCatchingCancellable emptyList()
        }
        val entities = dtos.mapIndexed { idx, dto ->
            val existing = seriesDao.getById(serverId, dto.id)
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
                dto.toEntity(serverId = serverId, json = json, sortIndex = idx, existing = null)
            }
        }
        val series = persistAndMapSeriesEntities(serverId, entities)
        replaceSeriesShelf(serverId, HomeShelfSeriesEntity.SHELF_RECENTLY_UPDATED, series.map { it.id })
        series
    }

    override suspend fun getRecentlyAdded(serverId: String, libraryId: Int): Result<List<Series>> = runCatchingCancellable {
        val dtos = remoteDataSource.getRecentlyAddedSeries(serverId = serverId, libraryId = libraryId, pageNumber = 1, pageSize = 20)
        val series = cacheSeriesList(serverId, dtos)
        replaceSeriesShelf(serverId, HomeShelfSeriesEntity.SHELF_RECENTLY_ADDED, series.map { it.id })
        series
    }

    override suspend fun getWantToRead(serverId: String): Result<List<Series>> = runCatchingCancellable {
        val dtos = remoteDataSource.getWantToRead(serverId = serverId, pageNumber = 1, pageSize = 50)
        val series = cacheSeriesList(serverId, dtos, forceWantToRead = true)
        replaceSeriesShelf(serverId, HomeShelfSeriesEntity.SHELF_WANT_TO_READ, series.map { it.id })
        series
    }

    override suspend fun setWantToRead(serverId: String, seriesId: Int, wantToRead: Boolean): Result<Unit> =
        runCatchingCancellable {
            if (wantToRead) {
                remoteDataSource.addWantToRead(serverId, listOf(seriesId))
            } else {
                remoteDataSource.removeWantToRead(serverId, listOf(seriesId))
            }
            seriesDao.updateWantToRead(serverId, seriesId, wantToRead)
            if (wantToRead) {
                if (seriesDao.getById(serverId, seriesId) != null) {
                    val position = homeShelfDao.nextShelfPosition(serverId, HomeShelfSeriesEntity.SHELF_WANT_TO_READ)
                    homeShelfDao.upsertShelfEntry(
                        HomeShelfSeriesEntity(
                            serverId = serverId,
                            shelfType = HomeShelfSeriesEntity.SHELF_WANT_TO_READ,
                            seriesId = seriesId,
                            position = position,
                        ),
                    )
                }
            } else {
                homeShelfDao.deleteShelfEntry(serverId, HomeShelfSeriesEntity.SHELF_WANT_TO_READ, seriesId)
            }
        }

    override suspend fun getCollections(serverId: String): Result<List<Collection>> = runCatchingCancellable {
        val entities = remoteDataSource.getCollections(serverId = serverId, ownedOnly = false)
            .mapIndexed { idx, dto -> dto.toEntity(serverId = serverId, sortIndex = idx) }
        homeShelfDao.replaceCollections(serverId, entities)
        entities.map { it.toDomain() }
    }

    override fun observeSeriesInCollection(serverId: String, collectionId: Int): Flow<List<Series>> = combine(
        homeShelfDao.observeCollectionSeries(serverId, collectionId),
        offlineCacheDao.observeChapterDownloadsByServerId(serverId),
    ) { seriesEntities, serverDownloads ->
        val downloadsBySeries = serverDownloads.groupBy { it.seriesId }
        seriesEntities.map { entity ->
            val status = aggregateDownloadStatus(
                downloadsBySeries[entity.id].orEmpty().map { it.toDownloadStatus() },
            )
            entity.toDomain(json = json, downloadStatus = status)
        }
    }

    override suspend fun getSeriesInCollection(serverId: String, collectionId: Int): Result<List<Series>> =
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
                serverId = serverId,
                pageNumber = 1,
                pageSize = 100,
                filter = filter,
            )
            val series = cacheSeriesList(serverId, response.items)
            val entries = series.map { it.id }.distinct().mapIndexed { idx, seriesId ->
                CollectionSeriesEntity(
                    serverId = serverId,
                    collectionId = collectionId,
                    seriesId = seriesId,
                    position = idx,
                )
            }
            homeShelfDao.replaceCollectionSeries(serverId, collectionId, entries)
            series
        }

    override suspend fun getReadingLists(serverId: String): Result<List<ReadingList>> = runCatchingCancellable {
        val entities = remoteDataSource.getReadingLists(serverId = serverId)
            .mapIndexed { idx, dto -> dto.toEntity(serverId = serverId, sortIndex = idx) }
        homeShelfDao.replaceReadingLists(serverId, entities)
        entities.map { it.toDomain() }
    }

    override fun observeReadingListItems(serverId: String, readingListId: Int): Flow<List<ReadingListItem>> =
        homeShelfDao.observeReadingListItems(serverId, readingListId).map { list ->
            list.map { it.toDomain() }
        }

    override suspend fun getReadingListItems(serverId: String, readingListId: Int): Result<List<ReadingListItem>> =
        runCatchingCancellable {
            val entities = remoteDataSource.getReadingListItems(serverId, readingListId)
                .map { it.toEntity(serverId = serverId, fallbackReadingListId = readingListId) }
                .sortedBy { it.sortOrder }
            homeShelfDao.replaceReadingListItems(serverId, readingListId, entities)
            entities.map { it.toDomain() }
        }

    override fun observeSeriesDetail(serverId: String, seriesId: Int): Flow<SeriesDetail?> = combine(
        seriesDao.observeById(serverId, seriesId),
        volumeDao.observeBySeriesId(serverId, seriesId),
        chapterDao.observeBySeriesId(serverId, seriesId),
        offlineCacheDao.observeDownloadsBySeriesId(serverId, seriesId),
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

    override suspend fun getSeriesDetail(serverId: String, seriesId: Int): Result<SeriesDetail> =
        try {
            val (seriesDto, metadataDto, detailDto) = coroutineScope {
                val seriesDeferred = async { remoteDataSource.getSeries(serverId, seriesId) }
                val metadataDeferred = async {
                    runCatching { remoteDataSource.getSeriesMetadata(serverId, seriesId) }.getOrNull()
                }
                val detailDeferred = async { remoteDataSource.getSeriesDetail(serverId, seriesId) }
                Triple(seriesDeferred.await(), metadataDeferred.await(), detailDeferred.await())
            }

            val existingSeries = seriesDao.getById(serverId, seriesId)
            val seriesEntity = seriesDto.toEntity(
                serverId = serverId,
                metadata = metadataDto,
                json = json,
                existing = existingSeries,
            )
            seriesDao.upsert(seriesEntity)

            val volumeEntities = detailDto.volumes.map { it.toEntity(serverId, seriesId) }
            if (volumeEntities.isNotEmpty()) {
                volumeDao.upsertAll(volumeEntities)
            }

            val volumeChapters = detailDto.volumes.flatMap { vol ->
                vol.chapters.map { it.toEntity(serverId = serverId, fallbackVolumeId = vol.id, fallbackSeriesId = seriesId) }
            }
            val looseChapters = detailDto.chapters.map {
                it.toEntity(serverId = serverId, fallbackVolumeId = it.volumeId, fallbackSeriesId = seriesId)
            }
            val specials = detailDto.specials.map {
                it.toEntity(serverId = serverId, fallbackVolumeId = it.volumeId, fallbackSeriesId = seriesId)
            }
            val storylineChapters = detailDto.storylineChapters.map {
                it.toEntity(serverId = serverId, fallbackVolumeId = it.volumeId, fallbackSeriesId = seriesId)
            }

            val allChapters = (volumeChapters + looseChapters + specials + storylineChapters)
                .distinctBy { it.id }
            if (allChapters.isNotEmpty()) {
                chapterDao.upsertAll(allChapters)
            }

            val downloadsByChapter = offlineCacheDao.getDownloadsBySeriesId(serverId, seriesId)
                .associateBy { it.chapterId }

            val domainVolumes = volumeEntities.map { volEntity ->
                val chaps = detailDto.volumes
                    .firstOrNull { it.id == volEntity.id }
                    ?.chapters
                    .orEmpty()
                    .map { chDto ->
                        val chEntity = chDto.toEntity(serverId, volEntity.id, seriesId)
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
            buildOfflineSeriesDetail(serverId, seriesId)?.let { Result.success(it) } ?: Result.failure(t)
        }

    override suspend fun resolveQuickLaunchTarget(serverId: String, seriesId: Int): Result<QuickLaunchTarget?> {
        val localDetail = buildOfflineSeriesDetail(serverId, seriesId)
        val localChapter = localDetail?.resolvePrimaryChapter()
        if (localDetail != null && localChapter != null) {
            return Result.success(
                QuickLaunchTarget(
                    chapterId = localChapter.id,
                    seriesId = localDetail.series.id,
                    volumeId = localChapter.volumeId,
                    libraryId = localDetail.series.libraryId,
                    serverId = serverId,
                ),
            )
        }

        val continuePoint = try {
            remoteDataSource.getContinuePoint(serverId, seriesId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
        if (continuePoint != null && continuePoint.id > 0) {
            val cachedSeries = seriesDao.getById(serverId, seriesId)
            return Result.success(
                QuickLaunchTarget(
                    chapterId = continuePoint.id,
                    seriesId = seriesId,
                    volumeId = continuePoint.volumeId,
                    libraryId = cachedSeries?.libraryId ?: 0,
                    serverId = serverId,
                ),
            )
        }

        return getSeriesDetail(serverId, seriesId).map { detail ->
            detail.resolvePrimaryChapter()?.let { chapter ->
                QuickLaunchTarget(
                    chapterId = chapter.id,
                    seriesId = detail.series.id,
                    volumeId = chapter.volumeId,
                    libraryId = detail.series.libraryId,
                    serverId = serverId,
                )
            }
        }
    }

    override suspend fun markSeriesRead(serverId: String, seriesId: Int, read: Boolean): Result<Unit> =
        runCatchingCancellable {
            if (read) {
                remoteDataSource.markSeriesRead(serverId, seriesId)
            } else {
                remoteDataSource.markSeriesUnread(serverId, seriesId)
            }
            val series = seriesDao.getById(serverId, seriesId)
            if (series != null) {
                seriesDao.updatePagesRead(serverId, seriesId, if (read) series.pages else 0)
            }
            val chapters = chapterDao.getBySeriesId(serverId, seriesId)
            val now = Clock.System.now().toEpochMilliseconds()
            chapters.forEach { ch ->
                chapterDao.updatePagesRead(serverId, ch.id, if (read) ch.pages else 0, now)
            }
        }

    override suspend fun markVolumeRead(
        serverId: String,
        seriesId: Int,
        volumeId: Int,
        read: Boolean,
    ): Result<Unit> = runCatchingCancellable {
        val request = MarkMultipleDto(seriesId = seriesId, volumeIds = listOf(volumeId))
        if (read) {
            remoteDataSource.markMultipleRead(serverId, request)
        } else {
            remoteDataSource.markMultipleUnread(serverId, request)
        }
        val chapters = chapterDao.getByVolumeId(serverId, volumeId)
        val now = Clock.System.now().toEpochMilliseconds()
        chapters.forEach { ch ->
            chapterDao.updatePagesRead(serverId, ch.id, if (read) ch.pages else 0, now)
        }
    }

    override suspend fun markChapterRead(
        serverId: String,
        seriesId: Int,
        volumeId: Int,
        chapterId: Int,
        read: Boolean,
    ): Result<Unit> = runCatchingCancellable {
        val request = MarkMultipleDto(seriesId = seriesId, chapterIds = listOf(chapterId))
        if (read) {
            remoteDataSource.markMultipleRead(serverId, request)
        } else {
            remoteDataSource.markMultipleUnread(serverId, request)
        }
        val chapter = chapterDao.getById(serverId, chapterId)
        if (chapter != null) {
            chapterDao.updatePagesRead(
                serverId = serverId,
                chapterId = chapterId,
                pagesRead = if (read) chapter.pages else 0,
                updatedAtEpochMs = Clock.System.now().toEpochMilliseconds(),
            )
        }
    }

    override suspend fun resetProgress(
        serverId: String,
        seriesId: Int,
        volumeId: Int?,
        chapterId: Int?,
    ): Result<Unit> = runCatchingCancellable {
        when {
            chapterId != null -> {
                remoteDataSource.saveProgress(
                    serverId,
                    ProgressDto(
                        chapterId = chapterId,
                        pageNum = 0,
                        volumeId = volumeId ?: 0,
                        seriesId = seriesId,
                    ),
                )
                chapterDao.updatePagesRead(serverId, chapterId, 0, Clock.System.now().toEpochMilliseconds())
            }
            volumeId != null -> {
                remoteDataSource.markMultipleUnread(
                    serverId,
                    MarkMultipleDto(seriesId = seriesId, volumeIds = listOf(volumeId)),
                )
                val now = Clock.System.now().toEpochMilliseconds()
                chapterDao.getByVolumeId(serverId, volumeId).forEach { ch ->
                    chapterDao.updatePagesRead(serverId, ch.id, 0, now)
                }
            }
            else -> {
                remoteDataSource.markSeriesUnread(serverId, seriesId)
                seriesDao.updatePagesRead(serverId, seriesId, 0)
                val now = Clock.System.now().toEpochMilliseconds()
                chapterDao.getBySeriesId(serverId, seriesId).forEach { ch ->
                    chapterDao.updatePagesRead(serverId, ch.id, 0, now)
                }
            }
        }
    }

    private fun observeSeriesShelf(shelfType: String, serverId: String?): Flow<List<Series>> = combine(
        homeShelfDao.observeShelfSeries(shelfType, serverId),
        offlineCacheDao.observeAllChapterDownloads(),
    ) { seriesEntities, allDownloads ->
        val downloadsByKey = allDownloads.groupBy { it.serverId to it.seriesId }
        seriesEntities.map { entity ->
            val status = aggregateDownloadStatus(
                downloadsByKey[entity.serverId to entity.id].orEmpty().map { it.toDownloadStatus() },
            )
            entity.toDomain(json = json, downloadStatus = status)
        }
    }

    private suspend fun replaceSeriesShelf(serverId: String, shelfType: String, seriesIds: List<Int>) {
        val entries = seriesIds.distinct().mapIndexed { idx, seriesId ->
            HomeShelfSeriesEntity(
                serverId = serverId,
                shelfType = shelfType,
                seriesId = seriesId,
                position = idx,
            )
        }
        homeShelfDao.replaceShelf(serverId, shelfType, entries)
    }

    private suspend fun cacheSeriesList(
        serverId: String,
        dtos: List<SeriesDto>,
        forceWantToRead: Boolean = false,
    ): List<Series> {
        if (dtos.isEmpty()) return emptyList()
        val entities = dtos.mapIndexed { idx, dto ->
            val existing = seriesDao.getById(serverId, dto.id)
            dto.toEntity(serverId = serverId, json = json, sortIndex = idx, existing = existing).let {
                if (forceWantToRead) it.copy(isWantToRead = true) else it
            }
        }
        return persistAndMapSeriesEntities(serverId, entities)
    }

    private suspend fun persistAndMapSeriesEntities(
        serverId: String,
        entities: List<SeriesEntity>,
    ): List<Series> {
        seriesDao.upsertAll(entities)
        val allDownloads = offlineCacheDao.getDownloadsBySeriesIdListOrEmpty(serverId, entities.map { it.id })
        return entities.map { entity ->
            val status = aggregateDownloadStatus(
                allDownloads[entity.id].orEmpty().map { it.toDownloadStatus() },
            )
            entity.toDomain(json = json, downloadStatus = status)
        }
    }

    private suspend fun OfflineCacheDao.getDownloadsBySeriesIdListOrEmpty(
        serverId: String,
        seriesIds: List<Int>,
    ): Map<Int, List<ChapterDownloadEntity>> =
        seriesIds.associateWith { id -> getDownloadsBySeriesId(serverId, id) }

    private suspend fun buildOfflineSeriesDetail(serverId: String, seriesId: Int): SeriesDetail? {
        val seriesEntity = seriesDao.getById(serverId, seriesId) ?: return null
        val volumeEntities = volumeDao.getBySeriesId(serverId, seriesId)
        val chapterEntities = chapterDao.getBySeriesId(serverId, seriesId)
        val downloads = offlineCacheDao.getDownloadsBySeriesId(serverId, seriesId)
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
        private val serverId: String,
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
                    serverId = serverId,
                    pageNumber = page,
                    pageSize = state.config.pageSize,
                    filter = filter,
                )

                val baseSortIndex = (page - 1) * state.config.pageSize
                val entities = response.items.mapIndexed { index, dto ->
                    val existing = seriesDao.getById(serverId, dto.id)
                    dto.toEntity(
                        serverId = serverId,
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
