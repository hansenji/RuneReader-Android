package dev.vikingsen.runereader.core.dictionary

import okio.FileSystem
import okio.Path

/**
 * High-level StarDict engine coordinating extraction, SQLite indexing,
 * random-access `.dict` / `.dict.dz` reads, and definition formatting.
 */
class StarDictEngine(
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
    private val sqliteIndex: StarDictSqliteIndex = StarDictSqliteIndex(),
) {
    fun installFromZip(
        zipPath: Path,
        destinationDir: Path,
        onIndexingProgress: ((indexedEntries: Int, totalEstimate: Int) -> Unit)? = null,
    ): InstalledStarDictMetadata {
        val files = StarDictArchiveExtractor.extractAndValidate(
            fileSystem = fileSystem,
            zipPath = zipPath,
            destinationDir = destinationDir,
        )
        val ifoText = fileSystem.read(files.ifoPath) { readUtf8() }
        val info = StarDictIfoParser.parse(ifoText)

        val rawIdxBytes = fileSystem.read(files.idxPath) { readByteArray() }
        val idxBytes = if (files.isIdxGzipped) gunzipBytes(rawIdxBytes) else rawIdxBytes
        val synBytes = files.synPath?.let { synPath ->
            fileSystem.read(synPath) { readByteArray() }
        }

        val parsedWordCount = sqliteIndex.buildIndex(
            indexDbPath = files.indexDbPath,
            idxBytes = idxBytes,
            idxOffsetBits = info.idxOffsetBits,
            synBytes = synBytes,
            onProgress = onIndexingProgress,
        )

        val finalInfo = if (info.wordCount <= 0 && parsedWordCount > 0) {
            info.copy(wordCount = parsedWordCount)
        } else {
            info
        }

        val totalSize = StarDictArchiveExtractor.computeDirectorySizeBytes(fileSystem, destinationDir)
        return InstalledStarDictMetadata(
            info = finalInfo,
            files = files,
            totalSizeBytes = totalSize,
        )
    }

    fun lookup(
        dictionaryDir: Path,
        rawWord: String,
        maxResults: Int = 5,
    ): List<StarDictLookupHit> {
        val candidates = WordNormalizer.lookupCandidates(rawWord)
        if (candidates.isEmpty()) return emptyList()

        val files = StarDictArchiveExtractor.locateStarDictFiles(fileSystem, dictionaryDir)
        if (!fileSystem.exists(files.indexDbPath)) return emptyList()

        val ifoText = fileSystem.read(files.ifoPath) { readUtf8() }
        val info = StarDictIfoParser.parse(ifoText)

        val cleanedWord = WordNormalizer.stripEdgePunctuation(rawWord).trim()
        val entries = sqliteIndex.query(
            indexDbPath = files.indexDbPath,
            normalizedCandidates = candidates,
            exactCaseWord = cleanedWord,
            maxResults = maxResults,
        )
        if (entries.isEmpty()) return emptyList()

        val reader = DictZipReader(
            fileSystem = fileSystem,
            dictPath = files.dictPath,
            isCompressed = files.isDictCompressed,
        )

        return entries.mapNotNull { entry ->
            val bytes = reader.readBytes(entry.dataOffset, entry.dataSize)
            if (bytes.isEmpty()) return@mapNotNull null
            val rawDef = decodeDefinitionBytes(bytes, info.sameTypeSequence)
            val formatted = DefinitionFormatter.format(rawDef, info.sameTypeSequence)
            StarDictLookupHit(
                headword = entry.headword,
                rawDefinition = rawDef,
                sameTypeSequence = info.sameTypeSequence,
                definitions = formatted,
                isSynonymMatch = entry.isSynonym,
            )
        }
    }

    private fun decodeDefinitionBytes(bytes: ByteArray, sameTypeSequence: String?): String {
        if (!sameTypeSequence.isNullOrBlank()) {
            // When sametypesequence is a single type (e.g. "h" or "m"), the payload is raw UTF-8.
            return bytes.decodeToString().trimEnd('\u0000')
        }
        // Without sametypesequence, each field is prefixed by a 1-byte type tag (e.g., 'm', 'h').
        if (bytes.size > 1 && bytes[0].toInt().toChar() in setOf('m', 'h', 'g', 'x', 't', 'y')) {
            return bytes.decodeToString(startIndex = 1).trimEnd('\u0000')
        }
        return bytes.decodeToString().trimEnd('\u0000')
    }
}
