package dev.vikingsen.runereader.data.offline

interface PinnedDownloadScheduler {
    fun scheduleDownloads(wifiOnly: Boolean = false, replaceExisting: Boolean = false)
    fun cancelDownloads()
}

object NoOpPinnedDownloadScheduler : PinnedDownloadScheduler {
    override fun scheduleDownloads(wifiOnly: Boolean, replaceExisting: Boolean) = Unit
    override fun cancelDownloads() = Unit
}
