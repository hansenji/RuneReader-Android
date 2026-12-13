package dev.vikingsen.runereader.core.model

enum class KosyncServerType {
    /** Standard KOSync server (sync.koreader.rocks, koreader-sync-server) using x-auth-user + MD5 x-auth-key headers. */
    STANDARD,

    /** Calibre-Web-Automated (/kosync) using HTTP Basic Auth with CWA credentials. */
    CALIBRE_WEB_AUTOMATED,

    /** Kavita KOReader Sync (/api/koreader/<AuthKey>) using KOSync headers. */
    KAVITA,
}

enum class KosyncDocumentMatchMode {
    /** KOReader default "Binary" strategy: partial MD5 of sampled file chunks. */
    PARTIAL_MD5,

    /** KOReader "Filename" strategy: MD5 of the book's filename. */
    FILENAME,
}

data class KosyncConfig(
    val enabled: Boolean = false,
    val serverType: KosyncServerType = KosyncServerType.STANDARD,
    val serverUrl: String = "",
    val username: String = "",
    val deviceName: String = "Rune Reader",
    val deviceId: String = "",
    val matchMode: KosyncDocumentMatchMode = KosyncDocumentMatchMode.PARTIAL_MD5,
) {
    val isConfigured: Boolean
        get() = serverUrl.isNotBlank() && (
            serverType == KosyncServerType.KAVITA || username.isNotBlank()
        )
}

data class KosyncRemoteProgress(
    val document: String,
    val progress: String,
    val percentage: Double,
    val device: String,
    val deviceId: String,
    val timestampEpochSeconds: Long,
)
