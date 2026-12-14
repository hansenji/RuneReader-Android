package dev.vikingsen.runereader.core.network.dto

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
data class ServerInfoSlimDto(
    val installId: String? = null,
    val kavitaVersion: String? = null,
    val isDocker: Boolean = false,
    val firstInstallVersion: String? = null,
)

@Serializable
data class LoginRequest(
    val username: String,
    val password: String,
    val apiKey: String = "",
)

@Serializable
data class UserDto(
    val username: String,
    val email: String? = null,
    val token: String,
    val refreshToken: String,
    val apiKey: String,
    val kavitaVersion: String? = null,
    @Transient val resolvedBaseUrl: String? = null,
)

@Serializable
data class RefreshTokenRequest(
    val token: String,
    val refreshToken: String,
)

@Serializable
data class TokenRefreshResponse(
    val token: String,
    val refreshToken: String,
)

@Serializable
data class LibraryDto(
    val id: Int,
    val name: String,
    val type: Int,
    val coverImage: String? = null,
)

object KavitaFilterConstants {
    const val COMBINATION_AND = 0
    const val COMBINATION_OR = 1

    const val COMPARISON_EQUAL = 0
    const val COMPARISON_GREATER_THAN = 1
    const val COMPARISON_GREATER_THAN_EQUAL = 2
    const val COMPARISON_LESS_THAN = 3
    const val COMPARISON_LESS_THAN_EQUAL = 4
    const val COMPARISON_CONTAINS = 5
    const val COMPARISON_MUST_CONTAINS = 6
    const val COMPARISON_MATCHES = 7
    const val COMPARISON_NOT_CONTAINS = 8

    const val FIELD_SUMMARY = 0
    const val FIELD_SERIES_NAME = 1
    const val FIELD_COLLECTION_TAGS = 7
    const val FIELD_LIBRARIES = 19
    const val FIELD_READ_PROGRESS = 20
}

@Serializable
data class FilterV2Dto(
    val id: Int = 0,
    val name: String? = null,
    val statements: List<FilterStatementDto> = emptyList(),
    val combination: Int = KavitaFilterConstants.COMBINATION_AND,
    val sortOptions: SortOptionsDto = SortOptionsDto(),
    val limitTo: Int = 0,
)

@Serializable
data class FilterStatementDto(
    val comparison: Int,
    val field: Int,
    val value: String,
)

@Serializable
data class SortOptionsDto(
    val sortField: Int = 1,
    val isAscending: Boolean = true,
)

@Serializable
data class PaginationHeader(
    val currentPage: Int,
    val itemsPerPage: Int,
    val totalItems: Int,
    val totalPages: Int,
)

data class PagedSeriesResponse(
    val items: List<SeriesDto>,
    val pagination: PaginationHeader,
)

@Serializable
data class SeriesDto(
    val id: Int,
    val name: String,
    val originalName: String? = null,
    val localizedName: String? = null,
    val sortName: String? = null,
    val pages: Int = 0,
    val pagesRead: Int = 0,
    val libraryId: Int = 0,
    val libraryName: String? = null,
    val format: Int = 2,
    val created: String? = null,
    val lastModifiedUtc: String? = null,
    val lastChapterAdded: String? = null,
    val lastChapterAddedUtc: String? = null,
    val minHoursToRead: Int = 0,
    val maxHoursToRead: Int = 0,
    val avgHoursToRead: Double = 0.0,
    val coverImage: String? = null,
    val summary: String? = null,
    val publicationStatus: Int = 0,
    val wantToRead: Boolean = false,
)

@Serializable
data class RecentlyUpdatedSeriesDto(
    val id: Int = 0,
    val seriesId: Int = 0,
    val seriesName: String = "",
    val localizedSeriesName: String? = null,
    val libraryId: Int = 0,
    val libraryType: Int = 0,
    val format: Int = 2,
    val created: String? = null,
    val chapterId: Int = 0,
    val volumeId: Int = 0,
    val count: Int = 0,
)

@Serializable
data class GenreTagDto(
    val id: Int = 0,
    val title: String = "",
)

@Serializable
data class TagDto(
    val id: Int = 0,
    val title: String = "",
)

@Serializable
data class PersonDto(
    val id: Int = 0,
    val name: String = "",
    val role: Int = 0,
)

@Serializable
data class SeriesMetadataDto(
    val id: Int = 0,
    val seriesId: Int = 0,
    val summary: String? = null,
    val releaseYear: Int = 0,
    val genres: List<GenreTagDto> = emptyList(),
    val tags: List<TagDto> = emptyList(),
    val writers: List<PersonDto> = emptyList(),
    val publicationStatus: Int = 0,
)

@Serializable
data class MangaFileDto(
    val id: Int = 0,
    val filePath: String = "",
    val pages: Int = 0,
    val format: Int = 2,
)

@Serializable
data class ChapterDto(
    val id: Int,
    val volumeId: Int = 0,
    val seriesId: Int = 0,
    val number: String = "0",
    val minNumber: Float = 0f,
    val maxNumber: Float = 0f,
    val range: String = "",
    val title: String = "",
    val titleName: String? = null,
    val pages: Int = 0,
    val pagesRead: Int = 0,
    val isSpecial: Boolean = false,
    val files: List<MangaFileDto> = emptyList(),
    val lastReadingProgressUtc: String? = null,
    val lastReadingProgress: String? = null,
)

@Serializable
data class VolumeDto(
    val id: Int,
    val number: Int = 0,
    val minNumber: Float = 0f,
    val maxNumber: Float = 0f,
    val name: String = "",
    val pages: Int = 0,
    val pagesRead: Int = 0,
    val seriesId: Int = 0,
    val chapters: List<ChapterDto> = emptyList(),
)

@Serializable
data class SeriesDetailDto(
    val volumes: List<VolumeDto> = emptyList(),
    val chapters: List<ChapterDto> = emptyList(),
    val specials: List<ChapterDto> = emptyList(),
    val storylineChapters: List<ChapterDto> = emptyList(),
)

@Serializable
data class WantToReadRequest(
    val seriesIds: List<Int>,
)

@Serializable
data class AppUserCollectionDto(
    val id: Int,
    val title: String,
    val summary: String? = null,
    val coverImage: String? = null,
    val promoted: Boolean = false,
    val itemCount: Int = 0,
    val seriesCount: Int = 0,
) {
    val effectiveSeriesCount: Int
        get() = if (seriesCount != 0) seriesCount else itemCount
}

@Serializable
data class ReadingListDto(
    val id: Int,
    val title: String,
    val summary: String? = null,
    val promoted: Boolean = false,
    val itemCount: Int = 0,
)

@Serializable
data class ReadingListItemDto(
    val id: Int,
    val readingListId: Int = 0,
    val seriesId: Int,
    val seriesName: String = "",
    val volumeId: Int = 0,
    val volumeNumber: String? = null,
    val chapterId: Int,
    val chapterNumber: String? = null,
    val title: String? = null,
    val order: Int = 0,
    val sortOrder: Int = 0,
) {
    val effectiveSortOrder: Int
        get() = if (sortOrder != 0) sortOrder else order
}

@Serializable
data class FileDimensionDto(
    val width: Int,
    val height: Int,
    val pageNumber: Int,
    val isWide: Boolean = false,
)

@Serializable
data class ChapterInfoDto(
    val chapterNumber: String = "",
    val volumeNumber: String = "",
    val volumeId: Int = 0,
    val seriesName: String = "",
    val seriesFormat: Int = 2,
    val seriesId: Int = 0,
    val libraryId: Int = 0,
    val libraryType: Int? = null,
    val chapterTitle: String = "",
    val pages: Int = 0,
    val fileName: String = "",
    val isSpecial: Boolean = false,
    val pageDimensions: List<FileDimensionDto>? = null,
    val doublePairs: Map<String, Int>? = null,
)

@Serializable
data class ProgressDto(
    val chapterId: Int,
    val pageNum: Int,
    val volumeId: Int = 0,
    val seriesId: Int = 0,
    val libraryId: Int = 0,
    val bookScrollId: String? = null,
    val lastModifiedUtc: String? = null,
)

@Serializable
data class MarkReadDto(
    val seriesId: Int,
)

@Serializable
data class MarkMultipleDto(
    val seriesId: Int,
    val volumeIds: List<Int> = emptyList(),
    val chapterIds: List<Int> = emptyList(),
)

@Serializable
data class ReadingProfileDto(
    val id: Int = 0,
    val name: String = "",
    val kind: Int = KIND_DEFAULT,
    val readingDirection: Int = DIRECTION_LEFT_TO_RIGHT,
    val readerMode: Int = READER_MODE_LEFT_RIGHT,
) {
    companion object {
        const val KIND_DEFAULT = 0
        const val KIND_USER = 1
        const val KIND_IMPLICIT = 2

        const val DIRECTION_LEFT_TO_RIGHT = 0
        const val DIRECTION_RIGHT_TO_LEFT = 1

        const val READER_MODE_LEFT_RIGHT = 0
        const val READER_MODE_UP_DOWN = 1
        const val READER_MODE_WEBTOON = 2
    }
}
