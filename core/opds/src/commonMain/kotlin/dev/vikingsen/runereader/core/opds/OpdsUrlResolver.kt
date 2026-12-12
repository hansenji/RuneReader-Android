package dev.vikingsen.runereader.core.opds

object OpdsUrlResolver {

    /**
     * Resolves [href] against [baseUrl] according to RFC 3986 relative reference resolution.
     */
    fun resolve(baseUrl: String, href: String): String {
        val trimmedHref = href.trim()
        if (trimmedHref.isEmpty()) return baseUrl.trim()
        if (hasScheme(trimmedHref)) return trimmedHref

        val trimmedBase = baseUrl.trim()
        val parsedBase = parseUrlParts(trimmedBase) ?: return trimmedHref

        if (trimmedHref.startsWith("//")) {
            return "${parsedBase.scheme}:$trimmedHref"
        }

        if (trimmedHref.startsWith("#")) {
            val baseNoFrag = trimmedBase.substringBefore('#')
            return "$baseNoFrag$trimmedHref"
        }

        if (trimmedHref.startsWith("?")) {
            val baseNoQuery = trimmedBase.substringBefore('#').substringBefore('?')
            return "$baseNoQuery$trimmedHref"
        }

        val (hrefPathAndQuery, fragment) = splitOnce(trimmedHref, '#')
        val (hrefPath, query) = splitOnce(hrefPathAndQuery, '?')

        val mergedPath = if (hrefPath.startsWith("/")) {
            removeDotSegments(hrefPath)
        } else {
            val baseDir = parsedBase.path.substringBeforeLast('/', missingDelimiterValue = "")
            val combined = if (baseDir.isEmpty()) "/$hrefPath" else "$baseDir/$hrefPath"
            removeDotSegments(combined)
        }

        return buildString {
            append(parsedBase.scheme)
            append("://")
            append(parsedBase.authority)
            append(mergedPath)
            if (query != null) {
                append('?')
                append(query)
            }
            if (fragment != null) {
                append('#')
                append(fragment)
            }
        }
    }

    /**
     * Expands an OpenSearch or RFC 6570 OPDS 2.0 search URI template with [query].
     * Supports:
     * - `{searchTerms}` / `{searchTerms?}` (OpenSearch)
     * - `{?query}` / `{?q}` / `{?searchTerms}` / `{&query}` (RFC 6570 simple query expansion)
     * - `{query}` / `{q}`
     * Falls back to appending `query=<encoded>` if no template placeholder is present.
     */
    fun expandSearchTemplate(templateUrl: String, query: String): String {
        val encoded = percentEncodeQueryValue(query.trim())

        // RFC 6570 query/continuation operator: {?var} or {&var} (possibly comma-separated vars; use first)
        val rfc6570QueryRegex = Regex("""\{([?&])([A-Za-z0-9_.,*]+)\}""")
        if (rfc6570QueryRegex.containsMatchIn(templateUrl)) {
            return rfc6570QueryRegex.replace(templateUrl) { match ->
                val op = match.groupValues[1]
                val firstVar = match.groupValues[2].substringBefore(',').trimEnd('*')
                "$op$firstVar=$encoded"
            }
        }

        // OpenSearch / simple placeholder: {searchTerms}, {searchTerms?}, {query}, {q}
        val simplePlaceholderRegex = Regex("""\{(searchTerms|query|q)\??\}""", RegexOption.IGNORE_CASE)
        if (simplePlaceholderRegex.containsMatchIn(templateUrl)) {
            return simplePlaceholderRegex.replace(templateUrl, encoded)
        }

        // Strip any remaining optional OpenSearch parameters like {startPage?}, {count?}
        val optionalRegex = Regex("""\{[^}]+\?\}""")
        val cleaned = optionalRegex.replace(templateUrl, "")
        val separator = if ('?' in cleaned) '&' else '?'
        return "$cleaned${separator}query=$encoded"
    }

    fun normalizeCatalogUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        val withScheme = if (hasScheme(trimmed)) trimmed else "https://$trimmed"
        return withScheme.trimEnd('/')
    }

    internal fun percentEncodeQueryValue(value: String): String {
        val bytes = value.encodeToByteArray()
        return buildString(bytes.size * 2) {
            for (b in bytes) {
                val c = b.toInt() and 0xFF
                if (isUnreserved(c)) {
                    append(c.toChar())
                } else {
                    append('%')
                    append(HEX_CHARS[c ushr 4])
                    append(HEX_CHARS[c and 0x0F])
                }
            }
        }
    }

    private fun isUnreserved(c: Int): Boolean =
        (c in 'A'.code..'Z'.code) ||
            (c in 'a'.code..'z'.code) ||
            (c in '0'.code..'9'.code) ||
            c == '-'.code || c == '.'.code || c == '_'.code || c == '~'.code

    private fun hasScheme(url: String): Boolean {
        val colonIdx = url.indexOf(':')
        if (colonIdx <= 0) return false
        val scheme = url.substring(0, colonIdx)
        if (!scheme[0].isLetter()) return false
        return scheme.all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }
    }

    private data class UrlParts(
        val scheme: String,
        val authority: String,
        val path: String,
    )

    private fun parseUrlParts(url: String): UrlParts? {
        val schemeEnd = url.indexOf("://")
        if (schemeEnd <= 0) return null
        val scheme = url.substring(0, schemeEnd)
        val afterScheme = url.substring(schemeEnd + 3).substringBefore('#').substringBefore('?')
        val slashIdx = afterScheme.indexOf('/')
        val authority = if (slashIdx >= 0) afterScheme.substring(0, slashIdx) else afterScheme
        val path = if (slashIdx >= 0) afterScheme.substring(slashIdx) else "/"
        return UrlParts(scheme = scheme, authority = authority, path = path)
    }

    private fun splitOnce(input: String, delimiter: Char): Pair<String, String?> {
        val idx = input.indexOf(delimiter)
        return if (idx >= 0) {
            input.substring(0, idx) to input.substring(idx + 1)
        } else {
            input to null
        }
    }

    private fun removeDotSegments(path: String): String {
        val trailingSlash = path.endsWith("/") || path.endsWith("/.") || path.endsWith("/..")
        val segments = ArrayDeque<String>()
        for (segment in path.split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> if (segments.isNotEmpty()) segments.removeLast()
                else -> segments.addLast(segment)
            }
        }
        val joined = segments.joinToString(separator = "/", prefix = "/")
        return if (trailingSlash && joined != "/") "$joined/" else joined
    }

    private val HEX_CHARS = charArrayOf(
        '0', '1', '2', '3', '4', '5', '6', '7',
        '8', '9', 'A', 'B', 'C', 'D', 'E', 'F',
    )
}
