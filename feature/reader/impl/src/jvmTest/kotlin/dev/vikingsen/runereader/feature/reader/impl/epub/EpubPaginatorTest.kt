package dev.vikingsen.runereader.feature.reader.impl.epub

import androidx.compose.ui.text.AnnotatedString
import dev.vikingsen.runereader.core.epub.EpubBlock
import dev.vikingsen.runereader.core.model.DoublePageMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpubPaginatorTest {

    private fun makePage(
        index: Int,
        firstBlock: Int = index,
        firstChar: Int = 0,
        slices: List<EpubPageSlice> = listOf(
            EpubPageSlice.TextSlice(
                blockIndex = firstBlock,
                startCharOffset = firstChar,
                endCharOffset = firstChar + 50,
                text = AnnotatedString("Page $index content"),
                style = EpubSliceStyle.PARAGRAPH,
            ),
        ),
    ) = EpubPage(
        pageIndexInChapter = index,
        slices = slices,
        firstBlockIndex = firstBlock,
        firstCharOffset = firstChar,
    )

    @Test
    fun `buildEpubSpreads returns empty list for empty pages`() {
        assertTrue(buildEpubSpreads(emptyList(), DoublePageMode.AUTO, isWideScreen = true).isEmpty())
    }

    @Test
    fun `buildEpubSpreads in OFF mode always produces Single spreads`() {
        val pages = List(4) { makePage(it) }
        val spreads = buildEpubSpreads(pages, DoublePageMode.OFF, isWideScreen = true)
        assertEquals(4, spreads.size)
        spreads.forEachIndexed { idx, spread ->
            assertEquals(EpubSpread.Single(pages[idx]), spread)
        }
    }

    @Test
    fun `buildEpubSpreads in AUTO mode uses Single on narrow and Double on wide screens`() {
        val pages = List(5) { makePage(it) }

        val narrowSpreads = buildEpubSpreads(pages, DoublePageMode.AUTO, isWideScreen = false)
        assertEquals(5, narrowSpreads.size)
        assertTrue(narrowSpreads.all { it is EpubSpread.Single })

        val wideSpreads = buildEpubSpreads(pages, DoublePageMode.AUTO, isWideScreen = true)
        assertEquals(3, wideSpreads.size)
        assertEquals(EpubSpread.Double(pages[0], pages[1]), wideSpreads[0])
        assertEquals(EpubSpread.Double(pages[2], pages[3]), wideSpreads[1])
        val last = wideSpreads[2] as EpubSpread.Double
        assertEquals(pages[4], last.leading)
        assertNull(last.trailing)
    }

    @Test
    fun `buildEpubSpreads in ALWAYS mode pairs pages even on narrow screens`() {
        val pages = List(4) { makePage(it) }
        val spreads = buildEpubSpreads(pages, DoublePageMode.ALWAYS, isWideScreen = false)
        assertEquals(2, spreads.size)
        assertEquals(EpubSpread.Double(pages[0], pages[1]), spreads[0])
        assertEquals(EpubSpread.Double(pages[2], pages[3]), spreads[1])
    }

    @Test
    fun `findPageIndexForLocator maps exact slice ranges across split text blocks`() {
        val pages = listOf(
            makePage(
                index = 0,
                firstBlock = 0,
                firstChar = 0,
                slices = listOf(
                    EpubPageSlice.TextSlice(0, 0, 40, AnnotatedString("h"), EpubSliceStyle.HEADING_1),
                    EpubPageSlice.TextSlice(1, 0, 100, AnnotatedString("p1-a"), EpubSliceStyle.PARAGRAPH),
                ),
            ),
            makePage(
                index = 1,
                firstBlock = 1,
                firstChar = 100,
                slices = listOf(
                    EpubPageSlice.TextSlice(1, 100, 240, AnnotatedString("p1-b"), EpubSliceStyle.PARAGRAPH),
                ),
            ),
            makePage(
                index = 2,
                firstBlock = 2,
                firstChar = 0,
                slices = listOf(
                    EpubPageSlice.ImageSlice(
                        blockIndex = 2,
                        image = EpubBlock.ImageBlock(2, "img.png", isFullPage = true),
                    ),
                ),
            ),
            makePage(
                index = 3,
                firstBlock = 3,
                firstChar = 0,
                slices = listOf(
                    EpubPageSlice.TextSlice(3, 0, 80, AnnotatedString("p3"), EpubSliceStyle.PARAGRAPH),
                ),
            ),
        )

        assertEquals(0, findPageIndexForLocator(pages, blockIndex = 0, charOffset = 10))
        assertEquals(0, findPageIndexForLocator(pages, blockIndex = 1, charOffset = 50))
        assertEquals(1, findPageIndexForLocator(pages, blockIndex = 1, charOffset = 100))
        assertEquals(1, findPageIndexForLocator(pages, blockIndex = 1, charOffset = 180))
        assertEquals(2, findPageIndexForLocator(pages, blockIndex = 2, charOffset = 0))
        assertEquals(3, findPageIndexForLocator(pages, blockIndex = 3, charOffset = 40))
        // Fallback past end of last block maps to last page
        assertEquals(3, findPageIndexForLocator(pages, blockIndex = 10, charOffset = 0))
        // Empty pages returns 0
        assertEquals(0, findPageIndexForLocator(emptyList(), blockIndex = 5, charOffset = 0))
    }

    @Test
    fun `findSpreadIndexForPage locates leading and trailing pages in Double spreads`() {
        val pages = List(5) { makePage(it) }
        val spreads = buildEpubSpreads(pages, DoublePageMode.ALWAYS, isWideScreen = true)

        assertEquals(0, findSpreadIndexForPage(spreads, 0))
        assertEquals(0, findSpreadIndexForPage(spreads, 1))
        assertEquals(1, findSpreadIndexForPage(spreads, 2))
        assertEquals(1, findSpreadIndexForPage(spreads, 3))
        assertEquals(2, findSpreadIndexForPage(spreads, 4))
    }
}
