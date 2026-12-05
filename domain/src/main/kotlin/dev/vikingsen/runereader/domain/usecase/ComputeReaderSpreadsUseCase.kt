package dev.vikingsen.runereader.domain.usecase

import dev.vikingsen.runereader.core.model.PageDimension
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.model.ReaderSpread

class ComputeReaderSpreadsUseCase {
    operator fun invoke(
        pageCount: Int,
        dimensions: List<PageDimension>,
        readerMode: ReaderMode,
        doublePageActive: Boolean,
        coverOffsetEnabled: Boolean,
        doublePairs: Map<String, Int> = emptyMap(),
    ): List<ReaderSpread> {
        if (pageCount <= 0) return emptyList()

        if (readerMode == ReaderMode.VERTICAL || !doublePageActive) {
            return (0 until pageCount).map { ReaderSpread.Single(it) }
        }

        val dimByPage = dimensions.associateBy { it.pageNumber }

        fun isWide(pageIndex: Int): Boolean {
            val dim = dimByPage[pageIndex]
            if (dim != null) {
                return dim.isWide || (dim.width > 0 && dim.height > 0 && dim.width > dim.height)
            }
            if (doublePairs.isNotEmpty()) {
                val key = pageIndex.toString()
                return doublePairs[key] == pageIndex || (key !in doublePairs && pageIndex !in doublePairs.values)
            }
            return false
        }

        val spreads = ArrayList<ReaderSpread>(pageCount)
        var i = 0
        while (i < pageCount) {
            if ((i == 0 && coverOffsetEnabled) || isWide(i)) {
                spreads += ReaderSpread.Single(i)
                i += 1
            } else if (i + 1 >= pageCount) {
                spreads += ReaderSpread.Single(i)
                i += 1
            } else if (isWide(i + 1)) {
                spreads += ReaderSpread.Single(i)
                i += 1
            } else {
                spreads += ReaderSpread.Double(leadingPageIndex = i, trailingPageIndex = i + 1)
                i += 2
            }
        }
        return spreads
    }

    fun spreadIndexForPage(
        spreads: List<ReaderSpread>,
        pageIndex: Int,
    ): Int {
        if (spreads.isEmpty()) return 0
        return spreads.indexOfFirst { spread ->
            when (spread) {
                is ReaderSpread.Single -> spread.pageIndex == pageIndex
                is ReaderSpread.Double ->
                    spread.leadingPageIndex == pageIndex || spread.trailingPageIndex == pageIndex
            }
        }.coerceAtLeast(0)
    }
}
