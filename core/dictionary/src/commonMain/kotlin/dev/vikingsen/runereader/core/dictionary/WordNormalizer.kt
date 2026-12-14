package dev.vikingsen.runereader.core.dictionary

object WordNormalizer {
    private val EDGE_PUNCTUATION = setOf(
        '.', ',', ';', ':', '!', '?', '"', '\'', '“', '”', '‘', '’',
        '(', ')', '[', ']', '{', '}', '<', '>', '«', '»', '—', '–',
        '-', '_', '/', '\\', '*', '…', '·', '•', '「', '」', '『', '』',
        '（', '）', '、', '。', '！', '？', '：', '；',
    )

    private val INTERNAL_WORD_CHARS = setOf('\'', '’', '-')

    /**
     * Extracts the word span surrounding [charOffset] in [text].
     */
    fun extractWordAt(text: String, charOffset: Int): ExtractedWordSpan? {
        if (text.isEmpty()) return null
        val clamped = charOffset.coerceIn(0, text.lastIndex)

        var anchor = clamped
        if (!isWordChar(text[anchor])) {
            if (anchor > 0 && isWordChar(text[anchor - 1])) {
                anchor -= 1
            } else if (anchor + 1 < text.length && isWordChar(text[anchor + 1])) {
                anchor += 1
            } else {
                return null
            }
        }

        var start = anchor
        while (start > 0 && isWordInteriorChar(text[start - 1])) {
            start--
        }
        var end = anchor + 1
        while (end < text.length && isWordInteriorChar(text[end])) {
            end++
        }

        // Trim leading/trailing apostrophes or hyphens
        while (start < end && !isWordChar(text[start])) {
            start++
        }
        while (end > start && !isWordChar(text[end - 1])) {
            end--
        }

        if (start >= end) return null
        val word = text.substring(start, end)
        if (word.none { it.isLetter() }) return null
        return ExtractedWordSpan(word = word, startOffset = start, endOffset = end)
    }

    /**
     * Produces the canonical normalized key stored in `rune_index.db`.
     */
    fun normalizeKey(word: String): String {
        val trimmed = stripEdgePunctuation(word).trim()
        if (trimmed.isEmpty()) return ""
        return normalizeNfdStripDiacritics(trimmed)
            .replace('’', '\'')
            .lowercase()
    }

    /**
     * Generates prioritized normalized lookup candidates for a tapped word:
     * 1. Direct normalized form
     * 2. Possessive stripped (`'s`, `s'`)
     * 3. Hyphenated parts (if hyphenated and full compound misses)
     * 4. Basic English/Latin inflection fallbacks (`-s`, `-es`, `-ies`, `-ed`, `-ing`, `-ly`)
     */
    fun lookupCandidates(rawWord: String): List<String> {
        val cleaned = stripEdgePunctuation(rawWord).trim()
        if (cleaned.isEmpty()) return emptyList()

        val candidates = LinkedHashSet<String>()
        val primary = normalizeKey(cleaned)
        if (primary.isNotEmpty()) {
            candidates.add(primary)
        }

        // Possessive forms
        if (primary.endsWith("'s") && primary.length > 3) {
            candidates.add(primary.dropLast(2))
        } else if (primary.endsWith("'") && primary.length > 2) {
            candidates.add(primary.dropLast(1))
        }

        val base = primary.removeSuffix("'s").removeSuffix("'")

        // Basic suffix fallbacks when `.syn` doesn't cover an inflection
        if (base.length > 4 && base.endsWith("ies")) {
            candidates.add(base.dropLast(3) + "y")
        }
        if (base.length > 4 && base.endsWith("ves")) {
            candidates.add(base.dropLast(3) + "f")
            candidates.add(base.dropLast(3) + "fe")
        }
        if (base.length > 3 && base.endsWith("es")) {
            candidates.add(base.dropLast(2))
            candidates.add(base.dropLast(1))
        }
        if (base.length > 3 && base.endsWith("s") && !base.endsWith("ss")) {
            candidates.add(base.dropLast(1))
        }
        if (base.length > 4 && base.endsWith("ied")) {
            candidates.add(base.dropLast(3) + "y")
        }
        if (base.length > 4 && base.endsWith("ed")) {
            val stem = base.dropLast(2)
            candidates.add(stem)
            candidates.add(stem + "e")
            if (stem.length >= 2 && stem[stem.lastIndex] == stem[stem.lastIndex - 1]) {
                candidates.add(stem.dropLast(1))
            }
        }
        if (base.length > 5 && base.endsWith("ing")) {
            val stem = base.dropLast(3)
            candidates.add(stem)
            candidates.add(stem + "e")
            if (stem.length >= 2 && stem[stem.lastIndex] == stem[stem.lastIndex - 1]) {
                candidates.add(stem.dropLast(1))
            }
        }
        if (base.length > 4 && base.endsWith("ly")) {
            candidates.add(base.dropLast(2))
        }

        return candidates.toList()
    }

    fun stripEdgePunctuation(word: String): String {
        var start = 0
        var end = word.length
        while (start < end && (word[start].isWhitespace() || word[start] in EDGE_PUNCTUATION)) {
            start++
        }
        while (end > start && (word[end - 1].isWhitespace() || word[end - 1] in EDGE_PUNCTUATION)) {
            end--
        }
        return if (start < end) word.substring(start, end) else ""
    }

    private fun isWordChar(ch: Char): Boolean = ch.isLetter() || ch.isDigit()

    private fun isWordInteriorChar(ch: Char): Boolean =
        ch.isLetter() || ch.isDigit() || ch in INTERNAL_WORD_CHARS
}
