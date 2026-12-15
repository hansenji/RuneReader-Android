package dev.vikingsen.runereader.core.network

import io.ktor.client.plugins.logging.Logger

class SanitizedKtorLogger(
    private val delegate: (String) -> Unit = { message -> println("$TAG: $message") },
) : Logger {

    override fun log(message: String) {
        delegate(sanitize(message))
    }

    companion object {
        const val TAG = "KavitaHttp"

        private val AUTH_HEADER_REGEX = Regex("""(?i)(Authorization:\s*(?:Bearer\s+)?)[^\r\n]+""")
        private val KOSYNC_KEY_HEADER_REGEX = Regex("""(?i)(x-auth-key:\s*)[^\r\n]+""")
        private val API_KEY_QUERY_REGEX = Regex("""(?i)(apiKey=)[^&\s\r\n]+""")

        // Kavita embeds the user's auth key as a path segment in KOReader sync and OPDS URLs.
        private val KAVITA_PATH_KEY_REGEX = Regex("""(?i)(/api/(?:koreader|opds)/)[^/?#\s]+""")
        private val JSON_SECRET_REGEX = Regex("""(?i)("(?:password|token|refreshToken|apiKey)"\s*:\s*")[^"]*(")""")

        fun sanitize(message: String): String {
            var sanitized = AUTH_HEADER_REGEX.replace(message, "$1***")
            sanitized = KOSYNC_KEY_HEADER_REGEX.replace(sanitized, "$1***")
            sanitized = API_KEY_QUERY_REGEX.replace(sanitized, "$1***")
            sanitized = KAVITA_PATH_KEY_REGEX.replace(sanitized, "$1***")
            sanitized = JSON_SECRET_REGEX.replace(sanitized, "$1***$2")
            return sanitized
        }
    }
}
