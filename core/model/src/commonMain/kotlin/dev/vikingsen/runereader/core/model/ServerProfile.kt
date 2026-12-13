package dev.vikingsen.runereader.core.model

const val DEFAULT_LEGACY_SERVER_ID = "default"

enum class ServerType {
    /** Native Kavita server (REST API + optional KOSync via /api/koreader/<AuthKey>). */
    KAVITA,

    /** Calibre-Web / Calibre-Web-Automated server (OPDS catalog + optional KOSync via /kosync). */
    CALIBRE_WEB,

    /** Generic OPDS 1.2 / 2.0 catalog without built-in KOSync. */
    GENERIC_OPDS,
}

data class ServerProfile(
    val id: String,
    val name: String,
    val serverUrl: String,
    val username: String,
    val selectedLibraryId: Int? = null,
    val createdAtEpochMs: Long = 0L,
    val kosyncEnabled: Boolean = false,
)

fun defaultServerProfileName(serverUrl: String): String {
    val withoutScheme = serverUrl
        .trim()
        .removePrefix("https://")
        .removePrefix("http://")
    val hostAndPort = withoutScheme.substringBefore('/').substringBefore('?').substringBefore('#')
    return hostAndPort.ifBlank { serverUrl.trim() }
}
