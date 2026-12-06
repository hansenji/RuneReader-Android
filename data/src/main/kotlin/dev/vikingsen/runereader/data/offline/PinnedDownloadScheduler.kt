package dev.vikingsen.runereader.data.offline

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

interface PinnedDownloadScheduler {
    fun scheduleDownloads()
    fun cancelDownloads()
}

object NoOpPinnedDownloadScheduler : PinnedDownloadScheduler {
    override fun scheduleDownloads() = Unit
    override fun cancelDownloads() = Unit
}

class WorkManagerPinnedDownloadScheduler(
    private val context: Context,
) : PinnedDownloadScheduler {

    override fun scheduleDownloads() {
        runCatching {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<PinnedDownloadWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context)
                .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }

    override fun cancelDownloads() {
        runCatching {
            WorkManager.getInstance(context)
                .cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "rune_reader_pinned_downloads"
        private const val BACKOFF_SECONDS = 30L
    }
}
