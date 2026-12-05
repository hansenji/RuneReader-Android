package dev.vikingsen.runereader.domain.usecase

import java.net.URI

class NormalizeServerUrlUseCase {
    operator fun invoke(rawUrl: String): Result<String> {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Server URL cannot be blank"))
        }
        if (trimmed.any { it.isWhitespace() }) {
            return Result.failure(IllegalArgumentException("Server URL cannot contain whitespace"))
        }

        val withScheme = when {
            trimmed.startsWith("https://", ignoreCase = true) -> {
                "https://" + trimmed.substring("https://".length)
            }
            trimmed.startsWith("http://", ignoreCase = true) -> {
                "http://" + trimmed.substring("http://".length)
            }
            trimmed.contains("://") -> {
                return Result.failure(IllegalArgumentException("Server URL scheme must be http or https"))
            }
            else -> {
                "https://$trimmed"
            }
        }

        val cleaned = withScheme.trimEnd('/')
        val uri = try {
            URI(cleaned)
        } catch (e: Exception) {
            return Result.failure(IllegalArgumentException("Invalid server URL: ${e.message}", e))
        }

        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            return Result.failure(IllegalArgumentException("Server URL scheme must be http or https"))
        }

        val host = uri.host
        if (host.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("Server URL must contain a valid host"))
        }

        // Validate explicit port range when specified in authority
        val rawAuthority = uri.rawAuthority
        if (rawAuthority != null) {
            val hostPortSplitIndex = if (rawAuthority.startsWith("[")) {
                val closeBracket = rawAuthority.indexOf(']')
                if (closeBracket < 0) {
                    return Result.failure(IllegalArgumentException("Invalid IPv6 host in server URL"))
                }
                if (closeBracket + 1 < rawAuthority.length && rawAuthority[closeBracket + 1] == ':') {
                    closeBracket + 1
                } else {
                    -1
                }
            } else {
                rawAuthority.lastIndexOf(':')
            }
            if (hostPortSplitIndex >= 0) {
                val portPart = rawAuthority.substring(hostPortSplitIndex + 1)
                val port = portPart.toIntOrNull()
                    ?: return Result.failure(IllegalArgumentException("Invalid port in server URL"))
                if (port !in 1..65535) {
                    return Result.failure(IllegalArgumentException("Server port must be between 1 and 65535"))
                }
            }
        }

        return Result.success(cleaned)
    }
}
