package dev.vikingsen.runereader.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SourceModelsTest {

    @Test
    fun `ContentSourceIds round-trips kavita and opds ids`() {
        val kavitaId = ContentSourceIds.kavita("srv-1")
        assertEquals("kavita:srv-1", kavitaId)
        assertEquals("srv-1", ContentSourceIds.parseKavitaServerId(kavitaId))
        assertNull(ContentSourceIds.parseOpdsCatalogId(kavitaId))

        val opdsId = ContentSourceIds.opds("cat-1")
        assertEquals("opds:cat-1", opdsId)
        assertEquals("cat-1", ContentSourceIds.parseOpdsCatalogId(opdsId))
        assertNull(ContentSourceIds.parseKavitaServerId(opdsId))

        assertNull(ContentSourceIds.parseKavitaServerId(ContentSourceIds.LOCAL))
        assertNull(ContentSourceIds.parseOpdsCatalogId(ContentSourceIds.LOCAL))
    }

    @Test
    fun `ContentSource exposes stable ids and display names`() {
        val kavita = ContentSource.Kavita(
            ServerProfile(
                id = "srv-1",
                name = "Home Kavita",
                serverUrl = "https://kavita.example.com",
                username = "reader",
            ),
        )
        val opds = ContentSource.Opds(
            OpdsCatalogProfile(
                id = "cat-1",
                name = "Calibre-Web",
                catalogUrl = "https://books.example.com/opds",
                username = "alice",
            ),
        )

        assertEquals("kavita:srv-1", kavita.id)
        assertEquals("Home Kavita", kavita.displayName)
        assertEquals("reader", kavita.subtitle)

        assertEquals("opds:cat-1", opds.id)
        assertEquals("Calibre-Web", opds.displayName)
        assertEquals("alice", opds.subtitle)

        assertEquals("local", ContentSource.Local.id)
        assertEquals("Local & Downloads", ContentSource.Local.displayName)
    }

    @Test
    fun `ReaderTarget resolves sourceId for Kavita, OPDS-sourced Local, and pure Local`() {
        val kavitaTarget = ReaderTarget.KavitaChapter(
            serverId = "srv-1",
            chapterId = 10,
            seriesId = 20,
            volumeId = 30,
            libraryId = 40,
        )
        assertEquals("kavita:srv-1", kavitaTarget.sourceId)

        val opdsBookTarget = ReaderTarget.LocalComic(
            localComicId = 5L,
            sourceOpdsCatalogId = "cat-1",
        )
        assertEquals("opds:cat-1", opdsBookTarget.sourceId)

        val pureLocalTarget = ReaderTarget.LocalComic(localComicId = 6L)
        assertEquals("local", pureLocalTarget.sourceId)
    }

    @Test
    fun `ContinueReadingItem computes progress fractions and sourceIds`() {
        val series = Series(
            serverId = "srv-1",
            id = 7,
            name = "Saga",
            sortName = "Saga",
            libraryId = 1,
            format = ContentFormat.ARCHIVE,
            pages = 100,
            pagesRead = 45,
        )
        val kavitaItem = ContinueReadingItem.KavitaSeries(
            series = series,
            isDownloaded = true,
            sourceLabel = "Home Kavita",
        )
        assertEquals("kavita:srv-1", kavitaItem.sourceId)
        assertEquals(0.45f, kavitaItem.progressFraction, 0.001f)

        val localBook = LocalComic(
            id = 99L,
            uri = "file:///book.epub",
            title = "Dune",
            pageCount = 10,
            lastOpenedAtEpochMs = 1000L,
            createdAtEpochMs = 500L,
            currentPage = 4,
            sourceOpdsCatalogId = "cat-1",
        )
        val localItem = ContinueReadingItem.LocalBook(
            comic = localBook,
            sourceLabel = "Calibre-Web",
        )
        assertEquals("opds:cat-1", localItem.sourceId)
        assertEquals(0.5f, localItem.progressFraction, 0.001f)
    }
}
