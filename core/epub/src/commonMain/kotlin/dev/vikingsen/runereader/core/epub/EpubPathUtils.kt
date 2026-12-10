package dev.vikingsen.runereader.core.epub

internal object EpubPathUtils {
    /**
     * Splits an href into its path part (with query stripped) and optional fragment (without '#').
     */
    fun splitHrefAndFragment(rawHref: String): Pair<String, String?> {
        val trimmed = rawHref.trim()
        val hashIndex = trimmed.indexOf('#')
        val withoutFragment = if (hashIndex >= 0) trimmed.substring(0, hashIndex) else trimmed
        val fragment = if (hashIndex >= 0) {
            percentDecode(trimmed.substring(hashIndex + 1)).takeIf { it.isNotBlank() }
        } else {
            null
        }
        val queryIndex = withoutFragment.indexOf('?')
        val pathPart = if (queryIndex >= 0) withoutFragment.substring(0, queryIndex) else withoutFragment
        return pathPart to fragment
    }

    /**
     * Resolves a relative [href] against [baseDirectory] (e.g. "OEBPS/Text"), normalizing
     * `.` and `..` segments, percent-decoding, and stripping any leading `/`.
     * Strips `#fragment` and `?query` from the returned path.
     */
    fun resolveRelativePath(baseDirectory: String, href: String): String {
        val (rawPath, _) = splitHrefAndFragment(href)
        val decoded = percentDecode(rawPath).replace('\\', '/')
        val combined = when {
            decoded.startsWith("/") -> decoded
            baseDirectory.isBlank() -> decoded
            else -> "${baseDirectory.trimEnd('/')}/$decoded"
        }
        return normalizePath(combined)
    }

    /**
     * Resolves a relative [href] against [baseDirectory] while preserving any `#fragment`.
     */
    fun resolveRelativeHrefWithFragment(baseDirectory: String, href: String): String {
        val trimmed = href.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("#") || isExternalHref(trimmed)) {
            return trimmed
        }
        val (rawPath, fragment) = splitHrefAndFragment(trimmed)
        val resolved = resolveRelativePath(baseDirectory, rawPath)
        return if (fragment != null) "$resolved#$fragment" else resolved
    }

    fun isExternalHref(href: String): Boolean {
        val lower = href.trim().lowercase()
        return lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("mailto:") ||
            lower.startsWith("tel:") ||
            lower.startsWith("data:")
    }

    /**
     * Returns the directory portion of a normalized path, or "" if the file is at root.
     */
    fun parentDirectory(path: String): String {
        val normalized = normalizePath(path)
        val slashIndex = normalized.lastIndexOf('/')
        return if (slashIndex <= 0) "" else normalized.substring(0, slashIndex)
    }

    /**
     * Normalizes a ZIP entry path: converts `\` to `/`, resolves `.` and `..`,
     * and strips leading/trailing slashes.
     */
    fun normalizePath(rawPath: String): String {
        val segments = rawPath.replace('\\', '/').split('/')
        val resolved = ArrayDeque<String>()
        for (segment in segments) {
            when (segment) {
                "", "." -> Unit
                ".." -> if (resolved.isNotEmpty()) resolved.removeLast()
                else -> resolved.addLast(segment)
            }
        }
        return resolved.joinToString("/")
    }

    /**
     * Percent-decodes a URI path segment or href (UTF-8).
     * Leaves malformed `%` sequences intact rather than throwing.
     */
    fun percentDecode(input: String): String {
        if ('%' !in input) return input
        val out = ByteArray(input.length * 3)
        var outIndex = 0
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '%' && i + 2 < input.length) {
                val hi = hexDigit(input[i + 1])
                val lo = hexDigit(input[i + 2])
                if (hi >= 0 && lo >= 0) {
                    out[outIndex++] = ((hi shl 4) or lo).toByte()
                    i += 3
                    continue
                }
            }
            val utf8 = ch.toString().encodeToByteArray()
            for (b in utf8) {
                out[outIndex++] = b
            }
            i++
        }
        return out.decodeToString(0, outIndex)
    }

    /**
     * Extracts a human-readable fallback title from a file path or URI.
     */
    fun fallbackTitleFromUri(uri: String): String {
        val decoded = percentDecode(uri)
        val fileName = decoded
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .substringAfterLast(':')
            .substringBefore('?')
            .trim()
        val withoutExt = if (fileName.endsWith(".epub", ignoreCase = true)) {
            fileName.dropLast(5)
        } else {
            fileName
        }
        return withoutExt.ifBlank { "Untitled Book" }
    }

    private fun hexDigit(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }
}
