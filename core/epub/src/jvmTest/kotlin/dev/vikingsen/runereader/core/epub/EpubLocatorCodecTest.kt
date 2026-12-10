package dev.vikingsen.runereader.core.epub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpubLocatorCodecTest {

    @Test
    fun encodeAndDecodeLocalLocatorRoundTrip() {
        val locator = EpubLocator(spineIndex = 4, blockIndex = 12, charOffset = 35)
        val encoded = EpubLocatorCodec.encodeLocal(locator)
        assertEquals("epub:v1:4:12:35", encoded)
        assertEquals(locator, EpubLocatorCodec.decodeLocal(encoded))
    }

    @Test
    fun decodeLocalRejectsInvalidStringsAndClampsNegatives() {
        assertNull(EpubLocatorCodec.decodeLocal(null))
        assertNull(EpubLocatorCodec.decodeLocal(""))
        assertNull(EpubLocatorCodec.decodeLocal("other:v1:1:2:3"))
        assertNull(EpubLocatorCodec.decodeLocal("epub:v1:1:2"))
        assertNull(EpubLocatorCodec.decodeLocal("epub:v1:a:2:3"))
        assertEquals(
            EpubLocator(spineIndex = 0, blockIndex = 0, charOffset = 0),
            EpubLocatorCodec.decodeLocal("epub:v1:-1:-2:-3"),
        )
    }

    @Test
    fun encodeKavitaScrollIdPrefersElementIdOverXpath() {
        val withId = EpubBlock.Paragraph(
            blockIndex = 1,
            inlines = listOf(EpubInline.Text("Hello")),
            elementId = "para-1",
            xpathHint = "//body/p[1]",
        )
        assertEquals("id(\"para-1\")", EpubLocatorCodec.encodeKavitaScrollId(withId))

        val withoutId = EpubBlock.Paragraph(
            blockIndex = 2,
            inlines = listOf(EpubInline.Text("World")),
            elementId = null,
            xpathHint = "//body/p[2]",
        )
        assertEquals("//body/p[2]", EpubLocatorCodec.encodeKavitaScrollId(withoutId))
        assertNull(EpubLocatorCodec.encodeKavitaScrollId(null))
    }

    @Test
    fun resolveKavitaScrollIdMatchesAnchorIdExactXpathAndTagIndex() {
        val chapter = EpubChapterContent(
            spineIndex = 0,
            href = "ch1.xhtml",
            title = "Chapter 1",
            blocks = listOf(
                EpubBlock.Heading(
                    blockIndex = 0,
                    level = 1,
                    inlines = listOf(EpubInline.Text("Title")),
                    elementId = "title-id",
                    xpathHint = "//body/h1[1]",
                ),
                EpubBlock.Paragraph(
                    blockIndex = 1,
                    inlines = listOf(EpubInline.Text("First")),
                    xpathHint = "//body/p[1]",
                ),
                EpubBlock.Paragraph(
                    blockIndex = 2,
                    inlines = listOf(EpubInline.Text("Second")),
                    xpathHint = "//body/p[2]",
                ),
                EpubBlock.Blockquote(
                    blockIndex = 3,
                    blocks = emptyList(),
                    xpathHint = "//body/blockquote[1]",
                ),
            ),
            anchorToBlockIndex = mapOf(
                "title-id" to 0,
                "nested-span" to 2,
            ),
        )

        assertEquals(0, EpubLocatorCodec.resolveKavitaScrollId("id(\"title-id\")", chapter))
        assertEquals(2, EpubLocatorCodec.resolveKavitaScrollId("id('nested-span')", chapter))
        assertEquals(1, EpubLocatorCodec.resolveKavitaScrollId("//body/p[1]", chapter))
        assertEquals(2, EpubLocatorCodec.resolveKavitaScrollId("/body/p[2]", chapter))
        assertEquals(3, EpubLocatorCodec.resolveKavitaScrollId("//body/blockquote[1]", chapter))
        assertNull(EpubLocatorCodec.resolveKavitaScrollId("//body/p[99]", chapter))
        assertNull(EpubLocatorCodec.resolveKavitaScrollId("   ", chapter))
    }
}
