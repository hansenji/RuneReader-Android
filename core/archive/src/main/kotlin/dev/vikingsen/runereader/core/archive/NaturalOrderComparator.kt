package dev.vikingsen.runereader.core.archive

object NaturalOrderComparator : Comparator<String> {

    override fun compare(a: String, b: String): Int {
        if (a == b) return 0

        var i = 0
        var j = 0
        val lenA = a.length
        val lenB = b.length

        while (i < lenA && j < lenB) {
            val aIsDigit = isAsciiDigit(a[i])
            val bIsDigit = isAsciiDigit(b[j])

            val nextI = nextRunEnd(a, i, aIsDigit)
            val nextJ = nextRunEnd(b, j, bIsDigit)

            val cmp = if (aIsDigit && bIsDigit) {
                compareNumericRuns(a, i, nextI, b, j, nextJ)
            } else {
                compareTextRunsCaseInsensitive(a, i, nextI, b, j, nextJ)
            }
            if (cmp != 0) return cmp

            i = nextI
            j = nextJ
        }

        val lengthCmp = (lenA - i).compareTo(lenB - j)
        if (lengthCmp != 0) return lengthCmp

        return a.compareTo(b)
    }

    private fun isAsciiDigit(c: Char): Boolean = c in '0'..'9'

    private fun nextRunEnd(s: String, start: Int, digitRun: Boolean): Int {
        var idx = start
        while (idx < s.length && isAsciiDigit(s[idx]) == digitRun) {
            idx++
        }
        return idx
    }

    private fun compareNumericRuns(
        a: String,
        aStart: Int,
        aEnd: Int,
        b: String,
        bStart: Int,
        bEnd: Int,
    ): Int {
        var aTrim = aStart
        while (aTrim < aEnd && a[aTrim] == '0') {
            aTrim++
        }
        var bTrim = bStart
        while (bTrim < bEnd && b[bTrim] == '0') {
            bTrim++
        }

        val aSigLen = aEnd - aTrim
        val bSigLen = bEnd - bTrim
        if (aSigLen != bSigLen) {
            return aSigLen.compareTo(bSigLen)
        }

        for (offset in 0 until aSigLen) {
            val cA = a[aTrim + offset]
            val cB = b[bTrim + offset]
            if (cA != cB) {
                return cA.compareTo(cB)
            }
        }

        val aRunLen = aEnd - aStart
        val bRunLen = bEnd - bStart
        if (aRunLen != bRunLen) {
            return aRunLen.compareTo(bRunLen)
        }

        return 0
    }

    private fun compareTextRunsCaseInsensitive(
        a: String,
        aStart: Int,
        aEnd: Int,
        b: String,
        bStart: Int,
        bEnd: Int,
    ): Int {
        val aLen = aEnd - aStart
        val bLen = bEnd - bStart
        val minLen = minOf(aLen, bLen)
        for (offset in 0 until minLen) {
            val cA = a[aStart + offset].lowercaseChar()
            val cB = b[bStart + offset].lowercaseChar()
            if (cA != cB) {
                return cA.compareTo(cB)
            }
        }
        return aLen.compareTo(bLen)
    }
}
