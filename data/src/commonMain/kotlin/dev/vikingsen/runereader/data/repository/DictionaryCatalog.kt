package dev.vikingsen.runereader.data.repository

import dev.vikingsen.runereader.core.model.DictionaryCatalogEntry

object DictionaryCatalog {
    /**
     * Curated monolingual StarDict archives hosted on reader-dict.com
     * (`https://www.reader-dict.com/file/{lang}/dict-{lang}-{lang}.zip`).
     */
    val entries: List<DictionaryCatalogEntry> = listOf(
        entry("en", "English"),
        entry("fr", "French (Français)"),
        entry("es", "Spanish (Español)"),
        entry("de", "German (Deutsch)"),
        entry("it", "Italian (Italiano)"),
        entry("pt", "Portuguese (Português)"),
        entry("nl", "Dutch (Nederlands)"),
        entry("ru", "Russian (Русский)"),
        entry("ja", "Japanese (日本語)"),
        entry("zh", "Chinese (中文)"),
        entry("pl", "Polish (Polski)"),
        entry("sv", "Swedish (Svenska)"),
        entry("el", "Greek (Ελληνικά)"),
        entry("ca", "Catalan (Català)"),
        entry("eo", "Esperanto"),
    )

    private fun entry(lang: String, displayName: String): DictionaryCatalogEntry {
        return DictionaryCatalogEntry(
            id = "reader-dict-$lang-$lang",
            name = "$displayName (reader-dict)",
            languageCode = lang,
            targetLanguageCode = lang,
            downloadUrl = "https://www.reader-dict.com/file/$lang/dict-$lang-$lang.zip",
            description = "Wiktionary StarDict ($lang → $lang)",
        )
    }

    fun normalizeLanguageCode(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val base = raw.trim()
            .substringBefore('-')
            .substringBefore('_')
            .lowercase()
        return base.takeIf { it.length in 2..3 && it.all { ch -> ch.isLetter() } }
    }

    fun inferLanguageFromFilename(fileName: String): String {
        val lower = fileName.lowercase()
        val match = DICT_FILENAME_LANG_REGEX.find(lower)
        if (match != null) {
            return match.groupValues[1]
        }
        return "en"
    }

    private val DICT_FILENAME_LANG_REGEX = Regex("dict-([a-z]{2,3})(?:-[a-z]{2,3})?")
}
