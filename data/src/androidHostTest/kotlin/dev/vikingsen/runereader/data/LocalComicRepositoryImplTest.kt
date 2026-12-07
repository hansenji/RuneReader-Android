package dev.vikingsen.runereader.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.vikingsen.runereader.core.archive.CbzArchiveExtractor
import dev.vikingsen.runereader.core.database.RuneReaderDatabase
import dev.vikingsen.runereader.core.database.entity.SeriesReaderOverrideEntity
import dev.vikingsen.runereader.data.repository.LocalComicRepositoryImpl
import io.mockk.every
import io.mockk.spyk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

@RunWith(OfflineRobolectricRunner::class)
@Config(sdk = [34])
class LocalComicRepositoryImplTest {

    private lateinit var context: Context
    private lateinit var db: RuneReaderDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        File(context.filesDir, "local_comics").deleteRecursively()
        File(context.filesDir, "local_covers").deleteRecursively()
        db = Room.inMemoryDatabaseBuilder(context, RuneReaderDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
        File(context.filesDir, "local_comics").deleteRecursively()
        File(context.filesDir, "local_covers").deleteRecursively()
    }

    @Test
    fun `transient ACTION_VIEW content URI copies CBZ to filesDir local_comics and extracts cover`() = runTest {
        val sourceCbz = createTestCbz(
            destFile = File(context.cacheDir, "shared_issue.cbz"),
            pages = listOf(
                "001_cover.png" to createPngBytes(600, 900),
                "002_page.png" to createPngBytes(600, 900),
                "003_page.png" to createPngBytes(600, 900),
            ),
        )
        val contentUri = Uri.parse("content://com.gmail.attachments/1234/issue.cbz")

        val mockContentResolver = spyk(context.contentResolver)
        every {
            mockContentResolver.takePersistableUriPermission(contentUri, any())
        } throws SecurityException("No persistable permission")
        every { mockContentResolver.openInputStream(contentUri) } answers {
            sourceCbz.inputStream()
        }

        val spyContext = spyk(context)
        every { spyContext.contentResolver } returns mockContentResolver

        val repo = LocalComicRepositoryImpl(
            context = spyContext,
            localComicDao = db.localComicDao(),
            readingProgressDao = db.readingProgressDao(),
            seriesReaderOverrideDao = db.seriesReaderOverrideDao(),
            archiveExtractor = CbzArchiveExtractor(spyContext),
            clock = { 5_000L },
        )

        val importedResult = repo.importFromUri(contentUri.toString(), isActionView = true)
        assertTrue(importedResult.isSuccess)
        val imported = importedResult.getOrThrow()

        assertTrue(imported.uri.startsWith("file://"))
        val copiedPath = Uri.parse(imported.uri).path!!
        assertTrue(copiedPath.startsWith(File(context.filesDir, "local_comics").absolutePath))
        assertTrue(File(copiedPath).exists())
        assertEquals(3, imported.pageCount)
        assertNotNull(imported.coverCachePath)
        assertTrue(File(imported.coverCachePath!!).exists())

        val observed = repo.observeLocalComics().first()
        assertEquals(1, observed.size)
        assertEquals(imported.id, observed.first().id)

        // Save a reader override for this local comic and ensure delete cleans it up too
        db.seriesReaderOverrideDao().upsert(
            SeriesReaderOverrideEntity(
                id = SeriesReaderOverrideEntity.localKey(imported.id),
                localComicId = imported.id,
                readerModeValue = "RTL",
                updatedAtEpochMs = 5_000L,
            ),
        )
        assertNotNull(db.seriesReaderOverrideDao().getByLocalComicId(imported.id))

        // Delete removes DB row, reader override, copied archive, and cover
        repo.deleteLocalComic(imported.id)
        assertTrue(repo.observeLocalComics().first().isEmpty())
        assertNull(db.seriesReaderOverrideDao().getByLocalComicId(imported.id))
        assertFalse(File(copiedPath).exists())
        assertFalse(File(imported.coverCachePath!!).exists())

        sourceCbz.delete()
    }

    @Test
    fun `re-importing file URI preserves LocalComic id`() = runTest {
        val externalFile = createTestCbz(
            destFile = File(context.cacheDir, "external_volume.cbz"),
            pages = listOf(
                "01.png" to createPngBytes(500, 750),
                "02.png" to createPngBytes(500, 750),
            ),
        )

        val repo = LocalComicRepositoryImpl(
            context = context,
            localComicDao = db.localComicDao(),
            readingProgressDao = db.readingProgressDao(),
            seriesReaderOverrideDao = db.seriesReaderOverrideDao(),
            archiveExtractor = CbzArchiveExtractor(context),
            clock = { 10_000L },
        )

        val first = repo.importFromUri(Uri.fromFile(externalFile).toString()).getOrThrow()
        assertEquals("external_volume", first.title)

        val second = repo.importFromUri(Uri.fromFile(externalFile).toString()).getOrThrow()
        assertEquals(first.id, second.id)
        assertEquals(1, repo.observeLocalComics().first().size)

        externalFile.delete()
    }
}
