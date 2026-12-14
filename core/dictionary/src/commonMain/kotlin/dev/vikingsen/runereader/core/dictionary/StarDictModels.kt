package dev.vikingsen.runereader.core.dictionary

import okio.Path

data class StarDictInfo(
    val version: String,
    val bookName: String,
    val wordCount: Int,
    val synWordCount: Int = 0,
    val idxFileSize: Long = 0L,
    val idxOffsetBits: Int = 32,
    val sameTypeSequence: String? = null,
    val author: String? = null,
    val description: String? = null,
)

data class StarDictIndexEntry(
    val headword: String,
    val dataOffset: Long,
    val dataSize: Int,
    val isSynonym: Boolean = false,
)

data class StarDictDirectoryFiles(
    val directory: Path,
    val ifoPath: Path,
    val idxPath: Path,
    val isIdxGzipped: Boolean,
    val dictPath: Path,
    val isDictCompressed: Boolean,
    val synPath: Path? = null,
    val indexDbPath: Path,
)

data class DictionaryDefinitionItem(
    val partOfSpeech: String? = null,
    val text: String,
    val example: String? = null,
)

data class StarDictLookupHit(
    val headword: String,
    val rawDefinition: String,
    val sameTypeSequence: String?,
    val definitions: List<DictionaryDefinitionItem>,
    val isSynonymMatch: Boolean = false,
)

data class ExtractedWordSpan(
    val word: String,
    val startOffset: Int,
    val endOffset: Int,
)

data class InstalledStarDictMetadata(
    val info: StarDictInfo,
    val files: StarDictDirectoryFiles,
    val totalSizeBytes: Long,
)
