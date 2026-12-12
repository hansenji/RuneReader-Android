package dev.vikingsen.runereader.core.database

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import dev.vikingsen.runereader.core.database.entity.LibraryEntity
import dev.vikingsen.runereader.core.database.entity.LocalComicEntity
import dev.vikingsen.runereader.core.database.entity.SeriesReaderOverrideEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class JvmRuneReaderDatabaseTest {

    private lateinit var database: RuneReaderDatabase

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder<RuneReaderDatabase>()
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun insertsQueriesAndClearsServerScopedKavitaDataOnJvm() = runTest {
        database.libraryDao().upsertAll(
            listOf(
                LibraryEntity(serverId = "server-a", id = 1, name = "Manga A", typeValue = 0),
                LibraryEntity(serverId = "server-b", id = 1, name = "Comics B", typeValue = 1),
            ),
        )
        database.seriesReaderOverrideDao().upsert(
            SeriesReaderOverrideEntity(
                id = SeriesReaderOverrideEntity.kavitaKey("server-a", 10),
                serverId = "server-a",
                seriesId = 10,
                localComicId = null,
                readerModeValue = "RTL",
                fitModeValue = "WIDTH",
                doublePageModeValue = null,
                coverOffsetEnabled = true,
                updatedAtEpochMs = 1000L,
            ),
        )
        database.seriesReaderOverrideDao().upsert(
            SeriesReaderOverrideEntity(
                id = SeriesReaderOverrideEntity.kavitaKey("server-b", 10),
                serverId = "server-b",
                seriesId = 10,
                localComicId = null,
                readerModeValue = "LTR",
                fitModeValue = "SCREEN",
                doublePageModeValue = null,
                coverOffsetEnabled = false,
                updatedAtEpochMs = 1000L,
            ),
        )
        val localId = database.localComicDao().insert(
            LocalComicEntity(
                uri = "/tmp/sample.cbz",
                title = "Sample",
                pageCount = 10,
                coverCachePath = null,
                lastOpenedAtEpochMs = 2000L,
                createdAtEpochMs = 1000L,
            ),
        )

        assertEquals(listOf("Manga A"), database.libraryDao().observeAll("server-a").first().map { it.name })
        assertEquals(listOf("Comics B"), database.libraryDao().observeAll("server-b").first().map { it.name })
        assertEquals("RTL", database.seriesReaderOverrideDao().getBySeriesId("server-a", 10)?.readerModeValue)
        assertEquals("LTR", database.seriesReaderOverrideDao().getBySeriesId("server-b", 10)?.readerModeValue)

        // Clearing server-a must preserve server-b AND local comics
        database.clearServerData("server-a")

        assertEquals(0, database.libraryDao().observeAll("server-a").first().size)
        assertNull(database.seriesReaderOverrideDao().getBySeriesId("server-a", 10))
        assertEquals(listOf("Comics B"), database.libraryDao().observeAll("server-b").first().map { it.name })
        assertEquals("LTR", database.seriesReaderOverrideDao().getBySeriesId("server-b", 10)?.readerModeValue)
        assertEquals("Sample", database.localComicDao().getById(localId)?.title)

        // Clearing all Kavita user data wipes server-b too while preserving local comics
        database.clearKavitaUserData()
        assertEquals(0, database.libraryDao().observeAll("server-b").first().size)
        assertEquals("Sample", database.localComicDao().getById(localId)?.title)
    }
}
