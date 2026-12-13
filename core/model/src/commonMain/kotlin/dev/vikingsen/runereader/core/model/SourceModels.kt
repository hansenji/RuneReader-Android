package dev.vikingsen.runereader.core.model

/**
 * Stable source identifier prefixes for [ContentSource] instances.
 */
object ContentSourceIds {
    const val LOCAL: String = "local"
    private const val KAVITA_PREFIX = "kavita:"
    private const val OPDS_PREFIX = "opds:"

    fun kavita(serverId: String): String = "$KAVITA_PREFIX$serverId"

    fun opds(catalogId: String): String = "$OPDS_PREFIX$catalogId"

    fun parseKavitaServerId(sourceId: String): String? =
        if (sourceId.startsWith(KAVITA_PREFIX)) sourceId.removePrefix(KAVITA_PREFIX) else null

    fun parseOpdsCatalogId(sourceId: String): String? =
        if (sourceId.startsWith(OPDS_PREFIX)) sourceId.removePrefix(OPDS_PREFIX) else null
}

/**
 * Unified representation of a content source in Rune Reader:
 * a Kavita server profile, an OPDS catalog, or local device files.
 */
sealed interface ContentSource {
    val id: String
    val displayName: String
    val subtitle: String?

    data class Kavita(
        val profile: ServerProfile,
    ) : ContentSource {
        override val id: String = ContentSourceIds.kavita(profile.id)
        override val displayName: String = profile.name
        override val subtitle: String = profile.username
        val serverId: String get() = profile.id
    }

    data class Opds(
        val profile: OpdsCatalogProfile,
    ) : ContentSource {
        override val id: String = ContentSourceIds.opds(profile.id)
        override val displayName: String = profile.name
        override val subtitle: String? = profile.username ?: profile.catalogUrl
        val catalogId: String get() = profile.id
    }

    data object Local : ContentSource {
        override val id: String = ContentSourceIds.LOCAL
        override val displayName: String = "Local & Downloads"
        override val subtitle: String? = null
    }
}

/**
 * Unified target identifier for opening or tracking reading state in [ReaderRepository].
 */
sealed interface ReaderTarget {
    val sourceId: String

    data class KavitaChapter(
        val serverId: String,
        val chapterId: Int,
        val seriesId: Int,
        val volumeId: Int,
        val libraryId: Int,
    ) : ReaderTarget {
        override val sourceId: String = ContentSourceIds.kavita(serverId)
    }

    data class LocalComic(
        val localComicId: Long,
        val sourceOpdsCatalogId: String? = null,
    ) : ReaderTarget {
        override val sourceId: String = sourceOpdsCatalogId
            ?.let(ContentSourceIds::opds)
            ?: ContentSourceIds.LOCAL
    }
}

/**
 * Unified "Continue Reading" item combining Kavita On Deck series and in-progress Local/OPDS books.
 */
sealed interface ContinueReadingItem {
    val key: String
    val sourceId: String
    val sourceLabel: String?
    val title: String
    val progressFraction: Float

    data class KavitaSeries(
        val series: Series,
        val isDownloaded: Boolean,
        override val sourceLabel: String? = null,
    ) : ContinueReadingItem {
        override val key: String = "kavita_${series.serverId}_${series.id}"
        override val sourceId: String = ContentSourceIds.kavita(series.serverId)
        override val title: String = series.name
        override val progressFraction: Float =
            if (series.pages > 0) (series.pagesRead.toFloat() / series.pages.toFloat()).coerceIn(0f, 1f) else 0f
    }

    data class LocalBook(
        val comic: LocalComic,
        override val sourceLabel: String? = null,
    ) : ContinueReadingItem {
        override val key: String = "local_${comic.id}"
        override val sourceId: String = comic.sourceOpdsCatalogId
            ?.let(ContentSourceIds::opds)
            ?: ContentSourceIds.LOCAL
        override val title: String = comic.title
        override val progressFraction: Float =
            if (comic.pageCount > 0) ((comic.currentPage + 1).toFloat() / comic.pageCount.toFloat()).coerceIn(0f, 1f) else 0f
    }
}

/**
 * Kind of download represented by a [SourceDownloadItem].
 */
enum class SourceDownloadKind {
    KAVITA_CHAPTER,
    OPDS_ACQUISITION,
}

/**
 * Unified representation of a download task across Kavita pinned chapters and OPDS acquisitions.
 */
data class SourceDownloadItem(
    val id: String,
    val kind: SourceDownloadKind,
    val sourceId: String,
    val sourceName: String,
    val title: String,
    val subtitle: String = "",
    val format: ContentFormat? = null,
    val status: DownloadStatus,
    val progressFraction: Float? = null,
    val totalBytes: Long = 0L,
    val localComicId: Long? = null,
    val acquisitionHref: String? = null,
    val errorMessage: String? = null,
    val updatedAtEpochMs: Long = 0L,
)
