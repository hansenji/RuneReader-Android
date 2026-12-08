package dev.vikingsen.runereader.domain.model

import dev.vikingsen.runereader.core.model.Chapter
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.Series
import dev.vikingsen.runereader.core.model.Volume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeriesDetailTest {

    private fun series() = Series(
        id = 1,
        libraryId = 2,
        name = "Saga",
        format = ContentFormat.ARCHIVE,
        pages = 60,
        pagesRead = 10,
    )

    private fun chapter(
        id: Int,
        volumeId: Int = 10,
        minNumber: Float = id.toFloat(),
        pages: Int = 20,
        pagesRead: Int = 0,
    ) = Chapter(
        id = id,
        volumeId = volumeId,
        seriesId = 1,
        number = id.toString(),
        minNumber = minNumber,
        maxNumber = minNumber,
        range = id.toString(),
        title = "Chapter $id",
        pages = pages,
        pagesRead = pagesRead,
        isSpecial = false,
    )

    @Test
    fun `resolvePrimaryChapter returns null when no chapters exist`() {
        val detail = SeriesDetail(series = series())
        assertNull(detail.resolvePrimaryChapter())
    }

    @Test
    fun `resolvePrimaryChapter prefers in-progress chapter over unread`() {
        val ch1 = chapter(id = 1, pages = 20, pagesRead = 20)
        val ch2 = chapter(id = 2, pages = 20, pagesRead = 0)
        val ch3 = chapter(id = 3, pages = 20, pagesRead = 8)
        val detail = SeriesDetail(
            series = series(),
            volumes = listOf(
                Volume(
                    id = 10,
                    seriesId = 1,
                    number = 1,
                    minNumber = 1f,
                    maxNumber = 1f,
                    name = "Vol 1",
                    pages = 60,
                    pagesRead = 28,
                    chapters = listOf(ch1, ch2, ch3),
                ),
            ),
        )

        assertEquals(3, detail.resolvePrimaryChapter()?.id)
    }

    @Test
    fun `resolvePrimaryChapter picks first unread chapter when none in progress`() {
        val ch1 = chapter(id = 1, pages = 20, pagesRead = 20)
        val ch2 = chapter(id = 2, pages = 20, pagesRead = 0)
        val detail = SeriesDetail(
            series = series(),
            chapters = listOf(ch2, ch1),
        )

        assertEquals(2, detail.resolvePrimaryChapter()?.id)
    }

    @Test
    fun `resolvePrimaryChapter falls back to first chapter when all completed`() {
        val ch1 = chapter(id = 1, pages = 20, pagesRead = 20)
        val ch2 = chapter(id = 2, pages = 20, pagesRead = 20)
        val detail = SeriesDetail(
            series = series(),
            chapters = listOf(ch2, ch1),
        )

        assertEquals(1, detail.resolvePrimaryChapter()?.id)
    }
}
