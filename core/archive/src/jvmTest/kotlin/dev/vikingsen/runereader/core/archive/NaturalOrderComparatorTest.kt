package dev.vikingsen.runereader.core.archive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalOrderComparatorTest {

    @Test
    fun `sorts numeric suffixes naturally`() {
        val input = listOf("page10.jpg", "page2.jpg", "page1.jpg", "page20.jpg", "page3.jpg")
        val sorted = input.sortedWith(NaturalOrderComparator)
        assertEquals(
            listOf("page1.jpg", "page2.jpg", "page3.jpg", "page10.jpg", "page20.jpg"),
            sorted,
        )
    }

    @Test
    fun `sorts nested chapter folders and zero padded pages naturally`() {
        val input = listOf(
            "ch10/001.jpg",
            "ch2/001.jpg",
            "ch1/002.jpg",
            "ch1/001.jpg",
            "ch2/010.jpg",
        )
        val sorted = input.sortedWith(NaturalOrderComparator)
        assertEquals(
            listOf(
                "ch1/001.jpg",
                "ch1/002.jpg",
                "ch2/001.jpg",
                "ch2/010.jpg",
                "ch10/001.jpg",
            ),
            sorted,
        )
    }

    @Test
    fun `ignores leading zeros when comparing values and breaks ties by run length`() {
        val input = listOf("001.jpg", "1.jpg", "01.jpg", "002.jpg", "2.jpg")
        val sorted = input.sortedWith(NaturalOrderComparator)
        assertEquals(
            listOf("1.jpg", "01.jpg", "001.jpg", "2.jpg", "002.jpg"),
            sorted,
        )
    }

    @Test
    fun `compares text segments case insensitively`() {
        val input = listOf("Page10.jpg", "page2.jpg", "PAGE1.jpg")
        val sorted = input.sortedWith(NaturalOrderComparator)
        assertEquals(
            listOf("PAGE1.jpg", "page2.jpg", "Page10.jpg"),
            sorted,
        )
    }

    @Test
    fun `handles arbitrarily large integers without overflow`() {
        val input = listOf(
            "img_100000000000000000000.png",
            "img_99999999999999999999.png",
            "img_2.png",
        )
        val sorted = input.sortedWith(NaturalOrderComparator)
        assertEquals(
            listOf(
                "img_2.png",
                "img_99999999999999999999.png",
                "img_100000000000000000000.png",
            ),
            sorted,
        )
    }

    @Test
    fun `is antisymmetric and transitive across mixed inputs`() {
        val items = listOf(
            "",
            "0",
            "000",
            "1",
            "01",
            "1a",
            "2",
            "10",
            "A",
            "a",
            "ch1/001.jpg",
            "ch1/002.jpg",
            "ch2/001.jpg",
            "page2.jpg",
            "page10.jpg",
        )
        for (a in items) {
            assertEquals(0, NaturalOrderComparator.compare(a, a))
            for (b in items) {
                val ab = NaturalOrderComparator.compare(a, b)
                val ba = NaturalOrderComparator.compare(b, a)
                assertEquals("Antisymmetry failed for ($a, $b)", -Integer.signum(ba), Integer.signum(ab))
                for (c in items) {
                    val bc = NaturalOrderComparator.compare(b, c)
                    val ac = NaturalOrderComparator.compare(a, c)
                    if (ab < 0 && bc < 0) {
                        assertTrue("Transitivity failed for ($a, $b, $c)", ac < 0)
                    }
                }
            }
        }
    }
}
