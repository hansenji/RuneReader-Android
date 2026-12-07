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
    fun insertsQueriesAndClearsKavitaDataOnJvm() = runTest {
        database.libraryDao().upsertAll(listOf(LibraryEntity(id = 1, name = "Manga", typeValue = 0)))
        database.seriesReaderOverrideDao().upsert(
            SeriesReaderOverrideEntity(
                id = "series:10",
                seriesId = 10,
                localComicId = null,
                readerModeValue = "RTL",
                fitModeValue = "WIDTH",
                doublePageModeValue = null,
                coverOffsetEnabled = true,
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

        assertEquals(1, database.libraryDao().observeAll().first().size)
        assertEquals("RTL", database.seriesReaderOverrideDao().getBySeriesId(10)?.readerModeValue)

        database.clearKavitaUserData()

        assertEquals(0, database.libraryDao().observeAll().first().size)
        assertNull(database.seriesReaderOverrideDao().getBySeriesId(10))
        assertEquals("Sample", database.localComicDao().getById(localId)?.title)
    }
}
