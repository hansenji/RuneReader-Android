package dev.vikingsen.runereader.core.epub

object EpubLocatorCodec {
    private const val PREFIX = "epub:v1:"
    private val ID_XPATH_REGEX = Regex("""^id\(["']([^"']+)["']\)$""")
    private val TAG_INDEX_XPATH_REGEX = Regex("""(?://|/)body/([a-zA-Z0-9]+)\[(\d+)]$""")

    fun encodeLocal(locator: EpubLocator): String =
        "$PREFIX${locator.spineIndex}:${locator.blockIndex}:${locator.charOffset}"

    fun decodeLocal(raw: String?): EpubLocator? {
        if (raw.isNullOrBlank() || !raw.startsWith(PREFIX)) return null
        val parts = raw.removePrefix(PREFIX).split(':')
        if (parts.size != 3) return null
        val spine = parts[0].toIntOrNull()?.coerceAtLeast(0) ?: return null
        val block = parts[1].toIntOrNull()?.coerceAtLeast(0) ?: return null
        val charOffset = parts[2].toIntOrNull()?.coerceAtLeast(0) ?: return null
        return EpubLocator(spineIndex = spine, blockIndex = block, charOffset = charOffset)
    }

    fun encodeKavitaScrollId(block: EpubBlock?): String? {
        if (block == null) return null
        val id = block.elementId?.takeIf { it.isNotBlank() }
        if (id != null) {
            return "id(\"$id\")"
        }
        return block.xpathHint?.takeIf { it.isNotBlank() }
    }

    fun resolveKavitaScrollId(scrollId: String?, chapter: EpubChapterContent): Int? {
        if (scrollId.isNullOrBlank()) return null
        val trimmed = scrollId.trim()
        val idMatch = ID_XPATH_REGEX.matchEntire(trimmed)
        if (idMatch != null) {
            val targetId = idMatch.groupValues[1]
            chapter.anchorToBlockIndex[targetId]?.let { return it }
            chapter.blocks.firstOrNull { it.elementId == targetId }?.let { return it.blockIndex }
        }
        chapter.blocks.firstOrNull { it.xpathHint == trimmed }?.let { return it.blockIndex }
        val tagMatch = TAG_INDEX_XPATH_REGEX.find(trimmed)
        if (tagMatch != null) {
            val tag = tagMatch.groupValues[1].lowercase()
            val oneBasedIndex = tagMatch.groupValues[2].toIntOrNull() ?: return null
            val matching = chapter.blocks.filter { blockMatchesTag(it, tag) }
            return matching.getOrNull(oneBasedIndex - 1)?.blockIndex
        }
        return null
    }

    private fun blockMatchesTag(block: EpubBlock, tag: String): Boolean = when (block) {
        is EpubBlock.Paragraph -> tag == "p" || tag == "div"
        is EpubBlock.Heading -> tag == "h${block.level}"
        is EpubBlock.Blockquote -> tag == "blockquote"
        is EpubBlock.ListBlock -> tag == if (block.ordered) "ol" else "ul"
        is EpubBlock.CodeBlock -> tag == "pre"
        is EpubBlock.ImageBlock -> tag == "img" || tag == "figure" || tag == "svg"
        is EpubBlock.HorizontalRule -> tag == "hr"
    }
}
