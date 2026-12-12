package dev.vikingsen.runereader.core.model

const val DEFAULT_LEGACY_SERVER_ID = "default"

data class ServerProfile(
    val id: String,
    val name: String,
    val serverUrl: String,
    val username: String,
    val selectedLibraryId: Int? = null,
    val createdAtEpochMs: Long = 0L,
)

fun defaultServerProfileName(serverUrl: String): String {
    val withoutScheme = serverUrl
        .trim()
        .removePrefix("https://")
        .removePrefix("http://")
    val hostAndPort = withoutScheme.substringBefore('/').substringBefore('?').substringBefore('#')
    return hostAndPort.ifBlank { serverUrl.trim() }
}
