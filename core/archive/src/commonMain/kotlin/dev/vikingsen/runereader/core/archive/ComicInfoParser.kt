package dev.vikingsen.runereader.core.archive

data class ComicInfoMetadata(
    val manga: String? = null,
    val format: String? = null,
    val genre: String? = null,
    val tags: String? = null,
)

object ComicInfoParser {

    private val COMMENT_REGEX = Regex("<!--.*?-->", setOf(RegexOption.DOT_MATCHES_ALL))
    private val ROOT_REGEX = Regex("<\\s*ComicInfo\\b", setOf(RegexOption.IGNORE_CASE))
    private val CDATA_REGEX = Regex("<!\\[CDATA\\[(.*?)]]>", setOf(RegexOption.DOT_MATCHES_ALL))

    fun parse(xml: String): ComicInfoMetadata? {
        if (xml.isBlank()) return null
        val cleaned = xml.trimStart('\uFEFF').replace(COMMENT_REGEX, "")
        if (!ROOT_REGEX.containsMatchIn(cleaned)) return null

        return ComicInfoMetadata(
            manga = extractTagText(cleaned, "Manga"),
            format = extractTagText(cleaned, "Format"),
            genre = extractTagText(cleaned, "Genre"),
            tags = extractTagText(cleaned, "Tags"),
        )
    }

    private fun extractTagText(xml: String, tagName: String): String? {
        val pattern = Regex(
            "<\\s*$tagName(?:\\s[^>]*)?>(.*?)</\\s*$tagName\\s*>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val raw = pattern.find(xml)?.groupValues?.getOrNull(1) ?: return null
        val unwrapped = CDATA_REGEX.replace(raw) { it.groupValues[1] }
        return decodeXmlEntities(unwrapped).trim().takeIf { it.isNotEmpty() }
    }

    private fun decodeXmlEntities(value: String): String = value
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&amp;", "&")
}
