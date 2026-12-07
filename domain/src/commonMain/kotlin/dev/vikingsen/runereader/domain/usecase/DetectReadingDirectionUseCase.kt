package dev.vikingsen.runereader.domain.usecase

import dev.vikingsen.runereader.core.model.LibraryType
import dev.vikingsen.runereader.core.model.ReaderMode

class DetectReadingDirectionUseCase {

    data class Input(
        val kavitaProfileMode: ReaderMode? = null,
        val comicInfoManga: String? = null,
        val comicInfoFormat: String? = null,
        val comicInfoGenre: String? = null,
        val comicInfoTags: String? = null,
        val seriesGenres: List<String> = emptyList(),
        val seriesTags: List<String> = emptyList(),
        val libraryType: LibraryType? = null,
    )

    operator fun invoke(input: Input): ReaderMode? {
        input.kavitaProfileMode?.let { return it }

        if (hasWebtoonSignal(input.comicInfoFormat, input.comicInfoGenre, input.comicInfoTags)) {
            return ReaderMode.VERTICAL
        }

        parseComicInfoManga(input.comicInfoManga)?.let { return it }

        if (hasWebtoonToken(input.seriesGenres) || hasWebtoonToken(input.seriesTags)) {
            return ReaderMode.VERTICAL
        }

        return when (input.libraryType) {
            LibraryType.MANGA -> ReaderMode.RTL
            LibraryType.COMIC,
            LibraryType.COMIC_VINE,
            LibraryType.BOOK,
            LibraryType.LIGHT_NOVEL,
            -> ReaderMode.LTR
            LibraryType.IMAGE,
            LibraryType.UNKNOWN,
            null,
            -> null
        }
    }

    private fun parseComicInfoManga(raw: String?): ReaderMode? {
        return when (raw?.trim()?.lowercase()) {
            "yesandrighttoleft" -> ReaderMode.RTL
            "yes", "no" -> ReaderMode.LTR
            else -> null
        }
    }

    private fun hasWebtoonSignal(vararg fields: String?): Boolean {
        val tokens = fields
            .filterNotNull()
            .flatMap { it.split(',', ';') }
        return hasWebtoonToken(tokens)
    }

    private fun hasWebtoonToken(tokens: List<String>): Boolean =
        tokens.any { token ->
            val normalized = token.trim().lowercase()
            normalized == "webtoon" || normalized == "long strip" || normalized == "longstrip"
        }
}
