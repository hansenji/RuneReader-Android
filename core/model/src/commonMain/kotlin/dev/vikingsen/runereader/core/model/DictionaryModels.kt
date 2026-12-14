package dev.vikingsen.runereader.core.model

data class InstalledDictionary(
    val id: String,
    val name: String,
    val languageCode: String,
    val targetLanguageCode: String = languageCode,
    val wordCount: Int,
    val sizeBytes: Long,
    val isEnabled: Boolean = true,
    val priority: Int = 0,
    val sourceUrl: String? = null,
    val directoryPath: String,
    val installedAtEpochMs: Long,
)

data class DictionaryCatalogEntry(
    val id: String,
    val name: String,
    val languageCode: String,
    val targetLanguageCode: String = languageCode,
    val downloadUrl: String,
    val description: String = "",
)

data class DictionaryDefinition(
    val partOfSpeech: String? = null,
    val text: String,
    val example: String? = null,
)

enum class DictionaryLookupSource {
    OFFLINE,
    WIKTIONARY,
}

data class DictionaryLookupResult(
    val queryWord: String,
    val matchedHeadword: String,
    val dictionaryId: String,
    val dictionaryName: String,
    val languageCode: String,
    val definitions: List<DictionaryDefinition>,
    val rawText: String,
    val source: DictionaryLookupSource,
    val isSynonymMatch: Boolean = false,
)

enum class DictionaryDownloadPhase {
    DOWNLOADING,
    EXTRACTING,
    INDEXING,
}

data class DictionaryDownloadProgress(
    val catalogId: String,
    val phase: DictionaryDownloadPhase,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = -1L,
    val indexedEntries: Int = 0,
    val totalEntriesEstimate: Int = 0,
) {
    val progressFraction: Float?
        get() = when (phase) {
            DictionaryDownloadPhase.DOWNLOADING ->
                if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
            DictionaryDownloadPhase.EXTRACTING -> null
            DictionaryDownloadPhase.INDEXING ->
                if (totalEntriesEstimate > 0) {
                    (indexedEntries.toFloat() / totalEntriesEstimate.toFloat()).coerceIn(0f, 1f)
                } else {
                    null
                }
        }
}
