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
    fun scheduleDownloads(wifiOnly: Boolean = false, replaceExisting: Boolean = false)
    fun cancelDownloads()
}

object NoOpPinnedDownloadScheduler : PinnedDownloadScheduler {
    override fun scheduleDownloads(wifiOnly: Boolean, replaceExisting: Boolean) = Unit
    override fun cancelDownloads() = Unit
}

class WorkManagerPinnedDownloadScheduler(
    private val context: Context,
) : PinnedDownloadScheduler {

    override fun scheduleDownloads(wifiOnly: Boolean, replaceExisting: Boolean) {
        runCatching {
            val networkType = if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(networkType)
                .build()

            val request = OneTimeWorkRequestBuilder<PinnedDownloadWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
                .build()

            val policy = if (replaceExisting) {
                ExistingWorkPolicy.REPLACE
            } else {
                ExistingWorkPolicy.APPEND_OR_REPLACE
            }

            WorkManager.getInstance(context)
                .enqueueUniqueWork(UNIQUE_WORK_NAME, policy, request)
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
