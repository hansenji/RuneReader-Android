package dev.vikingsen.runereader.domain.usecase

import dev.vikingsen.runereader.core.model.LibraryType
import dev.vikingsen.runereader.core.model.ReaderMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DetectReadingDirectionUseCaseTest {

    private val useCase = DetectReadingDirectionUseCase()

    @Test
    fun `explicit Kavita profile takes highest precedence over ComicInfo and LibraryType`() {
        val result = useCase(
            DetectReadingDirectionUseCase.Input(
                kavitaProfileMode = ReaderMode.LTR,
                comicInfoManga = "YesAndRightToLeft",
                comicInfoFormat = "Webtoon",
                libraryType = LibraryType.MANGA,
            ),
        )
        assertEquals(ReaderMode.LTR, result)
    }

    @Test
    fun `ComicInfo Webtoon format, genre, or tags returns VERTICAL even when Manga is Yes`() {
        assertEquals(
            ReaderMode.VERTICAL,
            useCase(
                DetectReadingDirectionUseCase.Input(
                    comicInfoManga = "Yes",
                    comicInfoFormat = "Webtoon",
                ),
            ),
        )
        assertEquals(
            ReaderMode.VERTICAL,
            useCase(
                DetectReadingDirectionUseCase.Input(
                    comicInfoGenre = "Action, Long Strip, Fantasy",
                ),
            ),
        )
        assertEquals(
            ReaderMode.VERTICAL,
            useCase(
                DetectReadingDirectionUseCase.Input(
                    comicInfoTags = "Full Color; Webtoon",
                ),
            ),
        )
    }

    @Test
    fun `ComicInfo Manga tag maps YesAndRightToLeft to RTL, Yes and No to LTR, Unknown to fallback`() {
        assertEquals(ReaderMode.RTL, useCase(DetectReadingDirectionUseCase.Input(comicInfoManga = "YesAndRightToLeft")))
        assertEquals(ReaderMode.LTR, useCase(DetectReadingDirectionUseCase.Input(comicInfoManga = "Yes")))
        assertEquals(ReaderMode.LTR, useCase(DetectReadingDirectionUseCase.Input(comicInfoManga = "No")))
        assertNull(useCase(DetectReadingDirectionUseCase.Input(comicInfoManga = "Unknown")))
    }

    @Test
    fun `series genres and tags with Webtoon or Long Strip return VERTICAL over LibraryType`() {
        assertEquals(
            ReaderMode.VERTICAL,
            useCase(
                DetectReadingDirectionUseCase.Input(
                    seriesGenres = listOf("Action", "Webtoon"),
                    libraryType = LibraryType.MANGA,
                ),
            ),
        )
        assertEquals(
            ReaderMode.VERTICAL,
            useCase(
                DetectReadingDirectionUseCase.Input(
                    seriesTags = listOf("Long Strip"),
                    libraryType = LibraryType.COMIC,
                ),
            ),
        )
    }

    @Test
    fun `LibraryType maps MANGA to RTL, COMIC and BOOK types to LTR, IMAGE and UNKNOWN to null`() {
        assertEquals(ReaderMode.RTL, useCase(DetectReadingDirectionUseCase.Input(libraryType = LibraryType.MANGA)))
        assertEquals(ReaderMode.LTR, useCase(DetectReadingDirectionUseCase.Input(libraryType = LibraryType.COMIC)))
        assertEquals(ReaderMode.LTR, useCase(DetectReadingDirectionUseCase.Input(libraryType = LibraryType.COMIC_VINE)))
        assertEquals(ReaderMode.LTR, useCase(DetectReadingDirectionUseCase.Input(libraryType = LibraryType.BOOK)))
        assertEquals(ReaderMode.LTR, useCase(DetectReadingDirectionUseCase.Input(libraryType = LibraryType.LIGHT_NOVEL)))
        assertNull(useCase(DetectReadingDirectionUseCase.Input(libraryType = LibraryType.IMAGE)))
        assertNull(useCase(DetectReadingDirectionUseCase.Input(libraryType = LibraryType.UNKNOWN)))
        assertNull(useCase(DetectReadingDirectionUseCase.Input()))
    }
}
