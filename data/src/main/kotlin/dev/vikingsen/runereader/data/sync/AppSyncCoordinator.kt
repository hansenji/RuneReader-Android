package dev.vikingsen.runereader.data.sync

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import dev.vikingsen.runereader.domain.network.NetworkMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class AppSyncCoordinator(
    private val networkMonitor: NetworkMonitor,
    private val progressSyncEngine: ProgressSyncEngine,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val onResumePendingDownloads: suspend () -> Unit = {},
) : DefaultLifecycleObserver {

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

        scope.launch(Dispatchers.Main.immediate) {
            runCatching {
                ProcessLifecycleOwner.get().lifecycle.addObserver(this@AppSyncCoordinator)
            }
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        scope.launch {
            if (networkMonitor.isOnline.value) {
                progressSyncEngine.flushDirtyProgress()
                runCatching { onResumePendingDownloads() }
            }
        }
    }
}
