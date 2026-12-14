package dev.vikingsen.runereader.core.dictionary

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element

object DefinitionFormatter {
    private val MULTI_BLANK_LINES = Regex("\n{3,}")

    fun format(
        rawDefinition: String,
        sameTypeSequence: String?,
    ): List<DictionaryDefinitionItem> {
        val trimmed = rawDefinition.trim()
        if (trimmed.isEmpty()) return emptyList()

        val isHtml = when (sameTypeSequence?.lowercase()) {
            "h", "g", "x" -> true
            "m", "t", "y" -> false
            else -> trimmed.contains("<") && (trimmed.contains("</") || trimmed.contains("<br"))
        }

        return if (isHtml) {
            formatHtml(trimmed)
        } else {
            formatPlainText(trimmed)
        }
    }

    private fun formatHtml(html: String): List<DictionaryDefinitionItem> {
        val doc = Ksoup.parseBodyFragment(html)
        val body = doc.body()
        val items = mutableListOf<DictionaryDefinitionItem>()

        // reader-dict.com & Wiktionary HTML often groups definitions under <ol>/<li> or <p>/<div>
        val listItems = body.select("li")
        if (listItems.isNotEmpty()) {
            val headerPos = extractHeaderPartOfSpeech(body)
            for (li in listItems) {
                // Skip nested sub-list containers if they only wrap child <li>
                if (li.select("> ol, > ul").isNotEmpty() && li.ownText().isBlank()) continue
                val text = cleanText(li.text())
                if (text.isNotBlank()) {
                    items.add(DictionaryDefinitionItem(partOfSpeech = headerPos, text = text))
                }
            }
            if (items.isNotEmpty()) return items
        }

        // Otherwise split by block elements (<p>, <div>, <br>)
        body.select("br").forEach { it.after("\n") }
        val blocks = body.select("p, div, h1, h2, h3, h4")
        if (blocks.isNotEmpty()) {
            val seen = LinkedHashSet<String>()
            for (block in blocks) {
                if (block.select("p, div").size > 1) continue
                val text = cleanText(block.text())
                if (text.isNotBlank() && seen.add(text)) {
                    items.add(DictionaryDefinitionItem(text = text))
                }
            }
            if (items.isNotEmpty()) return items
        }

        val fallback = cleanText(body.text())
        return if (fallback.isNotBlank()) {
            listOf(DictionaryDefinitionItem(text = fallback))
        } else {
            emptyList()
        }
    }

    private fun extractHeaderPartOfSpeech(body: Element): String? {
        val posElement = body.selectFirst("i, em, .pos, span[class*=pos], h3, h4") ?: return null
        val text = posElement.text().trim()
        return text.takeIf { it.length in 2..32 && !it.contains('.') }
    }

    private fun formatPlainText(text: String): List<DictionaryDefinitionItem> {
        val normalized = text
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .let { MULTI_BLANK_LINES.replace(it, "\n\n") }
            .trim()

        val paragraphs = normalized.split("\n\n")
            .map { it.trim() }
            .filter { it.isNotBlank() }

        return if (paragraphs.isNotEmpty()) {
            paragraphs.map { DictionaryDefinitionItem(text = it) }
        } else {
            listOf(DictionaryDefinitionItem(text = normalized))
        }
    }

    private fun cleanText(text: String): String {
        return text
            .replace('\u00A0', ' ')
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex(" ?\\n ?"), "\n")
            .trim()
    }
}
