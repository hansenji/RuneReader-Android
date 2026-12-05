package dev.vikingsen.runereader.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.vikingsen.runereader.core.network.UnauthenticatedException
import org.koin.core.context.GlobalContext

class ProgressSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val syncEngine = GlobalContext.getOrNull()?.get<ProgressSyncEngine>()
            ?: return Result.retry()

        return syncEngine.flushDirtyProgress().fold(
            onSuccess = { Result.success() },
            onFailure = { error ->
                if (error is UnauthenticatedException) {
                    Result.failure()
                } else {
                    Result.retry()
                }
            },
        )
    }
}
