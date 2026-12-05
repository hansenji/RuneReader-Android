package dev.vikingsen.runereader.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

interface ProgressSyncScheduler {
    fun scheduleSync()
}

object NoOpProgressSyncScheduler : ProgressSyncScheduler {
    override fun scheduleSync() = Unit
}

class WorkManagerProgressSyncScheduler(
    private val context: Context,
) : ProgressSyncScheduler {

    override fun scheduleSync() {
        runCatching {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<ProgressSyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context)
                .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "rune_reader_progress_sync"
        private const val BACKOFF_SECONDS = 30L
    }
}
