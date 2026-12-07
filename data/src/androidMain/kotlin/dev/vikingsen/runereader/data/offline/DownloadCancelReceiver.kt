package dev.vikingsen.runereader.data.offline

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext

class DownloadCancelReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_CANCEL_ALL_DOWNLOADS) return
        val downloadManager = GlobalContext.getOrNull()?.get<PinnedDownloadManager>() ?: return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                downloadManager.cancelAllPendingDownloads()
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_CANCEL_ALL_DOWNLOADS =
            "dev.vikingsen.runereader.action.CANCEL_ALL_DOWNLOADS"
    }
}
