package dev.vikingsen.runereader.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import dev.vikingsen.runereader.core.database.RuneReaderDatabase
import dev.vikingsen.runereader.core.model.ReadingProgress
import dev.vikingsen.runereader.core.network.KavitaRemoteDataSource
import dev.vikingsen.runereader.core.network.UnauthenticatedException
import dev.vikingsen.runereader.data.sync.ProgressSyncEngine
import dev.vikingsen.runereader.data.sync.ProgressSyncScheduler
import dev.vikingsen.runereader.data.sync.ProgressSyncWorker
import dev.vikingsen.runereader.data.sync.WorkManagerProgressSyncScheduler
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProgressSyncWorkerTest {

    private lateinit var context: Context
    private lateinit var db: RuneReaderDatabase
    private lateinit var remoteDataSource: KavitaRemoteDataSource
    private lateinit var testScope: CoroutineScope
    private var scheduledCount = 0

    @Before
    fun setUp() {
        stopKoin()
        context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        db = Room.inMemoryDatabaseBuilder(context, RuneReaderDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        remoteDataSource = mockk(relaxed = true)
        testScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        scheduledCount = 0
    }

    @After
    fun tearDown() {
        stopKoin()
        testScope.cancel()
        db.close()
    }

    @Test
    fun failedRemoteSaveSchedulesBackgroundSyncOnTransientErrorOnly() = runTest {
        val scheduler = object : ProgressSyncScheduler {
            override fun scheduleSync() {
                scheduledCount++
            }
        }
        val engine = ProgressSyncEngine(
            readingProgressDao = db.readingProgressDao(),
            chapterDao = db.chapterDao(),
            remoteDataSource = remoteDataSource,
            syncScheduler = scheduler,
            scope = testScope,
            localDebounceMs = 0L,
            remoteDebounceMs = 0L,
        )

        coEvery { remoteDataSource.saveProgress("default", any()) } throws IOException("Offline")
        engine.saveProgress(
            ReadingProgress(
                id = "kavita_default_10",
                serverId = "default",
                chapterId = 10,
                seriesId = 1,
                volumeId = 2,
                libraryId = 3,
                pageNum = 4,
                totalPages = 20,
                updatedAtEpochMs = 1_000L,
            ),
            immediate = true,
        )
        assertEquals(1, scheduledCount)
        assertTrue(db.readingProgressDao().getByChapterId("default", 10)!!.isDirty)

        coEvery { remoteDataSource.saveProgress("default", any()) } throws UnauthenticatedException()
        engine.saveProgress(
            ReadingProgress(
                id = "kavita_default_10",
                serverId = "default",
                chapterId = 10,
                seriesId = 1,
                volumeId = 2,
                libraryId = 3,
                pageNum = 5,
                totalPages = 20,
                updatedAtEpochMs = 2_000L,
            ),
            immediate = true,
        )
        assertEquals(1, scheduledCount)
    }

    @Test
    fun workerFlushesDirtyProgressAndReturnsExpectedResult() = runTest {
        val engine = ProgressSyncEngine(
            readingProgressDao = db.readingProgressDao(),
            chapterDao = db.chapterDao(),
            remoteDataSource = remoteDataSource,
            scope = testScope,
            localDebounceMs = 0L,
            remoteDebounceMs = 0L,
        )
        startKoin {
            modules(module { single { engine } })
        }

        // Seed dirty progress
        coEvery { remoteDataSource.saveProgress("default", any()) } throws IOException("Offline")
        engine.saveProgress(
            ReadingProgress(
                id = "kavita_default_42",
                serverId = "default",
                chapterId = 42,
                seriesId = 1,
                volumeId = 2,
                libraryId = 3,
                pageNum = 7,
                totalPages = 20,
                updatedAtEpochMs = 3_000L,
            ),
            immediate = true,
        )
        assertTrue(db.readingProgressDao().getByChapterId("default", 42)!!.isDirty)

        // 1. Transient failure -> Result.retry()
        val retryWorker = TestListenableWorkerBuilder<ProgressSyncWorker>(context).build()
        assertEquals(ListenableWorker.Result.retry(), retryWorker.doWork())
        assertTrue(db.readingProgressDao().getByChapterId("default", 42)!!.isDirty)

        // 2. Unauthenticated failure -> Result.failure()
        coEvery { remoteDataSource.saveProgress("default", any()) } throws UnauthenticatedException()
        val failWorker = TestListenableWorkerBuilder<ProgressSyncWorker>(context).build()
        assertEquals(ListenableWorker.Result.failure(), failWorker.doWork())

        // 3. Recovery -> Result.success() and isDirty cleared
        coEvery { remoteDataSource.saveProgress("default", any()) } returns Unit
        val successWorker = TestListenableWorkerBuilder<ProgressSyncWorker>(context).build()
        assertEquals(ListenableWorker.Result.success(), successWorker.doWork())
        assertFalse(db.readingProgressDao().getByChapterId("default", 42)!!.isDirty)
    }

    @Test
    fun schedulerEnqueuesUniqueConnectedWork() {
        val scheduler = WorkManagerProgressSyncScheduler(context)
        scheduler.scheduleSync()

        val workInfos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(WorkManagerProgressSyncScheduler.UNIQUE_WORK_NAME)
            .get()
        assertEquals(1, workInfos.size)
        assertEquals(WorkInfo.State.ENQUEUED, workInfos.first().state)
        assertEquals(NetworkType.CONNECTED, workInfos.first().constraints.requiredNetworkType)
    }
}
