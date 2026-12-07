package dev.vikingsen.runereader.data.offline

import android.app.ForegroundServiceStartNotAllowedException
import android.content.Context
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import org.koin.core.context.GlobalContext

class PinnedDownloadWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    private val notificationHelper = DownloadNotificationHelper(appContext)

    override suspend fun getForegroundInfo(): ForegroundInfo =
        notificationHelper.createForegroundInfo(
            DownloadNotificationState(
                seriesName = "",
                chapterTitle = "",
                completedChapters = 0,
                totalChapters = 1,
                chapterProgressPercent = -1,
            ),
        )

    override suspend fun doWork(): Result {
        val downloadManager = GlobalContext.getOrNull()?.get<PinnedDownloadManager>()
            ?: return Result.retry()

        if (!downloadManager.hasPendingDownloads()) {
            return Result.success()
        }

        val outcome = downloadManager.processPendingDownloads { state ->
            trySetForeground(state)
        }

        return when (outcome) {
            DownloadQueueOutcome.COMPLETED -> Result.success()
            DownloadQueueOutcome.RETRY -> Result.retry()
            DownloadQueueOutcome.AUTH_FAILED -> Result.failure()
        }
    }

    private suspend fun trySetForeground(state: DownloadNotificationState) {
        val foregroundInfo = notificationHelper.createForegroundInfo(state)
        try {
            setForeground(foregroundInfo)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                e is ForegroundServiceStartNotAllowedException
            ) {
                return
            }
            if (e is IllegalStateException) {
                return
            }
            throw e
        }
    }
}
