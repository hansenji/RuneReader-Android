package dev.vikingsen.runereader.core.epub

import dev.vikingsen.runereader.core.archive.ArchiveUriResolver
import kotlinx.coroutines.test.runTest
import okio.Path
import okio.Path.Companion.toPath
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class OkioEpubDocumentParserTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val resolver = object : ArchiveUriResolver {
        override fun resolveToPath(uriOrPath: String): Path = uriOrPath.toPath()
    }

    private val parser = OkioEpubDocumentParser(uriResolver = resolver)

    @Test
    fun parseEpub3WithNavSvgCoverFootnotesInlineStylesAndRelativePaths() = runTest {
        val coverBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3, 4)
        val figBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 9, 8, 7)
        val inlineIconBytes = byteArrayOf(10, 20, 30, 40)

        val epubFile = createEpubFile(
            fileName = "arcane-chronicles.epub",
            entries = mapOf(
                "mimetype" to "application/epub+zip".toByteArray(),
                "META-INF/container.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <rootfiles>
                        <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                      </rootfiles>
                    </container>
                """.trimIndent().toByteArray(),
                "OEBPS/content.opf" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>The Arcane Chronicles</dc:title>
                        <dc:creator>Ada Lovelace</dc:creator>
                        <dc:creator>Grace Hopper</dc:creator>
                        <dc:language>en</dc:language>
                        <dc:description>A tale of runes and compilers.</dc:description>
                      </metadata>
                      <manifest>
                        <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                        <item id="cover-img" href="Images/cover%20art.png" media-type="image/png" properties="cover-image"/>
                        <item id="fig-img" href="Images/fig%201.jpg" media-type="image/jpeg"/>
                        <item id="icon-img" href="Images/rune.png" media-type="image/png"/>
                        <item id="cover-page" href="Text/cover.xhtml" media-type="application/xhtml+xml"/>
                        <item id="ch1" href="Text/Chapter%201.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine>
                        <itemref idref="cover-page" linear="no"/>
                        <itemref idref="ch1"/>
                      </spine>
                    </package>
                """.trimIndent().toByteArray(),
                "OEBPS/nav.xhtml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                      <body>
                        <nav epub:type="toc">
                          <ol>
                            <li><a href="Text/cover.xhtml">Cover</a></li>
                            <li>
                              <a href="Text/Chapter%201.xhtml">Chapter One</a>
                              <ol>
                                <li><a href="Text/Chapter%201.xhtml#sec-1">The Awakening</a></li>
                              </ol>
                            </li>
                          </ol>
                        </nav>
                      </body>
                    </html>
                """.trimIndent().toByteArray(),
                "OEBPS/Text/cover.xhtml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <html xmlns="http://www.w3.org/1999/xhtml">
                      <body>
                        <svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" aria-label="Book Cover">
                          <image xlink:href="../Images/cover%20art.png"/>
                        </svg>
                      </body>
                    </html>
                """.trimIndent().toByteArray(),
                "OEBPS/Text/Chapter 1.xhtml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                      <head><title>Ignored Fallback Title</title></head>
                      <body>
                        <h1 id="ch1-title">Chapter 1: <em>Beginnings</em></h1>
                        <p id="p1" class="indent">Hello <strong>world</strong>, <u>under</u>, <del>old</del>, <code>val x = 1</code>, H<sub>2</sub>O, and <img src="../Images/rune.png" alt="rune"/> inline!<br/>Second line <a epub:type="noteref" href="#fn1">1</a> and <sup><a href="#fn2">2</a></sup>.</p>
                        <section id="sec-1">
                          <p>See <span id="inline-anchor">anchored</span> <a href="cover.xhtml#top">Cover</a> and <a href="https://example.com">External</a>.</p>
                        </section>
                        <blockquote><p>Quoted wisdom.</p></blockquote>
                        <ul>
                          <li>Alpha</li>
                          <li>Beta</li>
                        </ul>
                        <ol>
                          <li>First</li>
                          <li>Second</li>
                        </ol>
                        <pre>fun main() {
    println("hi")
}</pre>
                        <hr/>
                        <figure id="fig1">
                          <img src="../Images/fig%201.jpg" alt="Diagram"/>
                          <figcaption>Figure 1: Architecture</figcaption>
                        </figure>
                        <div class="callout">Standalone div text.</div>
                        <aside id="fn1" epub:type="footnote"><p>First footnote explanation.</p></aside>
                        <div id="fn2" class="footnote"><p>Second footnote explanation.</p></div>
                      </body>
                    </html>
                """.trimIndent().toByteArray(),
                "OEBPS/Images/cover art.png" to coverBytes,
                "OEBPS/Images/fig 1.jpg" to figBytes,
                "OEBPS/Images/rune.png" to inlineIconBytes,
            ),
        )

        val book = parser.parseBook(epubFile.absolutePath).getOrThrow()

        assertEquals("The Arcane Chronicles", book.metadata.title)
        assertEquals(listOf("Ada Lovelace", "Grace Hopper"), book.metadata.authors)
        assertEquals("en", book.metadata.language)
        assertEquals("A tale of runes and compilers.", book.metadata.description)
        assertEquals("OEBPS/Images/cover art.png", book.metadata.coverHref)
        assertEquals("OEBPS", book.rootDirectory)

        assertEquals(2, book.spine.size)
        assertEquals("OEBPS/Text/cover.xhtml", book.spine[0].href)
        assertFalse(book.spine[0].linear)
        assertEquals("Cover", book.spine[0].title)
        assertEquals("OEBPS/Text/Chapter 1.xhtml", book.spine[1].href)
        assertTrue(book.spine[1].linear)
        assertEquals("Chapter One", book.spine[1].title)

        assertEquals(2, book.toc.size)
        assertEquals(0, book.toc[0].spineIndex)
        assertEquals("Chapter One", book.toc[1].title)
        assertEquals(1, book.toc[1].spineIndex)
        assertEquals(1, book.toc[1].children.size)
        assertEquals("The Awakening", book.toc[1].children[0].title)
        assertEquals("sec-1", book.toc[1].children[0].fragment)
        assertEquals(1, book.toc[1].children[0].spineIndex)

        // Cover chapter (SVG full page)
        val coverChapter = parser.loadChapter(book, 0).getOrThrow()
        assertEquals(1, coverChapter.blocks.size)
        val svgBlock = coverChapter.blocks[0] as EpubBlock.ImageBlock
        assertEquals("OEBPS/Images/cover art.png", svgBlock.href)
        assertEquals("Book Cover", svgBlock.alt)
        assertTrue(svgBlock.isFullPage)

        // Main chapter
        val ch1 = parser.loadChapter(book, 1).getOrThrow()
        assertEquals("Chapter One", ch1.title)
        assertEquals(1, ch1.spineIndex)

        // Verify sequential blockIndex
        ch1.blocks.forEachIndexed { idx, block ->
            assertEquals(idx, block.blockIndex)
        }

        val heading = ch1.blocks[0] as EpubBlock.Heading
        assertEquals(1, heading.level)
        assertEquals("ch1-title", heading.elementId)
        assertEquals("//body/h1[1]", heading.xpathHint)
        assertTrue(heading.inlines.any { it is EpubInline.Styled && it.style == EpubTextStyle.ITALIC })

        val p1 = ch1.blocks[1] as EpubBlock.Paragraph
        assertEquals("p1", p1.elementId)
        assertEquals("//body/p[1]", p1.xpathHint)
        assertTrue(p1.isIndented)
        assertTrue(p1.inlines.any { it is EpubInline.Styled && it.style == EpubTextStyle.BOLD })
        assertTrue(p1.inlines.any { it is EpubInline.Styled && it.style == EpubTextStyle.UNDERLINE })
        assertTrue(p1.inlines.any { it is EpubInline.Styled && it.style == EpubTextStyle.STRIKETHROUGH })
        assertTrue(p1.inlines.any { it is EpubInline.Styled && it.style == EpubTextStyle.CODE })
        assertTrue(p1.inlines.any { it is EpubInline.Styled && it.style == EpubTextStyle.SUBSCRIPT })
        assertTrue(p1.inlines.any { it is EpubInline.LineBreak })
        val inlineImg = p1.inlines.filterIsInstance<EpubInline.InlineImage>().single()
        assertEquals("OEBPS/Images/rune.png", inlineImg.href)
        assertEquals("rune", inlineImg.alt)
        val fn1Link = p1.inlines.filterIsInstance<EpubInline.Link>().first()
        assertEquals("#fn1", fn1Link.href)
        assertTrue(fn1Link.isFootnoteRef)
        val supWithFn2 = p1.inlines.filterIsInstance<EpubInline.Styled>()
            .first { it.style == EpubTextStyle.SUPERSCRIPT }
        val fn2Link = supWithFn2.children.filterIsInstance<EpubInline.Link>().single()
        assertEquals("#fn2", fn2Link.href)
        assertTrue(fn2Link.isFootnoteRef)

        // Anchors on wrapper <section id="sec-1"> and descendant <span id="inline-anchor">
        val p2 = ch1.blocks[2] as EpubBlock.Paragraph
        assertEquals("//body/p[2]", p2.xpathHint)
        assertEquals(2, ch1.anchorToBlockIndex["sec-1"])
        assertEquals(2, ch1.anchorToBlockIndex["inline-anchor"])
        val linksInP2 = p2.inlines.filterIsInstance<EpubInline.Link>()
        assertEquals("OEBPS/Text/cover.xhtml#top", linksInP2[0].href)
        assertFalse(linksInP2[0].isFootnoteRef)
        assertEquals("https://example.com", linksInP2[1].href)

        val blockquote = ch1.blocks[3] as EpubBlock.Blockquote
        assertEquals("//body/blockquote[1]", blockquote.xpathHint)
        assertEquals(1, blockquote.blocks.size)

        val ul = ch1.blocks[4] as EpubBlock.ListBlock
        assertFalse(ul.ordered)
        assertEquals(2, ul.items.size)

        val ol = ch1.blocks[5] as EpubBlock.ListBlock
        assertTrue(ol.ordered)
        assertEquals(2, ol.items.size)

        val codeBlock = ch1.blocks[6] as EpubBlock.CodeBlock
        assertTrue(codeBlock.text.contains("fun main()"))
        assertTrue(codeBlock.text.contains("\n"))

        assertTrue(ch1.blocks[7] is EpubBlock.HorizontalRule)

        val figure = ch1.blocks[8] as EpubBlock.ImageBlock
        assertEquals("OEBPS/Images/fig 1.jpg", figure.href)
        assertEquals("Diagram", figure.alt)
        assertEquals("Figure 1: Architecture", figure.caption)
        assertFalse(figure.isFullPage)
        assertEquals("fig1", figure.elementId)

        val callout = ch1.blocks[9] as EpubBlock.Paragraph
        assertEquals(listOf(EpubInline.Text("Standalone div text.")), callout.inlines)

        // Footnotes extracted: aside fn1 omitted from main flow, div fn2 also extracted
        assertEquals(2, ch1.footnotes.size)
        assertNotNull(ch1.footnotes["fn1"])
        assertNotNull(ch1.footnotes["fn2"])
        assertFalse(ch1.blocks.any { it.elementId == "fn1" })

        // Cover extraction and readResource
        assertArrayEquals(coverBytes, parser.extractCoverImage(epubFile.absolutePath).getOrThrow())
        assertArrayEquals(figBytes, parser.readResource(epubFile.absolutePath, "OEBPS/Images/fig%201.jpg").getOrThrow())
        assertTrue(parser.readResource(epubFile.absolutePath, "OEBPS/Images/missing.png").isFailure)
    }

    @Test
    fun parseEpub2WithNcxAndMetaCover() = runTest {
        val coverBytes = byteArrayOf(1, 3, 5, 7, 9)
        val epubFile = createEpubFile(
            fileName = "classic-novel.epub",
            entries = mapOf(
                "META-INF/container.xml" to """
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <rootfiles>
                        <rootfile full-path="content.opf" media-type="application/oebps-package+xml"/>
                      </rootfiles>
                    </container>
                """.trimIndent().toByteArray(),
                "content.opf" to """
                    <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>Classic Novel</dc:title>
                        <dc:creator>Jane Austen</dc:creator>
                        <meta name="cover" content="img-cover"/>
                      </metadata>
                      <manifest>
                        <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                        <item id="img-cover" href="cover.jpg" media-type="image/jpeg"/>
                        <item id="c1" href="part1/ch1.xhtml" media-type="application/xhtml+xml"/>
                        <item id="c2" href="part1/ch2.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine toc="ncx">
                        <itemref idref="c1"/>
                        <itemref idref="c2"/>
                      </spine>
                    </package>
                """.trimIndent().toByteArray(),
                "toc.ncx" to """
                    <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
                      <navMap>
                        <navPoint id="np1" playOrder="1">
                          <navLabel><text>Part I</text></navLabel>
                          <content src="part1/ch1.xhtml"/>
                          <navPoint id="np1-1" playOrder="2">
                            <navLabel><text>Section 1.1</text></navLabel>
                            <content src="part1/ch1.xhtml#s1"/>
                          </navPoint>
                        </navPoint>
                        <navPoint id="np2" playOrder="3">
                          <navLabel><text>Chapter II</text></navLabel>
                          <content src="part1/ch2.xhtml"/>
                        </navPoint>
                      </navMap>
                    </ncx>
                """.trimIndent().toByteArray(),
                "cover.jpg" to coverBytes,
                "part1/ch1.xhtml" to "<html><body><p id=\"s1\">Opening line.</p></body></html>".toByteArray(),
                "part1/ch2.xhtml" to "<html><body><p>Second chapter.</p></body></html>".toByteArray(),
            ),
        )

        val book = parser.parseBook(epubFile.absolutePath).getOrThrow()
        assertEquals("Classic Novel", book.metadata.title)
        assertEquals(listOf("Jane Austen"), book.metadata.authors)
        assertEquals("cover.jpg", book.metadata.coverHref)
        assertEquals("", book.rootDirectory)

        assertEquals(2, book.toc.size)
        assertEquals("Part I", book.toc[0].title)
        assertEquals(0, book.toc[0].spineIndex)
        assertEquals(1, book.toc[0].children.size)
        assertEquals("s1", book.toc[0].children[0].fragment)
        assertEquals(0, book.toc[0].children[0].spineIndex)
        assertEquals("Chapter II", book.toc[1].title)
        assertEquals(1, book.toc[1].spineIndex)

        assertEquals("Part I", book.spine[0].title)
        assertEquals("Chapter II", book.spine[1].title)
        assertArrayEquals(coverBytes, parser.extractCoverImage(epubFile.absolutePath).getOrThrow())
    }

    @Test
    fun fallbackTitleTocAndCoverFromFirstSpineImage() = runTest {
        val coverBytes = byteArrayOf(42, 43, 44)
        val epubFile = createEpubFile(
            fileName = "My Fallback Book.epub",
            entries = mapOf(
                "META-INF/container.xml" to """
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <rootfiles>
                        <rootfile full-path="OPS/book.opf" media-type="application/oebps-package+xml"/>
                      </rootfiles>
                    </container>
                """.trimIndent().toByteArray(),
                "OPS/book.opf" to """
                    <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"/>
                      <manifest>
                        <item id="p0" href="front.xhtml" media-type="application/xhtml+xml"/>
                        <item id="img0" href="front.png" media-type="image/png"/>
                      </manifest>
                      <spine>
                        <itemref idref="p0"/>
                      </spine>
                    </package>
                """.trimIndent().toByteArray(),
                "OPS/front.xhtml" to "<html><body><p><img src=\"front.png\" alt=\"Front\"/></p></body></html>".toByteArray(),
                "OPS/front.png" to coverBytes,
            ),
        )

        val book = parser.parseBook(epubFile.absolutePath).getOrThrow()
        assertEquals("My Fallback Book", book.metadata.title)
        assertNull(book.metadata.coverHref)
        assertEquals(1, book.toc.size)
        assertEquals("Chapter 1", book.toc[0].title)
        assertEquals(0, book.toc[0].spineIndex)

        val firstChapter = parser.loadChapter(book, 0).getOrThrow()
        val imgBlock = firstChapter.blocks.single() as EpubBlock.ImageBlock
        assertTrue(imgBlock.isFullPage)
        assertEquals("OPS/front.png", imgBlock.href)

        assertArrayEquals(coverBytes, parser.extractCoverImage(epubFile.absolutePath).getOrThrow())
        assertTrue(parser.loadChapter(book, 5).isFailure)
    }

    private fun createEpubFile(fileName: String, entries: Map<String, ByteArray>): File {
        val file = File(tempFolder.root, fileName)
        ZipOutputStream(FileOutputStream(file)).use { zos ->
            for ((path, bytes) in entries) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return file
    }
}
