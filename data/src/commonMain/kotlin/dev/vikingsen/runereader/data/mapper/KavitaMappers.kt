package dev.vikingsen.runereader.data.mapper

import dev.vikingsen.runereader.core.database.entity.ChapterDownloadEntity
import dev.vikingsen.runereader.core.database.entity.ChapterEntity
import dev.vikingsen.runereader.core.database.entity.CollectionEntity
import dev.vikingsen.runereader.core.database.entity.LibraryEntity
import dev.vikingsen.runereader.core.database.entity.LocalComicEntity
import dev.vikingsen.runereader.core.database.entity.ReadingListEntity
import dev.vikingsen.runereader.core.database.entity.ReadingListItemEntity
import dev.vikingsen.runereader.core.database.entity.ReadingProgressEntity
import dev.vikingsen.runereader.core.database.entity.SeriesEntity
import dev.vikingsen.runereader.core.database.entity.SeriesReaderOverrideEntity
import dev.vikingsen.runereader.core.database.entity.VolumeEntity
import dev.vikingsen.runereader.core.model.Chapter
import dev.vikingsen.runereader.core.model.Collection
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.FitMode
import dev.vikingsen.runereader.core.model.GuidedViewMode
import dev.vikingsen.runereader.core.model.Library
import dev.vikingsen.runereader.core.model.LibraryType
import dev.vikingsen.runereader.core.model.LocalComic
import dev.vikingsen.runereader.core.model.PageDimension
import dev.vikingsen.runereader.core.model.ReaderChapterInfo
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.model.ReadingList
import dev.vikingsen.runereader.core.model.ReadingListItem
import dev.vikingsen.runereader.core.model.ReadingProgress
import dev.vikingsen.runereader.core.model.Series
import dev.vikingsen.runereader.core.model.SeriesReaderOverride
import dev.vikingsen.runereader.core.model.Volume
import dev.vikingsen.runereader.core.network.dto.AppUserCollectionDto
import dev.vikingsen.runereader.core.network.dto.ChapterDto
import dev.vikingsen.runereader.core.network.dto.ChapterInfoDto
import dev.vikingsen.runereader.core.network.dto.LibraryDto
import dev.vikingsen.runereader.core.network.dto.ReadingListDto
import dev.vikingsen.runereader.core.network.dto.ReadingListItemDto
import dev.vikingsen.runereader.core.network.dto.SeriesDto
import dev.vikingsen.runereader.core.network.dto.SeriesMetadataDto
import dev.vikingsen.runereader.core.network.dto.VolumeDto
import kotlinx.serialization.json.Json
import kotlin.time.Instant

internal fun parseKavitaIsoEpochMs(raw: String?): Long {
    if (raw.isNullOrBlank()) return 0L
    val trimmed = raw.trim()
    return runCatching { Instant.parse(trimmed).toEpochMilliseconds() }
        .recoverCatching { Instant.parse("${trimmed}Z").toEpochMilliseconds() }
        .getOrDefault(0L)
}

internal fun LibraryDto.toEntity(serverId: String): LibraryEntity = LibraryEntity(
    serverId = serverId,
    id = id,
    name = name,
    typeValue = type,
)

internal fun LibraryEntity.toDomain(): Library = Library(
    id = id,
    name = name,
    type = LibraryType.fromKavitaInt(typeValue),
    coverImage = null,
    serverId = serverId,
)

internal fun SeriesDto.toEntity(
    serverId: String,
    metadata: SeriesMetadataDto? = null,
    json: Json,
    sortIndex: Int = 0,
    existing: SeriesEntity? = null,
): SeriesEntity {
    val genresJson = metadata?.genres?.map { it.title }?.filter { it.isNotBlank() }
        ?.let { json.encodeToString(it) }
        ?: existing?.genresJson
        ?: "[]"
    val tagsJson = metadata?.tags?.map { it.title }?.filter { it.isNotBlank() }
        ?.let { json.encodeToString(it) }
        ?: existing?.tagsJson
        ?: "[]"
    val writersJson = metadata?.writers?.map { it.name }?.filter { it.isNotBlank() }
        ?.let { json.encodeToString(it) }
        ?: existing?.writersJson
        ?: "[]"

    val resolvedSummary = metadata?.summary?.takeIf { it.isNotBlank() }
        ?: summary?.takeIf { it.isNotBlank() }
        ?: existing?.summary

    val modifiedMs = listOf(lastModifiedUtc, lastChapterAddedUtc, lastChapterAdded, created)
        .firstNotNullOfOrNull { candidate ->
            parseKavitaIsoEpochMs(candidate).takeIf { it > 0L }
        }
        ?: existing?.lastModifiedEpochMs
        ?: 0L

    return SeriesEntity(
        serverId = serverId,
        id = id,
        libraryId = libraryId,
        libraryName = libraryName ?: existing?.libraryName,
        name = name,
        localizedName = localizedName ?: existing?.localizedName,
        sortName = sortName ?: existing?.sortName,
        summary = resolvedSummary,
        formatValue = format,
        pages = pages,
        pagesRead = pagesRead,
        minNumber = existing?.minNumber ?: 0f,
        maxNumber = existing?.maxNumber ?: 0f,
        publicationStatus = metadata?.publicationStatus ?: publicationStatus,
        genresJson = genresJson,
        tagsJson = tagsJson,
        writersJson = writersJson,
        isWantToRead = wantToRead,
        lastModifiedEpochMs = modifiedMs,
        sortIndex = sortIndex,
    )
}

internal fun SeriesEntity.toDomain(
    json: Json,
    downloadStatus: DownloadStatus = DownloadStatus.NOT_DOWNLOADED,
): Series = Series(
    id = id,
    libraryId = libraryId,
    libraryName = libraryName,
    name = name,
    localizedName = localizedName,
    sortName = sortName,
    summary = summary,
    format = ContentFormat.fromKavitaInt(formatValue),
    pages = pages,
    pagesRead = pagesRead,
    minNumber = minNumber,
    maxNumber = maxNumber,
    publicationStatus = publicationStatus,
    genres = decodeStringList(json, genresJson),
    tags = decodeStringList(json, tagsJson),
    writers = decodeStringList(json, writersJson),
    isWantToRead = isWantToRead,
    downloadStatus = downloadStatus,
    lastModifiedEpochMs = lastModifiedEpochMs,
    serverId = serverId,
)

internal fun VolumeDto.toEntity(serverId: String, fallbackSeriesId: Int): VolumeEntity = VolumeEntity(
    serverId = serverId,
    id = id,
    seriesId = if (seriesId != 0) seriesId else fallbackSeriesId,
    number = number,
    minNumber = minNumber,
    maxNumber = maxNumber,
    name = name,
    pages = pages,
    pagesRead = pagesRead,
)

internal fun VolumeEntity.toDomain(
    chapters: List<Chapter>,
    downloadStatus: DownloadStatus = aggregateDownloadStatus(chapters.map { it.downloadStatus }),
): Volume = Volume(
    id = id,
    seriesId = seriesId,
    number = number,
    minNumber = minNumber,
    maxNumber = maxNumber,
    name = name,
    pages = pages,
    pagesRead = pagesRead,
    chapters = chapters,
    downloadStatus = downloadStatus,
    serverId = serverId,
)

internal fun ChapterDto.toEntity(
    serverId: String,
    fallbackVolumeId: Int,
    fallbackSeriesId: Int,
): ChapterEntity = ChapterEntity(
    serverId = serverId,
    id = id,
    volumeId = if (volumeId != 0) volumeId else fallbackVolumeId,
    seriesId = if (seriesId != 0) seriesId else fallbackSeriesId,
    number = number,
    minNumber = minNumber,
    maxNumber = maxNumber,
    range = range,
    title = titleName?.takeIf { it.isNotBlank() } ?: title,
    pages = pages,
    pagesRead = pagesRead,
    isSpecial = isSpecial,
    fileCount = files.size.coerceAtLeast(1),
    lastReadingProgressUtcEpochMs = listOf(lastReadingProgressUtc, lastReadingProgress)
        .firstNotNullOfOrNull { parseKavitaIsoEpochMs(it).takeIf { ms -> ms > 0L } }
        ?: 0L,
)

internal fun ChapterEntity.toDomain(
    downloadStatus: DownloadStatus = DownloadStatus.NOT_DOWNLOADED,
    downloadedPages: Int = 0,
): Chapter = Chapter(
    id = id,
    volumeId = volumeId,
    seriesId = seriesId,
    number = number,
    minNumber = minNumber,
    maxNumber = maxNumber,
    range = range,
    title = title,
    pages = pages,
    pagesRead = pagesRead,
    isSpecial = isSpecial,
    fileCount = fileCount,
    lastReadingProgressUtcEpochMs = lastReadingProgressUtcEpochMs,
    downloadStatus = downloadStatus,
    downloadedPages = downloadedPages,
    serverId = serverId,
)

internal fun ChapterDownloadEntity?.toDownloadStatus(): DownloadStatus =
    this?.let { runCatching { DownloadStatus.valueOf(it.statusValue) }.getOrNull() }
        ?: DownloadStatus.NOT_DOWNLOADED

internal fun aggregateDownloadStatus(statuses: List<DownloadStatus>): DownloadStatus {
    if (statuses.isEmpty()) return DownloadStatus.NOT_DOWNLOADED
    return when {
        statuses.any { it == DownloadStatus.DOWNLOADING } -> DownloadStatus.DOWNLOADING
        statuses.any { it == DownloadStatus.QUEUED } -> DownloadStatus.QUEUED
        statuses.all { it == DownloadStatus.DOWNLOADED } -> DownloadStatus.DOWNLOADED
        statuses.any { it == DownloadStatus.FAILED } -> DownloadStatus.FAILED
        else -> DownloadStatus.NOT_DOWNLOADED
    }
}

internal fun AppUserCollectionDto.toEntity(serverId: String, sortIndex: Int): CollectionEntity = CollectionEntity(
    serverId = serverId,
    id = id,
    title = title,
    summary = summary,
    seriesCount = effectiveSeriesCount,
    promoted = promoted,
    sortIndex = sortIndex,
)

internal fun CollectionEntity.toDomain(): Collection = Collection(
    id = id,
    title = title,
    summary = summary,
    seriesCount = seriesCount,
    promoted = promoted,
    serverId = serverId,
)

internal fun ReadingListDto.toEntity(serverId: String, sortIndex: Int): ReadingListEntity = ReadingListEntity(
    serverId = serverId,
    id = id,
    title = title,
    summary = summary,
    itemCount = itemCount,
    promoted = promoted,
    sortIndex = sortIndex,
)

internal fun ReadingListEntity.toDomain(): ReadingList = ReadingList(
    id = id,
    title = title,
    summary = summary,
    itemCount = itemCount,
    promoted = promoted,
    serverId = serverId,
)

internal fun ReadingListItemDto.toEntity(serverId: String, fallbackReadingListId: Int): ReadingListItemEntity = ReadingListItemEntity(
    serverId = serverId,
    id = id,
    readingListId = if (readingListId != 0) readingListId else fallbackReadingListId,
    seriesId = seriesId,
    seriesName = seriesName,
    volumeId = volumeId,
    volumeNumber = volumeNumber,
    chapterId = chapterId,
    chapterNumber = chapterNumber,
    title = title,
    sortOrder = effectiveSortOrder,
)

internal fun ReadingListItemEntity.toDomain(): ReadingListItem = ReadingListItem(
    id = id,
    readingListId = readingListId,
    seriesId = seriesId,
    seriesName = seriesName,
    volumeId = volumeId,
    volumeNumber = volumeNumber,
    chapterId = chapterId,
    chapterNumber = chapterNumber,
    title = title,
    sortOrder = sortOrder,
    serverId = serverId,
)

internal fun ReadingProgressEntity.toDomain(): ReadingProgress = ReadingProgress(
    id = id,
    serverId = serverId,
    chapterId = chapterId,
    localComicId = localComicId,
    seriesId = seriesId,
    volumeId = volumeId,
    libraryId = libraryId,
    pageNum = pageNum,
    totalPages = totalPages,
    locator = locator,
    updatedAtEpochMs = updatedAtEpochMs,
    isDirty = isDirty,
    isCompleted = isCompleted,
)

internal fun ReadingProgress.toEntity(
    isDirtyOverride: Boolean = isDirty,
    updatedAtOverride: Long = updatedAtEpochMs,
): ReadingProgressEntity {
    val resolvedServerId = if (chapterId != null) serverId ?: DEFAULT_LEGACY_SERVER_ID else null
    val resolvedId = when {
        id.isNotBlank() -> id
        chapterId != null -> ReadingProgressEntity.kavitaKey(resolvedServerId!!, chapterId!!)
        localComicId != null -> ReadingProgressEntity.localKey(localComicId!!)
        else -> error("ReadingProgress requires either chapterId or localComicId")
    }
    return ReadingProgressEntity(
        id = resolvedId,
        serverId = resolvedServerId,
        chapterId = chapterId,
        localComicId = localComicId,
        seriesId = seriesId,
        volumeId = volumeId,
        libraryId = libraryId,
        pageNum = pageNum,
        totalPages = totalPages,
        locator = locator,
        updatedAtEpochMs = updatedAtOverride,
        isDirty = isDirtyOverride,
        isCompleted = isCompleted,
    )
}

internal fun LocalComicEntity.toDomain(currentPage: Int = 0): LocalComic = LocalComic(
    id = id,
    uri = uri,
    title = title,
    pageCount = pageCount,
    coverCachePath = coverCachePath,
    lastOpenedAtEpochMs = lastOpenedAtEpochMs,
    createdAtEpochMs = createdAtEpochMs,
    currentPage = currentPage,
    kosyncHash = kosyncHash,
    sourceOpdsCatalogId = sourceOpdsCatalogId,
)

internal fun SeriesReaderOverrideEntity.toDomain(): SeriesReaderOverride = SeriesReaderOverride(
    id = id,
    serverId = serverId,
    seriesId = seriesId,
    localComicId = localComicId,
    readerMode = readerModeValue?.let { raw -> runCatching { ReaderMode.valueOf(raw) }.getOrNull() },
    fitMode = fitModeValue?.let { raw -> runCatching { FitMode.valueOf(raw) }.getOrNull() },
    doublePageMode = doublePageModeValue?.let { raw -> runCatching { DoublePageMode.valueOf(raw) }.getOrNull() },
    coverOffsetEnabled = coverOffsetEnabled,
    guidedViewMode = guidedViewModeValue?.let { raw -> runCatching { GuidedViewMode.valueOf(raw) }.getOrNull() },
    updatedAtEpochMs = updatedAtEpochMs,
)

internal fun SeriesReaderOverride.toEntity(
    updatedAtOverride: Long = updatedAtEpochMs,
): SeriesReaderOverrideEntity {
    val resolvedServerId = if (seriesId != null) serverId ?: DEFAULT_LEGACY_SERVER_ID else null
    val resolvedId = when {
        id.isNotBlank() -> id
        seriesId != null -> SeriesReaderOverrideEntity.kavitaKey(resolvedServerId!!, seriesId!!)
        localComicId != null -> SeriesReaderOverrideEntity.localKey(localComicId!!)
        else -> error("SeriesReaderOverride requires either seriesId or localComicId")
    }
    return SeriesReaderOverrideEntity(
        id = resolvedId,
        serverId = resolvedServerId,
        seriesId = seriesId,
        localComicId = localComicId,
        readerModeValue = readerMode?.name,
        fitModeValue = fitMode?.name,
        doublePageModeValue = doublePageMode?.name,
        coverOffsetEnabled = coverOffsetEnabled,
        guidedViewModeValue = guidedViewMode?.name,
        updatedAtEpochMs = updatedAtOverride,
    )
}

internal fun ChapterInfoDto.toDomain(
    serverId: String,
    chapterId: Int,
    fallbackSeriesId: Int,
    fallbackVolumeId: Int,
    fallbackLibraryId: Int,
    nextChapterId: Int?,
    prevChapterId: Int?,
    detectedReaderMode: ReaderMode? = null,
): ReaderChapterInfo = ReaderChapterInfo(
    chapterId = chapterId,
    seriesId = if (seriesId != 0) seriesId else fallbackSeriesId,
    volumeId = if (volumeId != 0) volumeId else fallbackVolumeId,
    libraryId = if (libraryId != 0) libraryId else fallbackLibraryId,
    seriesName = seriesName,
    chapterTitle = chapterTitle.ifBlank { fileName },
    format = ContentFormat.fromKavitaInt(seriesFormat),
    pageCount = pages,
    pageDimensions = pageDimensions.orEmpty().map {
        PageDimension(
            pageNumber = it.pageNumber,
            width = it.width,
            height = it.height,
            isWide = it.isWide,
        )
    },
    nextChapterId = nextChapterId,
    prevChapterId = prevChapterId,
    isLocal = false,
    doublePairs = doublePairs.orEmpty(),
    detectedReaderMode = detectedReaderMode,
    serverId = serverId,
)

internal fun decodeStringList(json: Json, raw: String): List<String> =
    if (raw.isBlank() || raw == "[]") {
        emptyList()
    } else {
        runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }
