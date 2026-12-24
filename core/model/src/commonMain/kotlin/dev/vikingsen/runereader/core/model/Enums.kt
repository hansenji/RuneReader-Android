package dev.vikingsen.runereader.core.model

enum class ContentFormat(val kavitaValue: Int) {
    IMAGE(0),
    ARCHIVE(1),
    UNKNOWN(2),
    EPUB(3),
    PDF(4),
    ;

    val isComicReadable: Boolean
        get() = this == IMAGE || this == ARCHIVE || this == PDF || this == EPUB

    val isEpub: Boolean
        get() = this == EPUB

    companion object {
        fun fromKavitaInt(value: Int): ContentFormat =
            entries.firstOrNull { it.kavitaValue == value } ?: UNKNOWN
    }
}

enum class LibraryType(val kavitaValue: Int) {
    MANGA(0),
    COMIC(1),
    BOOK(2),
    IMAGE(3),
    LIGHT_NOVEL(4),
    COMIC_VINE(5),
    UNKNOWN(-1),
    ;

    companion object {
        fun fromKavitaInt(value: Int): LibraryType =
            entries.firstOrNull { it.kavitaValue == value } ?: UNKNOWN
    }
}

enum class ReaderMode {
    LTR,
    RTL,
    VERTICAL,
}

enum class DoublePageMode {
    AUTO,
    ALWAYS,
    OFF,
}

enum class GuidedViewMode {
    OFF,
    PANEL,
}

enum class FitMode {
    SCREEN,
    WIDTH,
    HEIGHT,
}

enum class ReaderBackground {
    PURE_BLACK,
    DARK_BG,
}

enum class ReaderScreenTimeout(val timeoutMs: Long?) {
    SYSTEM_DEFAULT(null),
    TWO_MINUTES(2 * 60_000L),
    FIVE_MINUTES(5 * 60_000L),
    TEN_MINUTES(10 * 60_000L),
    NEVER(null),
}

enum class PrefetchScope {
    ACTIVE_CHAPTER,
    NEXT_CHAPTER,
    CURRENT_VOLUME,
}

enum class DownloadStatus {
    NOT_DOWNLOADED,
    QUEUED,
    DOWNLOADING,
    DOWNLOADED,
    FAILED,
}

enum class SeriesSortField(val kavitaValue: Int) {
    SORT_NAME(1),
    CREATED_DATE(2),
    LAST_MODIFIED_DATE(3),
    LAST_CHAPTER_ADDED(4),
    TIME_TO_READ(5),
    RELEASE_YEAR(6),
    READ_PROGRESS(7),
    ;

    companion object {
        fun fromKavitaInt(value: Int): SeriesSortField =
            entries.firstOrNull { it.kavitaValue == value } ?: SORT_NAME
    }
}

enum class ReadStatusFilter {
    ALL,
    UNREAD,
    IN_PROGRESS,
    COMPLETED,
}

enum class EpubFontFamily {
    SERIF,
    SANS_SERIF,
    MONOSPACE,
}

enum class EpubTheme {
    LIGHT,
    SEPIA,
    DARK,
    OLED_BLACK,
}

enum class EpubTextAlign {
    START,
    JUSTIFY,
}

enum class EpubLayoutMode {
    PAGINATED,
    SCROLL,
}

enum class ReaderColorFilter {
    NONE,
    GRAYSCALE,
    E_INK_HIGH_CONTRAST,
    INVERT,
    SEPIA,
}

enum class TapZoneLayout {
    DEFAULT,
    L_SHAPED,
    KINDLE,
    EDGE,
    DISABLED,
}
