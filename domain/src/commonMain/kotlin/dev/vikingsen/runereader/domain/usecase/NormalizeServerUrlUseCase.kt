package dev.vikingsen.runereader.domain.usecase

class NormalizeServerUrlUseCase {
    operator fun invoke(rawUrl: String): Result<String> {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Server URL cannot be blank"))
        }
        if (trimmed.any { it.isWhitespace() }) {
            return Result.failure(IllegalArgumentException("Server URL cannot contain whitespace"))
        }

        val schemePrefix = when {
            trimmed.startsWith("https://", ignoreCase = true) -> "https://"
            trimmed.startsWith("http://", ignoreCase = true) -> "http://"
            trimmed.contains("://") -> {
                return Result.failure(IllegalArgumentException("Server URL scheme must be http or https"))
            }
            else -> null
        }

        val withScheme = if (schemePrefix != null) {
            schemePrefix + trimmed.substring(schemePrefix.length)
        } else {
            "https://$trimmed"
        }

        val cleaned = withScheme.trimEnd('/')
        val afterScheme = cleaned.substringAfter("://", "")
        if (afterScheme.isEmpty()) {
            return Result.failure(IllegalArgumentException("Server URL must contain a valid host"))
        }

        val authorityEnd = afterScheme.indexOfAny(charArrayOf('/', '?', '#'))
        val rawAuthority = if (authorityEnd >= 0) afterScheme.substring(0, authorityEnd) else afterScheme
        val hostPort = rawAuthority.substringAfter('@')
        if (hostPort.isEmpty()) {
            return Result.failure(IllegalArgumentException("Server URL must contain a valid host"))
        }

        val host: String
        val portPart: String?
        if (hostPort.startsWith("[")) {
            val closeBracket = hostPort.indexOf(']')
            if (closeBracket < 0) {
                return Result.failure(IllegalArgumentException("Invalid IPv6 host in server URL"))
            }
            host = hostPort.substring(1, closeBracket)
            if (host.isBlank()) {
                return Result.failure(IllegalArgumentException("Invalid IPv6 host in server URL"))
            }
            val remainder = hostPort.substring(closeBracket + 1)
            portPart = when {
                remainder.isEmpty() -> null
                remainder.startsWith(":") -> remainder.substring(1)
                else -> return Result.failure(IllegalArgumentException("Invalid authority in server URL"))
            }
        } else {
            val firstColon = hostPort.indexOf(':')
            val lastColon = hostPort.lastIndexOf(':')
            if (firstColon != lastColon) {
                return Result.failure(IllegalArgumentException("Invalid host in server URL"))
            }
            if (firstColon >= 0) {
                host = hostPort.substring(0, firstColon)
                portPart = hostPort.substring(firstColon + 1)
            } else {
                host = hostPort
                portPart = null
            }
            if (host.isBlank() || !host.all { it.isLetterOrDigit() || it == '.' || it == '-' || it == '_' }) {
                return Result.failure(IllegalArgumentException("Server URL must contain a valid host"))
            }
        }

        if (portPart != null) {
            val port = portPart.toIntOrNull()
                ?: return Result.failure(IllegalArgumentException("Invalid port in server URL"))
            if (port !in 1..65535) {
                return Result.failure(IllegalArgumentException("Server port must be between 1 and 65535"))
            }
        }

        return Result.success(cleaned)
    }
}
