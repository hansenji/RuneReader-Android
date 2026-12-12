package dev.vikingsen.runereader.core.model

data class Library(
    val id: Int,
    val name: String,
    val type: LibraryType,
    val coverImage: KavitaImage? = null,
    val serverId: String = DEFAULT_LEGACY_SERVER_ID,
)

data class Series(
    val id: Int,
    val libraryId: Int,
    val libraryName: String? = null,
    val name: String,
    val localizedName: String? = null,
    val sortName: String? = null,
    val summary: String? = null,
    val format: ContentFormat,
    val pages: Int,
    val pagesRead: Int,
    val minNumber: Float = 0f,
    val maxNumber: Float = 0f,
    val publicationStatus: Int = 0,
    val genres: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val writers: List<String> = emptyList(),
    val isWantToRead: Boolean = false,
    val downloadStatus: DownloadStatus = DownloadStatus.NOT_DOWNLOADED,
    val lastModifiedEpochMs: Long = 0L,
    val serverId: String = DEFAULT_LEGACY_SERVER_ID,
)

data class Volume(
    val id: Int,
    val seriesId: Int,
    val number: Int,
    val minNumber: Float,
    val maxNumber: Float,
    val name: String,
    val pages: Int,
    val pagesRead: Int,
    val chapters: List<Chapter> = emptyList(),
    val downloadStatus: DownloadStatus = DownloadStatus.NOT_DOWNLOADED,
    val serverId: String = DEFAULT_LEGACY_SERVER_ID,
)

data class Chapter(
    val id: Int,
    val volumeId: Int,
    val seriesId: Int,
    val number: String,
    val minNumber: Float,
    val maxNumber: Float,
    val range: String,
    val title: String,
    val pages: Int,
    val pagesRead: Int,
    val isSpecial: Boolean,
    val fileCount: Int = 1,
    val lastReadingProgressUtcEpochMs: Long = 0L,
    val downloadStatus: DownloadStatus = DownloadStatus.NOT_DOWNLOADED,
    val downloadedPages: Int = 0,
    val serverId: String = DEFAULT_LEGACY_SERVER_ID,
)

data class Collection(
    val id: Int,
    val title: String,
    val summary: String? = null,
    val seriesCount: Int,
    val promoted: Boolean,
    val serverId: String = DEFAULT_LEGACY_SERVER_ID,
)

data class ReadingList(
    val id: Int,
    val title: String,
    val summary: String? = null,
    val itemCount: Int,
    val promoted: Boolean,
    val serverId: String = DEFAULT_LEGACY_SERVER_ID,
)

data class ReadingListItem(
    val id: Int,
    val readingListId: Int,
    val seriesId: Int,
    val seriesName: String,
    val volumeId: Int,
    val volumeNumber: String? = null,
    val chapterId: Int,
    val chapterNumber: String? = null,
    val title: String? = null,
    val sortOrder: Int,
    val serverId: String = DEFAULT_LEGACY_SERVER_ID,
)
