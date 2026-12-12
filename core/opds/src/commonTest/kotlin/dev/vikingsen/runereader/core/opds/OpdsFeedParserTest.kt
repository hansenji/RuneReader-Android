package dev.vikingsen.runereader.core.opds

import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.OpdsFeedVersion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OpdsFeedParserTest {

    @Test
    fun `resolve relative URLs according to RFC 3986`() {
        val base = "https://books.example.com/opds/v1/catalog.xml?page=1"
        assertEquals(
            "https://other.example.com/feed.xml",
            OpdsUrlResolver.resolve(base, "https://other.example.com/feed.xml"),
        )
        assertEquals(
            "https://cdn.example.com/cover.jpg",
            OpdsUrlResolver.resolve(base, "//cdn.example.com/cover.jpg"),
        )
        assertEquals(
            "https://books.example.com/api/download/42.epub",
            OpdsUrlResolver.resolve(base, "/api/download/42.epub"),
        )
        assertEquals(
            "https://books.example.com/opds/v1/new.xml",
            OpdsUrlResolver.resolve(base, "new.xml"),
        )
        assertEquals(
            "https://books.example.com/opds/root.xml",
            OpdsUrlResolver.resolve(base, "../root.xml"),
        )
        assertEquals(
            "https://books.example.com/opds/v1/catalog.xml?page=2",
            OpdsUrlResolver.resolve(base, "?page=2"),
        )
    }

    @Test
    fun `expand OpenSearch and RFC 6570 search templates`() {
        assertEquals(
            "https://example.com/opds/search?q=dune%20messiah",
            OpdsUrlResolver.expandSearchTemplate(
                "https://example.com/opds/search?q={searchTerms}",
                "dune messiah",
            ),
        )
        assertEquals(
            "https://example.com/opds/v2/search?query=one%20piece",
            OpdsUrlResolver.expandSearchTemplate(
                "https://example.com/opds/v2/search{?query}",
                "one piece",
            ),
        )
        assertEquals(
            "https://example.com/opds/search?lang=en&query=berserk",
            OpdsUrlResolver.expandSearchTemplate(
                "https://example.com/opds/search?lang=en",
                "berserk",
            ),
        )
    }

    @Test
    fun `parse OpenSearch description XML`() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <OpenSearchDescription xmlns="http://a9.com/-/spec/opensearch/1.1/">
                <ShortName>Catalog</ShortName>
                <Url type="text/html" template="/search.html?q={searchTerms}"/>
                <Url type="application/atom+xml;profile=opds-catalog" template="/opds/search?q={searchTerms}"/>
            </OpenSearchDescription>
        """.trimIndent()

        val template = OpenSearchParser.parseSearchTemplate(xml, "https://books.example.com/opds/opensearch.xml")
        assertEquals("https://books.example.com/opds/search?q={searchTerms}", template)
    }

    @Test
    fun `parse OPDS 1_2 acquisition feed with facets, pagination, and mixed formats`() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom"
                  xmlns:opds="http://opds-spec.org/2010/catalog"
                  xmlns:dcterms="http://purl.org/dc/terms/"
                  xmlns:thr="http://purl.org/syndication/thread/1.0">
                <title>Test Library</title>
                <subtitle>Comics and Novels</subtitle>
                <link rel="self" href="/opds/all" type="application/atom+xml;profile=opds-catalog;kind=acquisition"/>
                <link rel="start" href="/opds" type="application/atom+xml;profile=opds-catalog;kind=navigation"/>
                <link rel="next" href="/opds/all?page=2" type="application/atom+xml;profile=opds-catalog;kind=acquisition"/>
                <link rel="search" href="/opds/opensearch.xml" type="application/opensearchdescription+xml"/>
                <link rel="http://opds-spec.org/facet" href="/opds/all?sort=new" title="Newest" opds:facetGroup="Sort" opds:activeFacet="true" thr:count="12"/>
                <link rel="http://opds-spec.org/facet" href="/opds/all?sort=alpha" title="Title" opds:facetGroup="Sort" thr:count="12"/>
                <entry>
                    <id>urn:book:1</id>
                    <title>Dune</title>
                    <author><name>Frank Herbert</name></author>
                    <summary type="html">&lt;p&gt;Desert &lt;b&gt;planet&lt;/b&gt; epic.&lt;/p&gt;</summary>
                    <dcterms:publisher>Chilton</dcterms:publisher>
                    <dcterms:language>en</dcterms:language>
                    <category term="sci-fi" label="Science Fiction"/>
                    <link rel="http://opds-spec.org/image" href="/covers/dune.jpg" type="image/jpeg"/>
                    <link rel="http://opds-spec.org/image/thumbnail" href="/covers/dune-thumb.jpg" type="image/jpeg"/>
                    <link rel="http://opds-spec.org/acquisition" href="/download/dune.epub" type="application/epub+zip" length="123456"/>
                    <link rel="http://opds-spec.org/acquisition" href="/download/dune.mobi" type="application/x-mobipocket-ebook"/>
                </entry>
                <entry>
                    <id>urn:nav:series</id>
                    <title>All Series</title>
                    <link rel="subsection" href="series.xml" type="application/atom+xml;profile=opds-catalog;kind=navigation" thr:count="42"/>
                </entry>
            </feed>
        """.trimIndent()

        val feed = OpdsFeedParser.parse(xml, "https://books.example.com/opds/all").getOrThrow()

        assertEquals(OpdsFeedVersion.OPDS_1, feed.version)
        assertEquals("Test Library", feed.title)
        assertEquals("Comics and Novels", feed.subtitle)
        assertEquals("https://books.example.com/opds/all?page=2", feed.nextPageUrl)
        assertTrue(feed.hasMorePages)
        assertNotNull(feed.searchLink)
        assertTrue(feed.searchLink!!.isOpenSearchDescription)

        assertEquals(1, feed.facets.size)
        assertEquals("Sort", feed.facets[0].title)
        assertEquals(2, feed.facets[0].facets.size)
        assertTrue(feed.facets[0].facets[0].isActive)
        assertEquals(12, feed.facets[0].facets[0].count)

        assertEquals(2, feed.entries.size)
        val book = feed.entries[0]
        assertTrue(book.isPublication)
        assertFalse(book.isNavigation)
        assertEquals("Dune", book.title)
        assertEquals(listOf("Frank Herbert"), book.authors)
        assertEquals("Desert planet epic.", book.summary)
        assertEquals("Chilton", book.publisher)
        assertEquals(listOf("Science Fiction"), book.categories)
        assertEquals("https://books.example.com/covers/dune.jpg", book.coverUrl)
        assertEquals("https://books.example.com/covers/dune-thumb.jpg", book.thumbnailUrl)
        assertEquals(2, book.acquisitions.size)
        assertEquals(1, book.supportedAcquisitions.size)
        assertEquals(ContentFormat.EPUB, book.supportedAcquisitions[0].format)
        assertEquals(123456L, book.supportedAcquisitions[0].lengthBytes)

        val nav = feed.entries[1]
        assertTrue(nav.isNavigation)
        assertEquals("https://books.example.com/opds/series.xml", nav.navigationHref)
        assertEquals(42, nav.navigationCount)
    }

    @Test
    fun `parse OPDS 2_0 JSON feed with navigation, publications, groups, and facets`() {
        val json = """
            {
              "metadata": {
                "title": { "en": "OPDS 2 Catalog" },
                "subtitle": "Modern Feed"
              },
              "links": [
                { "rel": "self", "href": "/opds/v2", "type": "application/opds+json" },
                { "rel": "next", "href": "/opds/v2?page=2", "type": "application/opds+json" },
                { "rel": "search", "href": "/opds/v2/search{?query}", "type": "application/opds+json", "templated": true }
              ],
              "navigation": [
                { "title": "Manga", "href": "/opds/v2/manga", "type": "application/opds+json", "properties": { "numberOfItems": 8 } }
              ],
              "publications": [
                {
                  "metadata": {
                    "identifier": "urn:comic:1",
                    "title": "Vinland Saga Vol. 1",
                    "author": { "name": "Makoto Yukimura" },
                    "description": "Viking tale."
                  },
                  "links": [
                    { "rel": "http://opds-spec.org/acquisition", "href": "/books/vinland-1.cbz", "type": "application/vnd.comicbook+zip" },
                    { "rel": "http://opds-spec.org/acquisition", "href": "/books/vinland-1.pdf", "type": "application/pdf" }
                  ],
                  "images": [
                    { "href": "/images/vinland-full.jpg", "width": 1200 },
                    { "href": "/images/vinland-thumb.jpg", "width": 300 }
                  ]
                }
              ],
              "facets": [
                {
                  "metadata": { "title": "Format" },
                  "links": [
                    { "rel": ["self"], "title": "All", "href": "/opds/v2", "properties": { "numberOfItems": 10 } },
                    { "title": "CBZ", "href": "/opds/v2?format=cbz", "properties": { "numberOfItems": 6 } }
                  ]
                }
              ]
            }
        """.trimIndent()

        val feed = OpdsFeedParser.parse(
            body = json,
            baseUrl = "https://comics.example.com/opds/v2",
            contentType = "application/opds+json",
        ).getOrThrow()

        assertEquals(OpdsFeedVersion.OPDS_2, feed.version)
        assertEquals("OPDS 2 Catalog", feed.title)
        assertEquals("Modern Feed", feed.subtitle)
        assertEquals("https://comics.example.com/opds/v2?page=2", feed.nextPageUrl)
        assertNotNull(feed.searchLink)
        assertTrue(feed.searchLink!!.isTemplate)

        assertEquals(2, feed.entries.size)
        val nav = feed.entries[0]
        assertTrue(nav.isNavigation)
        assertEquals("Manga", nav.title)
        assertEquals(8, nav.navigationCount)

        val pub = feed.entries[1]
        assertTrue(pub.isPublication)
        assertEquals("Vinland Saga Vol. 1", pub.title)
        assertEquals(listOf("Makoto Yukimura"), pub.authors)
        assertEquals("https://comics.example.com/images/vinland-thumb.jpg", pub.thumbnailUrl)
        assertEquals("https://comics.example.com/images/vinland-full.jpg", pub.coverUrl)
        assertEquals(2, pub.supportedAcquisitions.size)
        assertEquals(ContentFormat.ARCHIVE, pub.supportedAcquisitions[0].format)
        assertEquals(ContentFormat.PDF, pub.supportedAcquisitions[1].format)

        assertEquals(1, feed.facets.size)
        assertEquals("Format", feed.facets[0].title)
        assertTrue(feed.facets[0].facets[0].isActive)
        assertFalse(feed.facets[0].facets[1].isActive)
    }

    @Test
    fun `empty or malformed feed returns failure`() {
        assertTrue(OpdsFeedParser.parse("", "https://example.com/opds").isFailure)
        assertTrue(OpdsFeedParser.parse("<html><body>Not OPDS</body></html>", "https://example.com/opds").isFailure)
        assertNull(OpenSearchParser.parseSearchTemplate("<root/>", "https://example.com/"))
    }
}
