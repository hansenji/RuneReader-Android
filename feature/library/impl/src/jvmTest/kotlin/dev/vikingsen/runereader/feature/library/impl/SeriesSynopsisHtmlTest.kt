package dev.vikingsen.runereader.feature.library.impl

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import dev.vikingsen.runereader.feature.library.impl.ui.parseSynopsisHtml
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeriesSynopsisHtmlTest {

    @Test
    fun parsesParagraphTagsWithoutLiteralMarkup() {
        val result = parseSynopsisHtml("<p>Jason wakes up in a mysterious world...</p>")
        assertEquals("Jason wakes up in a mysterious world...", result.text)
        assertTrue(result.spanStyles.isEmpty())
    }

    @Test
    fun convertsMultipleParagraphsAndLineBreaks() {
        val result = parseSynopsisHtml("<p>First paragraph.</p><p>Second line 1<br>Second line 2</p>")
        assertEquals("First paragraph.\n\nSecond line 1\nSecond line 2", result.text)
    }

    @Test
    fun preservesBoldItalicUnderlineStrikethroughMarkAndCodeSpans() {
        val highlight = Color(0x3338BDF8)
        val result = parseSynopsisHtml(
            raw = "<p>A <b>bold</b>, <em>italic</em>, <u>underlined</u>, <s>struck</s>, <mark>marked</mark>, and <code>code</code> &amp; <strong><i>both</i></strong>!</p>",
            highlightColor = highlight,
        )

        assertEquals("A bold, italic, underlined, struck, marked, and code & both!", result.text)

        fun hasSpan(substring: String, predicate: (androidx.compose.ui.text.SpanStyle) -> Boolean): Boolean {
            val start = result.text.indexOf(substring)
            val end = start + substring.length
            return result.spanStyles.any { it.start <= start && it.end >= end && predicate(it.item) }
        }

        assertTrue(hasSpan("bold") { it.fontWeight == FontWeight.Bold })
        assertTrue(hasSpan("italic") { it.fontStyle == FontStyle.Italic })
        assertTrue(hasSpan("underlined") { it.textDecoration == TextDecoration.Underline })
        assertTrue(hasSpan("struck") { it.textDecoration == TextDecoration.LineThrough })
        assertTrue(hasSpan("marked") { it.background == highlight })
        assertTrue(hasSpan("code") { it.fontFamily == FontFamily.Monospace })
        assertTrue(hasSpan("both") { it.fontWeight == FontWeight.Bold })
        assertTrue(hasSpan("both") { it.fontStyle == FontStyle.Italic })
    }

    @Test
    fun handlesMalformedUnclosedTagsGracefully() {
        val result = parseSynopsisHtml("<b>Bold <i>and italic</b> plain")
        assertEquals("Bold and italic plain", result.text)
        assertTrue(result.spanStyles.any { it.item.fontWeight == FontWeight.Bold && it.start == 0 && it.end == 15 })
        assertTrue(result.spanStyles.any { it.item.fontStyle == FontStyle.Italic && it.start == 5 && it.end == 15 })
    }

    @Test
    fun decodesNamedAndNumericEntities() {
        val result = parseSynopsisHtml("<p>&quot;hero&#39;s&quot; &#x2014; &lt;quest&gt; &amp; magic</p>")
        assertEquals("\"hero's\" — <quest> & magic", result.text)
    }

    @Test
    fun preservesPlainTextNewlines() {
        val result = parseSynopsisHtml("Line one\n\nLine two")
        assertEquals("Line one\n\nLine two", result.text)
    }

    @Test
    fun returnsEmptyForTagOnlyHtml() {
        assertEquals("", parseSynopsisHtml("<p>  <br/> </p>").text)
    }
}
