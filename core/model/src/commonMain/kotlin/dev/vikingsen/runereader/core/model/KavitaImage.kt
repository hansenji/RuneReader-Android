package dev.vikingsen.runereader.core.model

sealed interface KavitaImage {
    val serverId: String
    val cacheId: String

    data class SeriesCover(
        val seriesId: Int,
        override val serverId: String,
    ) : KavitaImage {
        override val cacheId: String = "series_$seriesId"
    }

    data class VolumeCover(
        val volumeId: Int,
        override val serverId: String,
    ) : KavitaImage {
        override val cacheId: String = "volume_$volumeId"
    }

    data class ChapterCover(
        val chapterId: Int,
        override val serverId: String,
    ) : KavitaImage {
        override val cacheId: String = "chapter_$chapterId"
    }

    data class CollectionCover(
        val collectionId: Int,
        override val serverId: String,
    ) : KavitaImage {
        override val cacheId: String = "collection_$collectionId"
    }

    data class ReadingListCover(
        val readingListId: Int,
        override val serverId: String,
    ) : KavitaImage {
        override val cacheId: String = "readinglist_$readingListId"
    }

    data class ReaderPage(
        val chapterId: Int,
        val page: Int,
        override val serverId: String,
    ) : KavitaImage {
        override val cacheId: String = "page_${chapterId}_$page"
    }

    data class ReaderThumbnail(
        val chapterId: Int,
        val page: Int,
        override val serverId: String,
    ) : KavitaImage {
        override val cacheId: String = "thumb_${chapterId}_$page"
    }
}
