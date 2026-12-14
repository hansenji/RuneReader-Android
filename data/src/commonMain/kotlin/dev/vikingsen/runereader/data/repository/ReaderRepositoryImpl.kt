package dev.vikingsen.runereader.data.repository

import dev.vikingsen.runereader.core.archive.defaultImageBoundsDecoder
import dev.vikingsen.runereader.core.archive.ArchivePageEntry
import dev.vikingsen.runereader.core.archive.ArchivePageExtractor
import dev.vikingsen.runereader.core.archive.ComicInfoMetadata
import dev.vikingsen.runereader.core.archive.ImageBoundsDecoder
import dev.vikingsen.runereader.core.archive.PdfPageRenderer
import dev.vikingsen.runereader.core.database.dao.ChapterDao
import dev.vikingsen.runereader.core.database.dao.LibraryDao
import dev.vikingsen.runereader.core.database.dao.LocalComicDao
import dev.vikingsen.runereader.core.database.dao.OfflineCacheDao
import dev.vikingsen.runereader.core.database.dao.ReadingProgressDao
import dev.vikingsen.runereader.core.database.dao.SeriesDao
import dev.vikingsen.runereader.core.database.dao.SeriesReaderOverrideDao
import dev.vikingsen.runereader.core.epub.EpubDocumentParser
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID
import dev.vikingsen.runereader.core.model.LibraryType
import dev.vikingsen.runereader.core.model.PageDimension
import dev.vikingsen.runereader.core.model.PageSource
import dev.vikingsen.runereader.core.model.ReaderChapterInfo
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.model.ReadingProgress
import dev.vikingsen.runereader.core.model.SeriesReaderOverride
import dev.vikingsen.runereader.core.network.KavitaRemoteDataSource
import dev.vikingsen.runereader.core.network.createKavitaJson
import dev.vikingsen.runereader.core.network.dto.ReadingProfileDto
import dev.vikingsen.runereader.data.mapper.decodeStringList
import dev.vikingsen.runereader.data.mapper.toDomain
import dev.vikingsen.runereader.data.mapper.toEntity
import dev.vikingsen.runereader.data.sync.ProgressSyncEngine
import dev.vikingsen.runereader.domain.repository.ReaderRepository
import dev.vikingsen.runereader.domain.usecase.DetectReadingDirectionUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.buffer
import kotlin.time.Clock

class ReaderRepositoryImpl(
    private val remoteDataSource: KavitaRemoteDataSource,
    private val chapterDao: ChapterDao,
    private val seriesDao: SeriesDao,
    private val libraryDao: LibraryDao,
    private val offlineCacheDao: OfflineCacheDao,
    private val readingProgressDao: ReadingProgressDao,
    private val localComicDao: LocalComicDao,
    private val seriesReaderOverrideDao: SeriesReaderOverrideDao,
    private val archiveExtractor: ArchivePageExtractor,
    private val progressSyncEngine: ProgressSyncEngine,
    private val pdfPageRenderer: PdfPageRenderer? = null,
    private val ensureKavitaPdfCached: (suspend (serverId: String, chapterId: Int, seriesId: Int, volumeId: Int) -> String?)? = null,
    private val epubParser: EpubDocumentParser? = null,
    private val ensureKavitaEpubCached: (suspend (serverId: String, chapterId: Int, seriesId: Int, volumeId: Int) -> String?)? = null,
    private val detectReadingDirectionUseCase: DetectReadingDirectionUseCase = DetectReadingDirectionUseCase(),
    private val json: Json = createKavitaJson(),
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
    private val imageBoundsDecoder: ImageBoundsDecoder = defaultImageBoundsDecoder(),
) : ReaderRepository {

    private val cacheMutex = Mutex()
    private val localEntriesCache = mutableMapOf<Long, List<ArchivePageEntry>>()
    private val chapterArchiveEntriesCache = mutableMapOf<Pair<String, Int>, Pair<String, List<ArchivePageEntry>>>()

    override suspend fun loadKavitaChapter(
        serverId: String,
        chapterId: Int,
        seriesId: Int,
        volumeId: Int,
        libraryId: Int,
    ): Result<ReaderChapterInfo> = withContext(Dispatchers.IO) {
        try {
            val localCachedEpub = offlineCacheDao.getChapterArchive(serverId, chapterId)
                ?.filePath
                ?.takeIf { it.endsWith(".epub", ignoreCase = true) && fileSystem.exists(it.toPath()) }
            if (localCachedEpub != null) {
                val fastInfo = loadOfflineChapterInfo(
                    serverId = serverId,
                    chapterId = chapterId,
                    seriesId = seriesId,
                    volumeId = volumeId,
                    libraryId = libraryId,
                )
                if (fastInfo != null && fastInfo.format == ContentFormat.EPUB && fastInfo.localUri != null) {
                    withTimeoutOrNull(CACHED_EPUB_PROGRESS_SYNC_TIMEOUT_MS) {
                        runCatching {
                            progressSyncEngine.resolveProgressOnChapterOpen(
                                serverId = serverId,
                                chapterId = fastInfo.chapterId,
                                seriesId = fastInfo.seriesId,
                                volumeId = fastInfo.volumeId,
                                libraryId = fastInfo.libraryId,
                                totalPages = fastInfo.pageCount,
                            )
                        }
                    }
                    return@withContext Result.success(fastInfo)
                }
            }

            val knownEpubSeries = seriesId > 0 &&
                seriesDao.getById(serverId, seriesId)?.formatValue == ContentFormat.EPUB.kavitaValue
            val hasFullRouteIds = seriesId > 0 && volumeId > 0 && libraryId > 0
            val (remoteResult, preloadedNext, preloadedPrev, preloadedProfile) = coroutineScope {
                val chapterDeferred = async {
                    runCatching {
                        remoteDataSource.getChapterInfo(
                            serverId = serverId,
                            chapterId = chapterId,
                            includeDimensions = !knownEpubSeries,
                        )
                    }
                }
                val nextDeferred = if (hasFullRouteIds) {
                    async {
                        runCatching {
                            remoteDataSource.getNextChapter(
                                serverId = serverId,
                                seriesId = seriesId,
                                volumeId = volumeId,
                                currentChapterId = chapterId,
                            ).takeIf { it > 0 }
                        }.getOrNull()
                    }
                } else {
                    null
                }
                val prevDeferred = if (hasFullRouteIds) {
                    async {
                        runCatching {
                            remoteDataSource.getPrevChapter(
                                serverId = serverId,
                                seriesId = seriesId,
                                volumeId = volumeId,
                                currentChapterId = chapterId,
                            ).takeIf { it > 0 }
                        }.getOrNull()
                    }
                } else {
                    null
                }
                val profileDeferred = if (hasFullRouteIds) {
                    async {
                        runCatching {
                            remoteDataSource.getReadingProfile(
                                serverId = serverId,
                                libraryId = libraryId,
                                seriesId = seriesId,
                            )
                        }.getOrNull()
                    }
                } else {
                    null
                }
                val progressDeferred = if (hasFullRouteIds) {
                    async {
                        runCatching {
                            val cachedPages = chapterDao.getById(serverId, chapterId)?.pages ?: 0
                            progressSyncEngine.resolveProgressOnChapterOpen(
                                serverId = serverId,
                                chapterId = chapterId,
                                seriesId = seriesId,
                                volumeId = volumeId,
                                libraryId = libraryId,
                                totalPages = cachedPages,
                            )
                        }
                    }
                } else {
                    null
                }
                val chRes = chapterDeferred.await()
                if (chRes.isFailure) {
                    nextDeferred?.cancel()
                    prevDeferred?.cancel()
                    profileDeferred?.cancel()
                    progressDeferred?.cancel()
                    Quad(chRes, null, null, null)
                } else {
                    progressDeferred?.await()
                    Quad(
                        chRes,
                        nextDeferred?.await(),
                        prevDeferred?.await(),
                        profileDeferred?.await(),
                    )
                }
            }

            val chapterInfo = if (remoteResult.isSuccess) {
                val dto = remoteResult.getOrThrow()
                val resolvedSeriesId = dto.seriesId.takeIf { it > 0 } ?: seriesId
                val resolvedVolumeId = dto.volumeId.takeIf { it > 0 } ?: volumeId
                val resolvedLibraryId = dto.libraryId.takeIf { it > 0 } ?: libraryId

                val (nextId, prevId, readingProfile) = if (hasFullRouteIds) {
                    Triple(preloadedNext, preloadedPrev, preloadedProfile)
                } else {
                    coroutineScope {
                        val nextDeferred = async {
                            runCatching {
                                remoteDataSource.getNextChapter(
                                    serverId = serverId,
                                    seriesId = resolvedSeriesId,
                                    volumeId = resolvedVolumeId,
                                    currentChapterId = chapterId,
                                ).takeIf { it > 0 }
                            }.getOrNull()
                        }
                        val prevDeferred = async {
                            runCatching {
                                remoteDataSource.getPrevChapter(
                                    serverId = serverId,
                                    seriesId = resolvedSeriesId,
                                    volumeId = resolvedVolumeId,
                                    currentChapterId = chapterId,
                                ).takeIf { it > 0 }
                            }.getOrNull()
                        }
                        val profileDeferred = async {
                            runCatching {
                                remoteDataSource.getReadingProfile(
                                    serverId = serverId,
                                    libraryId = resolvedLibraryId,
                                    seriesId = resolvedSeriesId,
                                )
                            }.getOrNull()
                        }
                        val progressDeferred = async {
                            progressSyncEngine.resolveProgressOnChapterOpen(
                                serverId = serverId,
                                chapterId = chapterId,
                                seriesId = resolvedSeriesId,
                                volumeId = resolvedVolumeId,
                                libraryId = resolvedLibraryId,
                                totalPages = dto.pages,
                            )
                        }
                        progressDeferred.await()
                        Triple(nextDeferred.await(), prevDeferred.await(), profileDeferred.await())
                    }
                }

                val dtoFormat = ContentFormat.fromKavitaInt(dto.seriesFormat)
                var cachedArchivePath = offlineCacheDao.getChapterArchive(serverId, chapterId)
                    ?.filePath
                    ?.takeIf { fileSystem.exists(it.toPath()) }

                if (dtoFormat == ContentFormat.PDF &&
                    (cachedArchivePath == null || pdfPageRenderer?.isPdf(cachedArchivePath) != true)
                ) {
                    cachedArchivePath = ensureKavitaPdfCached?.invoke(
                        serverId,
                        chapterId,
                        resolvedSeriesId,
                        resolvedVolumeId,
                    ) ?: offlineCacheDao.getChapterArchive(serverId, chapterId)
                        ?.filePath
                        ?.takeIf { fileSystem.exists(it.toPath()) }
                    if (cachedArchivePath == null) {
                        return@withContext Result.failure(
                            IllegalStateException("Unable to download PDF for chapter $chapterId"),
                        )
                    }
                }

                if (dtoFormat == ContentFormat.EPUB &&
                    (cachedArchivePath == null || !cachedArchivePath.endsWith(".epub", ignoreCase = true))
                ) {
                    cachedArchivePath = ensureKavitaEpubCached?.invoke(
                        serverId,
                        chapterId,
                        resolvedSeriesId,
                        resolvedVolumeId,
                    ) ?: offlineCacheDao.getChapterArchive(serverId, chapterId)
                        ?.filePath
                        ?.takeIf { fileSystem.exists(it.toPath()) }
                    if (cachedArchivePath == null) {
                        return@withContext Result.failure(
                            IllegalStateException("Unable to download EPUB for chapter $chapterId"),
                        )
                    }
                }

                val comicInfo = if (dtoFormat != ContentFormat.PDF && dtoFormat != ContentFormat.EPUB) {
                    cachedArchivePath?.let { path ->
                        archiveExtractor.readComicInfo(path).getOrNull()
                    }
                } else {
                    null
                }
                val cachedSeries = seriesDao.getById(serverId, resolvedSeriesId)
                val cachedLibraryType = libraryDao.getById(serverId, resolvedLibraryId)
                    ?.typeValue
                    ?.let { LibraryType.fromKavitaInt(it) }
                    ?.takeIf { it != LibraryType.UNKNOWN }
                val resolvedLibraryType = cachedLibraryType
                    ?: dto.libraryType?.let { LibraryType.fromKavitaInt(it) }

                val detectedReaderMode = detectReadingDirection(
                    readingProfile = readingProfile,
                    comicInfo = comicInfo,
                    seriesGenresJson = cachedSeries?.genresJson,
                    seriesTagsJson = cachedSeries?.tagsJson,
                    libraryType = resolvedLibraryType,
                )

                val baseInfo = dto.toDomain(
                    serverId = serverId,
                    chapterId = chapterId,
                    fallbackSeriesId = resolvedSeriesId,
                    fallbackVolumeId = resolvedVolumeId,
                    fallbackLibraryId = resolvedLibraryId,
                    nextChapterId = nextId,
                    prevChapterId = prevId,
                    detectedReaderMode = detectedReaderMode,
                )

                if (dtoFormat == ContentFormat.EPUB && cachedArchivePath != null) {
                    val spineCount = epubParser?.parseBook(cachedArchivePath)
                        ?.getOrNull()
                        ?.spine
                        ?.size
                        ?.takeIf { it > 0 }
                    baseInfo.copy(
                        format = ContentFormat.EPUB,
                        pageCount = spineCount ?: baseInfo.pageCount,
                        localUri = cachedArchivePath,
                    )
                } else if (dtoFormat == ContentFormat.PDF && cachedArchivePath != null && pdfPageRenderer != null) {
                    val pdfDims = pdfPageRenderer.getPageDimensions(cachedArchivePath).getOrNull()
                    if (!pdfDims.isNullOrEmpty()) {
                        baseInfo.copy(
                            pageCount = if (baseInfo.pageCount > 0) baseInfo.pageCount else pdfDims.size,
                            pageDimensions = if (baseInfo.pageDimensions.isNotEmpty()) {
                                baseInfo.pageDimensions
                            } else {
                                pdfDims.map { size ->
                                    PageDimension(
                                        pageNumber = size.pageNumber,
                                        width = size.width,
                                        height = size.height,
                                        isWide = size.width > 0 && size.height > 0 && size.width > size.height,
                                    )
                                }
                            },
                        )
                    } else {
                        baseInfo
                    }
                } else {
                    baseInfo
                }
            } else {
                val offlineInfo = loadOfflineChapterInfo(
                    serverId = serverId,
                    chapterId = chapterId,
                    seriesId = seriesId,
                    volumeId = volumeId,
                    libraryId = libraryId,
                ) ?: return@withContext Result.failure(
                    remoteResult.exceptionOrNull()
                        ?: IllegalStateException("Unable to load chapter $chapterId"),
                )
                progressSyncEngine.resolveProgressOnChapterOpen(
                    serverId = serverId,
                    chapterId = offlineInfo.chapterId,
                    seriesId = offlineInfo.seriesId,
                    volumeId = offlineInfo.volumeId,
                    libraryId = offlineInfo.libraryId,
                    totalPages = offlineInfo.pageCount,
                )
                offlineInfo
            }

            Result.success(chapterInfo)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override suspend fun loadLocalComic(localComicId: Long): Result<ReaderChapterInfo> =
        withContext(Dispatchers.IO) {
            try {
                val entity = localComicDao.getById(localComicId)
                    ?: return@withContext Result.failure(
                        NoSuchElementException("Local comic not found: $localComicId"),
                    )

                localComicDao.updateLastOpened(localComicId, clock())

                val isLocalPdf = pdfPageRenderer?.isPdf(entity.uri) == true
                if (isLocalPdf) {
                    val pdfDims = pdfPageRenderer.getPageDimensions(entity.uri).getOrThrow()
                    val dimensions = pdfDims.map { size ->
                        PageDimension(
                            pageNumber = size.pageNumber,
                            width = size.width,
                            height = size.height,
                            isWide = size.width > 0 && size.height > 0 && size.width > size.height,
                        )
                    }
                    return@withContext Result.success(
                        ReaderChapterInfo(
                            chapterId = 0,
                            seriesId = 0,
                            volumeId = 0,
                            libraryId = 0,
                            seriesName = entity.title,
                            chapterTitle = entity.title,
                            format = ContentFormat.PDF,
                            pageCount = pdfDims.size,
                            pageDimensions = dimensions,
                            nextChapterId = null,
                            prevChapterId = null,
                            isLocal = true,
                            localComicId = entity.id,
                            localUri = entity.uri,
                            detectedReaderMode = ReaderMode.LTR,
                        ),
                    )
                }

                val explicitlyEpub = entity.uri.endsWith(".epub", ignoreCase = true)
                val parsedEpub = if (explicitlyEpub) {
                    epubParser?.parseBook(entity.uri)?.getOrThrow()
                } else {
                    epubParser?.parseBook(entity.uri)?.getOrNull()
                }
                if (explicitlyEpub || parsedEpub != null) {
                    val pageCount = parsedEpub?.spine?.size?.takeIf { it > 0 } ?: entity.pageCount
                    return@withContext Result.success(
                        ReaderChapterInfo(
                            chapterId = 0,
                            seriesId = 0,
                            volumeId = 0,
                            libraryId = 0,
                            seriesName = entity.title,
                            chapterTitle = entity.title,
                            format = ContentFormat.EPUB,
                            pageCount = pageCount,
                            pageDimensions = emptyList(),
                            nextChapterId = null,
                            prevChapterId = null,
                            isLocal = true,
                            localComicId = entity.id,
                            localUri = entity.uri,
                            detectedReaderMode = ReaderMode.LTR,
                        ),
                    )
                }

                val entries = archiveExtractor.listPages(entity.uri).getOrThrow()
                cacheMutex.withLock { localEntriesCache[localComicId] = entries }

                val dimensions = entries.map { entry ->
                    async {
                        archiveExtractor.decodePageBounds(entity.uri, entry.entryName)
                            .getOrNull()
                            ?.let { (width, height) ->
                                PageDimension(
                                    pageNumber = entry.index,
                                    width = width,
                                    height = height,
                                    isWide = width > 0 && height > 0 && width > height,
                                )
                            }
                    }
                }.awaitAll().filterNotNull()

                val comicInfo = archiveExtractor.readComicInfo(entity.uri).getOrNull()
                val detectedReaderMode = detectReadingDirection(comicInfo = comicInfo)

                Result.success(
                    ReaderChapterInfo(
                        chapterId = 0,
                        seriesId = 0,
                        volumeId = 0,
                        libraryId = 0,
                        seriesName = entity.title,
                        chapterTitle = entity.title,
                        format = ContentFormat.ARCHIVE,
                        pageCount = entries.size,
                        pageDimensions = dimensions,
                        nextChapterId = null,
                        prevChapterId = null,
                        isLocal = true,
                        localComicId = entity.id,
                        localUri = entity.uri,
                        detectedReaderMode = detectedReaderMode,
                    ),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

    override suspend fun resolvePage(
        chapterInfo: ReaderChapterInfo,
        pageIndex: Int,
    ): PageSource = withContext(Dispatchers.IO) {
        if (chapterInfo.isLocal) {
            val comicId = chapterInfo.localComicId
                ?: error("Local ReaderChapterInfo missing localComicId")
            val uri = chapterInfo.localUri
                ?: error("Local ReaderChapterInfo missing localUri")
            if (chapterInfo.format == ContentFormat.PDF) {
                return@withContext PageSource.PdfPage(
                    pageNumber = pageIndex,
                    documentId = comicId,
                    uri = uri,
                )
            }
            val entries = cacheMutex.withLock { localEntriesCache[comicId] }
                ?: archiveExtractor.listPages(uri).getOrThrow().also {
                    cacheMutex.withLock { localEntriesCache[comicId] = it }
                }
            val entry = entries.getOrNull(pageIndex)
                ?: entries.firstOrNull { it.index == pageIndex }
                ?: error("Page index $pageIndex out of bounds for local comic $comicId")
            return@withContext PageSource.LocalCbzArchive(
                pageNumber = pageIndex,
                localComicId = comicId,
                uri = uri,
                entryName = entry.entryName,
            )
        }

        val serverId = chapterInfo.serverId
        val cachedArchive = offlineCacheDao.getChapterArchive(serverId, chapterInfo.chapterId)
        if (cachedArchive != null && fileSystem.exists(cachedArchive.filePath.toPath())) {
            val isCachedPdf = chapterInfo.format == ContentFormat.PDF ||
                pdfPageRenderer?.isPdf(cachedArchive.filePath) == true
            if (isCachedPdf) {
                if (!cachedArchive.isPinned) {
                    offlineCacheDao.touchChapterArchive(serverId, chapterInfo.chapterId, clock())
                }
                return@withContext PageSource.PdfPage(
                    pageNumber = pageIndex,
                    documentId = -((serverId.hashCode().toLong() shl 32) or (chapterInfo.chapterId.toLong() and 0xFFFFFFFFL)),
                    uri = cachedArchive.filePath,
                )
            }
            val entries = getChapterArchiveEntries(serverId, chapterInfo.chapterId, cachedArchive.filePath)
            val entry = entries?.getOrNull(pageIndex)
                ?: entries?.firstOrNull { it.index == pageIndex }
            if (entry != null) {
                if (!cachedArchive.isPinned) {
                    offlineCacheDao.touchChapterArchive(serverId, chapterInfo.chapterId, clock())
                }
                return@withContext PageSource.LocalCbzArchive(
                    pageNumber = pageIndex,
                    localComicId = -((serverId.hashCode().toLong() shl 32) or (chapterInfo.chapterId.toLong() and 0xFFFFFFFFL)),
                    uri = cachedArchive.filePath,
                    entryName = entry.entryName,
                )
            }
        }

        val cached = offlineCacheDao.getPage(serverId, chapterInfo.chapterId, pageIndex)
        if (cached != null && fileSystem.exists(cached.filePath.toPath())) {
            if (!cached.isPinned) {
                offlineCacheDao.touchPage(serverId, chapterInfo.chapterId, pageIndex, clock())
            }
            return@withContext PageSource.LocalFile(
                pageNumber = pageIndex,
                filePath = cached.filePath,
            )
        }

        PageSource.KavitaStream(
            pageNumber = pageIndex,
            chapterId = chapterInfo.chapterId,
            serverId = serverId,
        )
    }

    override fun observeProgress(
        serverId: String?,
        chapterId: Int?,
        localComicId: Long?,
    ): Flow<ReadingProgress?> = when {
        chapterId != null -> readingProgressDao.observeByChapterId(
            serverId = serverId ?: DEFAULT_LEGACY_SERVER_ID,
            chapterId = chapterId,
        ).map { it?.toDomain() }
        localComicId != null -> readingProgressDao.observeByLocalComicId(localComicId).map { it?.toDomain() }
        else -> emptyFlow()
    }

    override suspend fun saveProgress(
        progress: ReadingProgress,
        immediate: Boolean,
    ) {
        progressSyncEngine.saveProgress(progress, immediate = immediate)
    }

    override suspend fun flushDirtyProgress(serverId: String?): Result<Int> =
        progressSyncEngine.flushDirtyProgress(serverId)

    override suspend fun getSeriesReaderOverride(
        serverId: String?,
        seriesId: Int?,
        localComicId: Long?,
    ): SeriesReaderOverride? = withContext(Dispatchers.IO) {
        val entity = when {
            seriesId != null && seriesId > 0 -> seriesReaderOverrideDao.getBySeriesId(
                serverId = serverId ?: DEFAULT_LEGACY_SERVER_ID,
                seriesId = seriesId,
            )
            localComicId != null -> seriesReaderOverrideDao.getByLocalComicId(localComicId)
            else -> null
        }
        entity?.toDomain()?.takeIf { it.hasAnyOverride }
    }

    override suspend fun saveSeriesReaderOverride(override: SeriesReaderOverride) {
        withContext(Dispatchers.IO) {
            if (!override.hasAnyOverride) {
                clearSeriesReaderOverride(
                    serverId = override.serverId,
                    seriesId = override.seriesId,
                    localComicId = override.localComicId,
                )
                return@withContext
            }
            val now = if (override.updatedAtEpochMs > 0L) override.updatedAtEpochMs else clock()
            seriesReaderOverrideDao.upsert(override.toEntity(updatedAtOverride = now))
        }
    }

    override suspend fun clearSeriesReaderOverride(
        serverId: String?,
        seriesId: Int?,
        localComicId: Long?,
    ) {
        withContext(Dispatchers.IO) {
            when {
                seriesId != null && seriesId > 0 -> seriesReaderOverrideDao.deleteBySeriesId(
                    serverId = serverId ?: DEFAULT_LEGACY_SERVER_ID,
                    seriesId = seriesId,
                )
                localComicId != null -> seriesReaderOverrideDao.deleteByLocalComicId(localComicId)
            }
        }
    }

    private suspend fun loadOfflineChapterInfo(
        serverId: String,
        chapterId: Int,
        seriesId: Int,
        volumeId: Int,
        libraryId: Int,
    ): ReaderChapterInfo? {
        val cachedChapter = chapterDao.getById(serverId, chapterId)
        val cachedDownload = offlineCacheDao.getChapterDownload(serverId, chapterId)
        val cachedArchive = offlineCacheDao.getChapterArchive(serverId, chapterId)
            ?.takeIf { fileSystem.exists(it.filePath.toPath()) }
        val cachedPages = offlineCacheDao.getPagesForChapter(serverId, chapterId)
            .filter { fileSystem.exists(it.filePath.toPath()) }

        val isCachedPdf = cachedArchive != null && pdfPageRenderer?.isPdf(cachedArchive.filePath) == true
        val isCachedEpub = !isCachedPdf &&
            cachedArchive != null &&
            cachedArchive.filePath.endsWith(".epub", ignoreCase = true)
        val pdfDims = if (isCachedPdf) {
            pdfPageRenderer.getPageDimensions(cachedArchive.filePath).getOrNull()
        } else {
            null
        }
        val epubSpineCount = if (isCachedEpub) {
            epubParser?.parseBook(cachedArchive.filePath)?.getOrNull()?.spine?.size?.takeIf { it > 0 }
        } else {
            null
        }
        val archiveEntries = if (!isCachedPdf && !isCachedEpub) {
            cachedArchive?.let { getChapterArchiveEntries(serverId, chapterId, it.filePath) }
        } else {
            null
        }

        val pageCount = listOfNotNull(
            epubSpineCount,
            pdfDims?.size?.takeIf { it > 0 },
            archiveEntries?.size?.takeIf { it > 0 },
            cachedArchive?.pageCount?.takeIf { it > 0 },
            cachedChapter?.pages?.takeIf { it > 0 },
            cachedDownload?.totalPages?.takeIf { it > 0 },
            cachedPages.maxOfOrNull { it.pageNumber + 1 }?.takeIf { it > 0 },
        ).firstOrNull() ?: return null

        val resolvedSeriesId = cachedChapter?.seriesId?.takeIf { it > 0 }
            ?: cachedArchive?.seriesId?.takeIf { it > 0 }
            ?: cachedDownload?.seriesId?.takeIf { it > 0 }
            ?: seriesId
        val resolvedVolumeId = cachedChapter?.volumeId?.takeIf { it > 0 }
            ?: cachedArchive?.volumeId?.takeIf { it > 0 }
            ?: cachedDownload?.volumeId?.takeIf { it > 0 }
            ?: volumeId
        val cachedSeries = seriesDao.getById(serverId, resolvedSeriesId)

        val seriesChapters = chapterDao.getBySeriesId(serverId, resolvedSeriesId)
        val idx = seriesChapters.indexOfFirst { it.id == chapterId }
        val prevId = if (idx > 0) seriesChapters[idx - 1].id else null
        val nextId = if (idx >= 0 && idx + 1 < seriesChapters.size) seriesChapters[idx + 1].id else null

        val dimensions = if (!pdfDims.isNullOrEmpty()) {
            pdfDims.map { size ->
                PageDimension(
                    pageNumber = size.pageNumber,
                    width = size.width,
                    height = size.height,
                    isWide = size.width > 0 && size.height > 0 && size.width > size.height,
                )
            }
        } else if (cachedArchive != null && !archiveEntries.isNullOrEmpty()) {
            coroutineScope {
                archiveEntries.map { entry ->
                    async {
                        archiveExtractor.decodePageBounds(cachedArchive.filePath, entry.entryName)
                            .getOrNull()
                            ?.let { (w, h) ->
                                PageDimension(
                                    pageNumber = entry.index,
                                    width = w,
                                    height = h,
                                    isWide = w > 0 && h > 0 && w > h,
                                )
                            }
                    }
                }.awaitAll().filterNotNull()
            }
        } else {
            cachedPages.mapNotNull { pageEntity ->
                decodeFileBounds(pageEntity.filePath)?.let { (w, h) ->
                    PageDimension(
                        pageNumber = pageEntity.pageNumber,
                        width = w,
                        height = h,
                        isWide = w > 0 && h > 0 && w > h,
                    )
                }
            }
        }

        val resolvedLibraryId = cachedSeries?.libraryId ?: libraryId
        val comicInfo = if (!isCachedPdf && !isCachedEpub) {
            cachedArchive?.let { archiveExtractor.readComicInfo(it.filePath).getOrNull() }
        } else {
            null
        }
        val libraryType = libraryDao.getById(serverId, resolvedLibraryId)?.typeValue?.let { LibraryType.fromKavitaInt(it) }
        val detectedReaderMode = detectReadingDirection(
            comicInfo = comicInfo,
            seriesGenresJson = cachedSeries?.genresJson,
            seriesTagsJson = cachedSeries?.tagsJson,
            libraryType = libraryType,
        )

        return ReaderChapterInfo(
            chapterId = chapterId,
            seriesId = resolvedSeriesId,
            volumeId = resolvedVolumeId,
            libraryId = resolvedLibraryId,
            seriesName = cachedSeries?.name ?: cachedDownload?.seriesName.orEmpty(),
            chapterTitle = cachedChapter?.title ?: cachedDownload?.chapterTitle ?: "Chapter $chapterId",
            format = when {
                isCachedEpub -> ContentFormat.EPUB
                isCachedPdf -> ContentFormat.PDF
                else -> cachedSeries?.formatValue?.let { ContentFormat.fromKavitaInt(it) }
                    ?: ContentFormat.ARCHIVE
            },
            pageCount = pageCount,
            pageDimensions = dimensions,
            nextChapterId = nextId,
            prevChapterId = prevId,
            isLocal = false,
            localUri = if (isCachedEpub) cachedArchive.filePath else null,
            detectedReaderMode = detectedReaderMode,
            serverId = serverId,
        )
    }

    private fun detectReadingDirection(
        readingProfile: ReadingProfileDto? = null,
        comicInfo: ComicInfoMetadata? = null,
        seriesGenresJson: String? = null,
        seriesTagsJson: String? = null,
        libraryType: LibraryType? = null,
    ): ReaderMode? = detectReadingDirectionUseCase(
        DetectReadingDirectionUseCase.Input(
            kavitaProfileMode = readingProfile?.toExplicitReaderMode(),
            comicInfoManga = comicInfo?.manga,
            comicInfoFormat = comicInfo?.format,
            comicInfoGenre = comicInfo?.genre,
            comicInfoTags = comicInfo?.tags,
            seriesGenres = seriesGenresJson?.let { decodeStringList(json, it) }.orEmpty(),
            seriesTags = seriesTagsJson?.let { decodeStringList(json, it) }.orEmpty(),
            libraryType = libraryType,
        ),
    )

    private fun ReadingProfileDto.toExplicitReaderMode(): ReaderMode? {
        if (kind == ReadingProfileDto.KIND_DEFAULT) return null
        if (readerMode == ReadingProfileDto.READER_MODE_WEBTOON) return ReaderMode.VERTICAL
        return when (readingDirection) {
            ReadingProfileDto.DIRECTION_RIGHT_TO_LEFT -> ReaderMode.RTL
            ReadingProfileDto.DIRECTION_LEFT_TO_RIGHT -> ReaderMode.LTR
            else -> null
        }
    }

    private suspend fun getChapterArchiveEntries(
        serverId: String,
        chapterId: Int,
        filePath: String,
    ): List<ArchivePageEntry>? {
        val key = serverId to chapterId
        val cached = cacheMutex.withLock { chapterArchiveEntriesCache[key] }
        if (cached != null && cached.first == filePath) {
            return cached.second
        }
        val listed = archiveExtractor.listPages(filePath).getOrNull() ?: return null
        cacheMutex.withLock { chapterArchiveEntriesCache[key] = filePath to listed }
        return listed
    }

    private fun decodeFileBounds(path: String): Pair<Int, Int>? = runCatching {
        fileSystem.source(path.toPath()).buffer().use { source ->
            imageBoundsDecoder.decodeBounds(source)
        }
    }.getOrNull()

    private data class Quad<A, B, C, D>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
    )

    private companion object {
        private const val CACHED_EPUB_PROGRESS_SYNC_TIMEOUT_MS = 500L
    }
}
