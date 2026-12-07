package dev.vikingsen.runereader.data.sync

interface ProgressSyncScheduler {
    fun scheduleSync()
}

object NoOpProgressSyncScheduler : ProgressSyncScheduler {
    override fun scheduleSync() = Unit
}
