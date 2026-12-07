package dev.vikingsen.runereader.domain.usecase

import dev.vikingsen.runereader.core.model.PageDimension
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.model.ReaderSpread
import org.junit.Assert.assertEquals
import org.junit.Test

class ComputeReaderSpreadsUseCaseTest {

    private val useCase = ComputeReaderSpreadsUseCase()

    @Test
    fun `empty pageCount returns empty list`() {
        assertEquals(
            emptyList<ReaderSpread>(),
            useCase(
                pageCount = 0,
                dimensions = emptyList(),
                readerMode = ReaderMode.LTR,
                doublePageActive = true,
                coverOffsetEnabled = true,
            ),
        )
    }

    @Test
    fun `vertical mode always suppresses double page spreads`() {
        val spreads = useCase(
            pageCount = 5,
            dimensions = List(5) { PageDimension(it, 800, 1200, isWide = false) },
            readerMode = ReaderMode.VERTICAL,
            doublePageActive = true,
            coverOffsetEnabled = true,
        )
        assertEquals(
            listOf(
                ReaderSpread.Single(0),
                ReaderSpread.Single(1),
                ReaderSpread.Single(2),
                ReaderSpread.Single(3),
                ReaderSpread.Single(4),
            ),
            spreads,
        )
    }

    @Test
    fun `doublePageActive false produces single spreads`() {
        val spreads = useCase(
            pageCount = 4,
            dimensions = emptyList(),
            readerMode = ReaderMode.RTL,
            doublePageActive = false,
            coverOffsetEnabled = true,
        )
        assertEquals(
            (0 until 4).map { ReaderSpread.Single(it) },
            spreads,
        )
    }

    @Test
    fun `coverOffsetEnabled keeps page 0 solo and handles odd final page`() {
        val spreads = useCase(
            pageCount = 6,
            dimensions = List(6) { PageDimension(it, 800, 1200, isWide = false) },
            readerMode = ReaderMode.LTR,
            doublePageActive = true,
            coverOffsetEnabled = true,
        )
        assertEquals(
            listOf(
                ReaderSpread.Single(0),
                ReaderSpread.Double(1, 2),
                ReaderSpread.Double(3, 4),
                ReaderSpread.Single(5),
            ),
            spreads,
        )
    }

    @Test
    fun `coverOffsetDisabled pairs page 0 with page 1`() {
        val spreads = useCase(
            pageCount = 5,
            dimensions = List(5) { PageDimension(it, 800, 1200, isWide = false) },
            readerMode = ReaderMode.RTL,
            doublePageActive = true,
            coverOffsetEnabled = false,
        )
        assertEquals(
            listOf(
                ReaderSpread.Double(0, 1),
                ReaderSpread.Double(2, 3),
                ReaderSpread.Single(4),
            ),
            spreads,
        )
    }

    @Test
    fun `wide splash pages via isWide or width greater than height render solo without pairing`() {
        val dimensions = listOf(
            PageDimension(0, 800, 1200, isWide = false),
            PageDimension(1, 800, 1200, isWide = false),
            PageDimension(2, 1600, 1200, isWide = false), // width > height without isWide flag
            PageDimension(3, 800, 1200, isWide = false),
            PageDimension(4, 800, 1200, isWide = true),  // explicit isWide flag
            PageDimension(5, 800, 1200, isWide = false),
            PageDimension(6, 800, 1200, isWide = false),
        )
        val spreads = useCase(
            pageCount = 7,
            dimensions = dimensions,
            readerMode = ReaderMode.LTR,
            doublePageActive = true,
            coverOffsetEnabled = true,
        )
        assertEquals(
            listOf(
                ReaderSpread.Single(0),
                ReaderSpread.Single(1), // cannot pair with wide page 2
                ReaderSpread.Single(2), // wide page solo
                ReaderSpread.Single(3), // cannot pair with wide page 4
                ReaderSpread.Single(4), // wide page solo
                ReaderSpread.Double(5, 6),
            ),
            spreads,
        )
    }

    @Test
    fun `doublePairs fallback flags solo page when dimensions are absent`() {
        val spreads = useCase(
            pageCount = 5,
            dimensions = emptyList(),
            readerMode = ReaderMode.LTR,
            doublePageActive = true,
            coverOffsetEnabled = true,
            doublePairs = mapOf("0" to 0, "1" to 2, "2" to 1, "3" to 3, "4" to 4),
        )
        assertEquals(
            listOf(
                ReaderSpread.Single(0),
                ReaderSpread.Double(1, 2),
                ReaderSpread.Single(3),
                ReaderSpread.Single(4),
            ),
            spreads,
        )
    }

    @Test
    fun `doublePairs marking page 0 solo is respected when coverOffsetEnabled is false`() {
        val spreads = useCase(
            pageCount = 3,
            dimensions = emptyList(),
            readerMode = ReaderMode.LTR,
            doublePageActive = true,
            coverOffsetEnabled = false,
            doublePairs = mapOf("0" to 0, "1" to 2, "2" to 1),
        )
        assertEquals(
            listOf(
                ReaderSpread.Single(0),
                ReaderSpread.Double(1, 2),
            ),
            spreads,
        )
    }

    @Test
    fun `spreadIndexForPage maps both leading and trailing page indices accurately`() {
        val spreads = listOf(
            ReaderSpread.Single(0),
            ReaderSpread.Double(1, 2),
            ReaderSpread.Single(3),
            ReaderSpread.Double(4, 5),
        )
        assertEquals(0, useCase.spreadIndexForPage(spreads, 0))
        assertEquals(1, useCase.spreadIndexForPage(spreads, 1))
        assertEquals(1, useCase.spreadIndexForPage(spreads, 2))
        assertEquals(2, useCase.spreadIndexForPage(spreads, 3))
        assertEquals(3, useCase.spreadIndexForPage(spreads, 4))
        assertEquals(3, useCase.spreadIndexForPage(spreads, 5))
        assertEquals(0, useCase.spreadIndexForPage(spreads, 99))
    }
}
