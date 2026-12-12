package dev.vikingsen.runereader.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.vikingsen.runereader.core.database.RuneReaderDatabase
import dev.vikingsen.runereader.core.database.entity.ChapterDownloadEntity
import dev.vikingsen.runereader.core.database.entity.SeriesEntity
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.network.KavitaRemoteDataSource
import dev.vikingsen.runereader.core.network.createKavitaJson
import dev.vikingsen.runereader.core.network.dto.AppUserCollectionDto
import dev.vikingsen.runereader.core.network.dto.ChapterDto
import dev.vikingsen.runereader.core.network.dto.PagedSeriesResponse
import dev.vikingsen.runereader.core.network.dto.PaginationHeader
import dev.vikingsen.runereader.core.network.dto.ReadingListDto
import dev.vikingsen.runereader.core.network.dto.ReadingListItemDto
import dev.vikingsen.runereader.core.network.dto.SeriesDetailDto
import dev.vikingsen.runereader.core.network.dto.SeriesDto
import dev.vikingsen.runereader.core.network.dto.SeriesMetadataDto
import dev.vikingsen.runereader.core.network.dto.VolumeDto
import dev.vikingsen.runereader.data.repository.LibraryRepositoryImpl
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(OfflineRobolectricRunner::class)
@Config(sdk = [34])
class LibraryRepositoryImplTest {

    private lateinit var context: Context
    private lateinit var db: RuneReaderDatabase
    private lateinit var remoteDataSource: KavitaRemoteDataSource
    private lateinit var repo: LibraryRepositoryImpl

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, RuneReaderDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        remoteDataSource = mockk(relaxed = true)
        repo = LibraryRepositoryImpl(
            remoteDataSource = remoteDataSource,
            libraryDao = db.libraryDao(),
            seriesDao = db.seriesDao(),
            volumeDao = db.volumeDao(),
            chapterDao = db.chapterDao(),
            offlineCacheDao = db.offlineCacheDao(),
            homeShelfDao = db.homeShelfDao(),
            json = createKavitaJson(),
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `getSeriesDetail persists volumes and chapters, maps DownloadStatus, and falls back offline`() = runTest {
        db.offlineCacheDao().upsertChapterDownload(
            ChapterDownloadEntity(
                chapterId = 1001,
                seriesId = 10,
                volumeId = 100,
                seriesName = "Berserk",
                chapterTitle = "Ch 1",
                statusValue = DownloadStatus.DOWNLOADED.name,
                totalPages = 24,
                downloadedPages = 24,
                updatedAtEpochMs = 1_000L,
            ),
        )

        coEvery { remoteDataSource.getSeries("default", 10) } returns SeriesDto(
            id = 10,
            name = "Berserk",
            libraryId = 1,
            format = ContentFormat.ARCHIVE.kavitaValue,
            pages = 48,
            pagesRead = 10,
        )
        coEvery { remoteDataSource.getSeriesMetadata("default", 10) } returns SeriesMetadataDto(
            seriesId = 10,
            summary = "Dark fantasy",
        )
        coEvery { remoteDataSource.getSeriesDetail("default", 10) } returns SeriesDetailDto(
            volumes = listOf(
                VolumeDto(
                    id = 100,
                    seriesId = 10,
                    number = 1,
                    name = "Volume 1",
                    pages = 48,
                    pagesRead = 10,
                    chapters = listOf(
                        ChapterDto(id = 1001, volumeId = 100, seriesId = 10, number = "1", title = "Ch 1", pages = 24),
                        ChapterDto(id = 1002, volumeId = 100, seriesId = 10, number = "2", title = "Ch 2", pages = 24),
                    ),
                ),
            ),
        )

        val onlineDetail = repo.getSeriesDetail("default", 10).getOrThrow()
        assertEquals("Dark fantasy", onlineDetail.series.summary)
        assertEquals(1, onlineDetail.volumes.size)
        assertEquals(DownloadStatus.DOWNLOADED, onlineDetail.volumes[0].chapters[0].downloadStatus)
        assertEquals(DownloadStatus.NOT_DOWNLOADED, onlineDetail.volumes[0].chapters[1].downloadStatus)
        assertEquals(2, db.chapterDao().getBySeriesId("default", 10).size)

        // Now simulate offline: should reconstruct from Room caches
        coEvery { remoteDataSource.getSeries("default", 10) } throws IOException("Offline")
        val offlineDetail = repo.getSeriesDetail("default", 10).getOrThrow()
        assertEquals("Berserk", offlineDetail.series.name)
        assertEquals(1, offlineDetail.volumes.size)
        assertEquals(2, offlineDetail.volumes[0].chapters.size)
        assertEquals(DownloadStatus.DOWNLOADED, offlineDetail.volumes[0].chapters[0].downloadStatus)
    }

    @Test
    fun `getRecentlyUpdated preserves cached SeriesEntity progress and metadata`() = runTest {
        db.seriesDao().upsert(
            SeriesEntity(
                id = 42,
                libraryId = 1,
                libraryName = "Manga",
                name = "Berserk",
                localizedName = "Berserk Old",
                sortName = "berserk",
                summary = "Cached summary",
                formatValue = ContentFormat.ARCHIVE.kavitaValue,
                pages = 150,
                pagesRead = 75,
                minNumber = 1f,
                maxNumber = 41f,
                publicationStatus = 2,
                genresJson = """["Action"]""",
                tagsJson = """["Seinen"]""",
                writersJson = """["Miura"]""",
                isWantToRead = true,
                lastModifiedEpochMs = 1_000_000L,
                sortIndex = 5,
            ),
        )

        coEvery {
            remoteDataSource.getRecentlyUpdatedSeries("default", pageNumber = 1, pageSize = 20)
        } returns listOf(
            SeriesDto(
                id = 42,
                libraryId = 1,
                name = "Berserk Deluxe",
                localizedName = "Berserk JP",
                format = ContentFormat.ARCHIVE.kavitaValue,
                created = "2026-06-01T00:00:00Z",
            ),
            SeriesDto(
                id = 99,
                libraryId = 1,
                name = "New Series",
                format = ContentFormat.IMAGE.kavitaValue,
                created = "2026-06-02T00:00:00Z",
            ),
        )

        val result = repo.getRecentlyUpdated("default").getOrThrow()
        assertEquals(2, result.size)

        val updated = result.first { it.id == 42 }
        assertEquals("Berserk Deluxe", updated.name)
        assertEquals("Berserk JP", updated.localizedName)
        assertEquals(150, updated.pages)
        assertEquals(75, updated.pagesRead)
        assertTrue(updated.isWantToRead)
        assertEquals(2, updated.publicationStatus)
        assertEquals("Cached summary", updated.summary)
        assertEquals("Manga", updated.libraryName)
        assertEquals("berserk", updated.sortName)
        assertEquals(1f, updated.minNumber)
        assertEquals(41f, updated.maxNumber)
        assertEquals(listOf("Action"), updated.genres)
        assertEquals(listOf("Seinen"), updated.tags)
        assertEquals(listOf("Miura"), updated.writers)
        assertTrue(updated.lastModifiedEpochMs > 1_000_000L)

        val persisted = db.seriesDao().getById("default", 42)!!
        assertEquals(150, persisted.pages)
        assertEquals(75, persisted.pagesRead)
        assertTrue(persisted.isWantToRead)
        assertEquals(2, persisted.publicationStatus)
        assertEquals(0, persisted.sortIndex)

        val insertedNew = db.seriesDao().getById("default", 99)!!
        assertEquals("New Series", insertedNew.name)
        assertEquals(1, insertedNew.sortIndex)
    }

    @Test
    fun `resolveQuickLaunchTarget uses local Room cache before hitting network`() = runTest {
        db.seriesDao().upsert(
            SeriesEntity(
                id = 50,
                libraryId = 3,
                libraryName = "Manga",
                name = "Cached Series",
                localizedName = "",
                sortName = "cached series",
                summary = "",
                formatValue = ContentFormat.ARCHIVE.kavitaValue,
                pages = 60,
                pagesRead = 25,
                minNumber = 1f,
                maxNumber = 2f,
                publicationStatus = 0,
                genresJson = "[]",
                tagsJson = "[]",
                writersJson = "[]",
                isWantToRead = false,
                lastModifiedEpochMs = 0L,
                sortIndex = 0,
            ),
        )
        db.chapterDao().upsertAll(
            listOf(
                dev.vikingsen.runereader.core.database.entity.ChapterEntity(
                    id = 501,
                    volumeId = 500,
                    seriesId = 50,
                    number = "1",
                    minNumber = 1f,
                    maxNumber = 1f,
                    range = "1",
                    title = "Ch 1",
                    pages = 30,
                    pagesRead = 30,
                    isSpecial = false,
                    fileCount = 1,
                    lastReadingProgressUtcEpochMs = 0L,
                ),
                dev.vikingsen.runereader.core.database.entity.ChapterEntity(
                    id = 502,
                    volumeId = 500,
                    seriesId = 50,
                    number = "2",
                    minNumber = 2f,
                    maxNumber = 2f,
                    range = "2",
                    title = "Ch 2",
                    pages = 30,
                    pagesRead = 10,
                    isSpecial = false,
                    fileCount = 1,
                    lastReadingProgressUtcEpochMs = 0L,
                ),
            ),
        )

        val target = repo.resolveQuickLaunchTarget("default", 50).getOrThrow()!!
        assertEquals(502, target.chapterId)
        assertEquals(50, target.seriesId)
        assertEquals(500, target.volumeId)
        assertEquals(3, target.libraryId)
        io.mockk.coVerify(exactly = 0) { remoteDataSource.getContinuePoint(any(), any()) }
        io.mockk.coVerify(exactly = 0) { remoteDataSource.getSeriesDetail(any(), any()) }
    }

    @Test
    fun `resolveQuickLaunchTarget uses lightweight continue-point when not cached locally`() = runTest {
        db.seriesDao().upsert(
            SeriesEntity(
                id = 60,
                libraryId = 4,
                libraryName = "Comics",
                name = "Uncached Series",
                localizedName = "",
                sortName = "uncached series",
                summary = "",
                formatValue = ContentFormat.ARCHIVE.kavitaValue,
                pages = 40,
                pagesRead = 0,
                minNumber = 1f,
                maxNumber = 1f,
                publicationStatus = 0,
                genresJson = "[]",
                tagsJson = "[]",
                writersJson = "[]",
                isWantToRead = false,
                lastModifiedEpochMs = 0L,
                sortIndex = 0,
            ),
        )
        coEvery { remoteDataSource.getContinuePoint("default", 60) } returns ChapterDto(
            id = 601,
            volumeId = 600,
            number = "1",
            title = "Ch 1",
            pages = 20,
            pagesRead = 0,
        )

        val target = repo.resolveQuickLaunchTarget("default", 60).getOrThrow()!!
        assertEquals(601, target.chapterId)
        assertEquals(60, target.seriesId)
        assertEquals(600, target.volumeId)
        assertEquals(4, target.libraryId)
        io.mockk.coVerify(exactly = 1) { remoteDataSource.getContinuePoint("default", 60) }
        io.mockk.coVerify(exactly = 0) { remoteDataSource.getSeriesDetail(any(), any()) }
    }

    @Test
    fun `home shelves persist to Room in server order and survive failed refresh`() = runTest {
        coEvery { remoteDataSource.getOnDeck("default", 0, 1, 20) } returns listOf(
            SeriesDto(id = 20, libraryId = 1, name = "Saga", format = ContentFormat.ARCHIVE.kavitaValue, pages = 100, pagesRead = 10),
            SeriesDto(id = 10, libraryId = 1, name = "Berserk", format = ContentFormat.ARCHIVE.kavitaValue, pages = 200, pagesRead = 50),
        )
        coEvery { remoteDataSource.getRecentlyUpdatedSeries("default", 1, 20) } returns listOf(
            SeriesDto(id = 10, libraryId = 1, name = "Berserk", format = ContentFormat.ARCHIVE.kavitaValue, pages = 200, pagesRead = 50),
        )
        coEvery { remoteDataSource.getRecentlyAddedSeries("default", 0, 1, 20) } returns listOf(
            SeriesDto(id = 30, libraryId = 1, name = "Dune", format = ContentFormat.EPUB.kavitaValue, pages = 300, pagesRead = 0),
        )
        coEvery { remoteDataSource.getWantToRead("default", 1, 50) } returns listOf(
            SeriesDto(id = 40, libraryId = 1, name = "Monstress", format = ContentFormat.ARCHIVE.kavitaValue, pages = 120, pagesRead = 0),
        )
        coEvery { remoteDataSource.getCollections("default", false) } returns listOf(
            AppUserCollectionDto(id = 1, title = "Sci-Fi", itemCount = 4, promoted = true),
            AppUserCollectionDto(id = 2, title = "Fantasy", itemCount = 7, promoted = false),
        )
        coEvery { remoteDataSource.getReadingLists("default") } returns listOf(
            ReadingListDto(id = 11, title = "Weekend", itemCount = 3, promoted = false),
        )

        assertTrue(repo.getOnDeck("default").isSuccess)
        assertTrue(repo.getRecentlyUpdated("default").isSuccess)
        assertTrue(repo.getRecentlyAdded("default").isSuccess)
        assertTrue(repo.getWantToRead("default").isSuccess)
        assertTrue(repo.getCollections("default").isSuccess)
        assertTrue(repo.getReadingLists("default").isSuccess)

        assertEquals(listOf(20, 10), repo.observeOnDeck("default").first().map { it.id })
        assertEquals(listOf(10), repo.observeRecentlyUpdated("default").first().map { it.id })
        assertEquals(listOf(30), repo.observeRecentlyAdded("default").first().map { it.id })
        assertEquals(listOf(40), repo.observeWantToRead("default").first().map { it.id })
        assertEquals(listOf("Sci-Fi", "Fantasy"), repo.observeCollections("default").first().map { it.title })
        assertEquals(listOf("Weekend"), repo.observeReadingLists("default").first().map { it.title })

        // Failed refresh preserves cached Room data
        coEvery { remoteDataSource.getOnDeck("default", 0, 1, 20) } throws IOException("Offline")
        assertTrue(repo.getOnDeck("default").isFailure)
        assertEquals(listOf(20, 10), repo.observeOnDeck("default").first().map { it.id })

        // setWantToRead(false) removes series from Want To Read shelf immediately
        coEvery { remoteDataSource.removeWantToRead("default", listOf(40)) } returns Unit
        assertTrue(repo.setWantToRead("default", 40, false).isSuccess)
        assertTrue(repo.observeWantToRead("default").first().isEmpty())

        // clearKavitaUserData clears all cached home shelves
        db.clearKavitaUserData()
        assertTrue(repo.observeOnDeck("default").first().isEmpty())
        assertTrue(repo.observeCollections("default").first().isEmpty())
        assertTrue(repo.observeReadingLists("default").first().isEmpty())
    }

    @Test
    fun `series detail, collection series, and reading list items observe Room as source of truth`() = runTest {
        coEvery { remoteDataSource.getSeriesAllV2("default", pageNumber = 1, pageSize = 100, filter = any()) } returns PagedSeriesResponse(
            items = listOf(
                SeriesDto(id = 70, libraryId = 1, name = "Monstress", format = ContentFormat.ARCHIVE.kavitaValue, pages = 100, pagesRead = 10),
                SeriesDto(id = 71, libraryId = 1, name = "Saga", format = ContentFormat.ARCHIVE.kavitaValue, pages = 200, pagesRead = 50),
            ),
            pagination = PaginationHeader(currentPage = 1, itemsPerPage = 100, totalItems = 2, totalPages = 1),
        )
        coEvery { remoteDataSource.getReadingListItems("default", 9) } returns listOf(
            ReadingListItemDto(id = 2, readingListId = 9, seriesId = 71, seriesName = "Saga", volumeId = 1, chapterId = 20, order = 1),
            ReadingListItemDto(id = 1, readingListId = 9, seriesId = 70, seriesName = "Monstress", volumeId = 1, chapterId = 10, order = 0),
        )
        coEvery { remoteDataSource.getSeries("default", 70) } returns SeriesDto(
            id = 70,
            libraryId = 1,
            name = "Monstress",
            format = ContentFormat.ARCHIVE.kavitaValue,
            pages = 100,
            pagesRead = 10,
        )
        coEvery { remoteDataSource.getSeriesMetadata("default", 70) } returns SeriesMetadataDto(summary = "Fantasy epic")
        coEvery { remoteDataSource.getSeriesDetail("default", 70) } returns SeriesDetailDto(
            volumes = listOf(
                VolumeDto(
                    id = 700,
                    seriesId = 70,
                    number = 1,
                    name = "Vol. 1",
                    pages = 100,
                    pagesRead = 10,
                    chapters = listOf(
                        ChapterDto(id = 7001, volumeId = 700, seriesId = 70, number = "1", title = "Ch. 1", pages = 50, pagesRead = 10),
                    ),
                ),
            ),
        )

        assertTrue(repo.getSeriesInCollection("default", 5).isSuccess)
        assertTrue(repo.getReadingListItems("default", 9).isSuccess)
        assertTrue(repo.getSeriesDetail("default", 70).isSuccess)

        assertEquals(listOf(70, 71), repo.observeSeriesInCollection("default", 5).first().map { it.id })
        assertEquals(listOf(1, 2), repo.observeReadingListItems("default", 9).first().map { it.id })
        val observedDetail = repo.observeSeriesDetail("default", 70).first()!!
        assertEquals("Monstress", observedDetail.series.name)
        assertEquals("Fantasy epic", observedDetail.series.summary)
        assertEquals(1, observedDetail.volumes.size)
        assertEquals(7001, observedDetail.volumes.first().chapters.first().id)

        // Failed refreshes keep Room data intact
        coEvery { remoteDataSource.getSeriesAllV2("default", pageNumber = 1, pageSize = 100, filter = any()) } throws IOException("Offline")
        coEvery { remoteDataSource.getReadingListItems("default", 9) } throws IOException("Offline")
        assertTrue(repo.getSeriesInCollection("default", 5).isFailure)
        assertTrue(repo.getReadingListItems("default", 9).isFailure)
        assertEquals(listOf(70, 71), repo.observeSeriesInCollection("default", 5).first().map { it.id })
        assertEquals(listOf(1, 2), repo.observeReadingListItems("default", 9).first().map { it.id })

        db.clearKavitaUserData()
        assertTrue(repo.observeSeriesInCollection("default", 5).first().isEmpty())
        assertTrue(repo.observeReadingListItems("default", 9).first().isEmpty())
        assertEquals(null, repo.observeSeriesDetail("default", 70).first())
    }
}
