package dev.vikingsen.runereader.core.archive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ComicInfoParserTest {

    @Test
    fun `parses Manga, Format, Genre, and Tags elements`() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <ComicInfo xmlns:xsd="http://www.w3.org/2001/XMLSchema">
              <Title>Chapter 1</Title>
              <Manga>YesAndRightToLeft</Manga>
              <Format>Webtoon</Format>
              <Genre>Action, Fantasy &amp; Sci-Fi</Genre>
              <Tags><![CDATA[Long Strip, Full Color]]></Tags>
            </ComicInfo>
        """.trimIndent()

        val metadata = ComicInfoParser.parse(xml)
        assertEquals(
            ComicInfoMetadata(
                manga = "YesAndRightToLeft",
                format = "Webtoon",
                genre = "Action, Fantasy & Sci-Fi",
                tags = "Long Strip, Full Color",
            ),
            metadata,
        )
    }

    @Test
    fun `handles UTF-8 BOM, XML comments, and case-insensitive tags`() {
        val xml = "\uFEFF<comicinfo><!-- <Manga>No</Manga> --><manga>Yes</manga></comicinfo>"

        val metadata = ComicInfoParser.parse(xml)
        assertEquals(ComicInfoMetadata(manga = "Yes"), metadata)
    }

    @Test
    fun `returns null for blank or non-ComicInfo XML`() {
        assertNull(ComicInfoParser.parse(""))
        assertNull(ComicInfoParser.parse("   "))
        assertNull(ComicInfoParser.parse("<OtherRoot><Manga>Yes</Manga></OtherRoot>"))
    }
}
