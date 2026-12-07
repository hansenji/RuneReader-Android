package dev.vikingsen.runereader.data.sync

import dev.vikingsen.runereader.domain.network.NetworkMonitor
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

internal expect fun registerAppForegroundObserver(
    scope: CoroutineScope,
    onForeground: () -> Unit,
)

class AppSyncCoordinator(
    private val networkMonitor: NetworkMonitor,
    private val progressSyncEngine: ProgressSyncEngine,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val onResumePendingDownloads: suspend () -> Unit = {},
) {

    @Volatile
    private var started = false

    fun start() {
        if (started) return
        started = true

        scope.launch {
            var wasOnline = networkMonitor.isOnline.value
            networkMonitor.isOnline.collect { online ->
                if (online && !wasOnline) {
                    progressSyncEngine.flushDirtyProgress()
                    runCatching { onResumePendingDownloads() }
                }
                wasOnline = online
            }
        }

        registerAppForegroundObserver(scope) {
            onAppForegrounded()
        }
    }

    fun onAppForegrounded() {
        scope.launch {
            if (networkMonitor.isOnline.value) {
                progressSyncEngine.flushDirtyProgress()
                runCatching { onResumePendingDownloads() }
            }
        }
    }
}
