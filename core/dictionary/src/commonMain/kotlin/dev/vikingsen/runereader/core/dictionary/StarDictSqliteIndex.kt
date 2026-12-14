package dev.vikingsen.runereader.core.dictionary

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import okio.Path

/**
 * Builds and queries a compact per-dictionary SQLite index (`rune_index.db`)
 * so lookups run in <2 ms with minimal heap usage.
 */
class StarDictSqliteIndex(
    private val driver: BundledSQLiteDriver = BundledSQLiteDriver(),
) {
    fun buildIndex(
        indexDbPath: Path,
        idxBytes: ByteArray,
        idxOffsetBits: Int,
        synBytes: ByteArray? = null,
        onProgress: ((indexedEntries: Int, totalEstimate: Int) -> Unit)? = null,
    ): Int {
        val connection = driver.open(indexDbPath.toString())
        try {
            connection.execSQL("PRAGMA synchronous = OFF")
            connection.execSQL("PRAGMA journal_mode = MEMORY")
            connection.execSQL("PRAGMA temp_store = MEMORY")
            connection.execSQL("DROP TABLE IF EXISTS entries")
            connection.execSQL(
                """
                CREATE TABLE entries (
                    norm_word TEXT NOT NULL,
                    headword TEXT NOT NULL,
                    dict_offset INTEGER NOT NULL,
                    dict_length INTEGER NOT NULL,
                    is_synonym INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent(),
            )

            val indexedHeadwords = ArrayList<StarDictIndexEntry>()
            connection.execSQL("BEGIN TRANSACTION")
            try {
                val insertStmt = connection.prepare(
                    "INSERT INTO entries (norm_word, headword, dict_offset, dict_length, is_synonym) VALUES (?, ?, ?, ?, ?)",
                )
                try {
                    var totalInserted = 0
                    StarDictIndexParser.parseIdx(idxBytes, idxOffsetBits) { _, entry ->
                        indexedHeadwords.add(entry)
                        val norm = WordNormalizer.normalizeKey(entry.headword)
                        if (norm.isNotEmpty()) {
                            insertStmt.bindText(1, norm)
                            insertStmt.bindText(2, entry.headword)
                            insertStmt.bindLong(3, entry.dataOffset)
                            insertStmt.bindLong(4, entry.dataSize.toLong())
                            insertStmt.bindLong(5, 0L)
                            insertStmt.step()
                            insertStmt.reset()
                            totalInserted++
                            if (totalInserted % PROGRESS_BATCH_SIZE == 0) {
                                onProgress?.invoke(totalInserted, indexedHeadwords.size)
                            }
                        }
                    }

                    if (synBytes != null && synBytes.isNotEmpty()) {
                        StarDictIndexParser.parseSyn(synBytes) { synonym, targetIdx ->
                            val target = indexedHeadwords.getOrNull(targetIdx) ?: return@parseSyn
                            val norm = WordNormalizer.normalizeKey(synonym)
                            if (norm.isNotEmpty()) {
                                insertStmt.bindText(1, norm)
                                insertStmt.bindText(2, target.headword)
                                insertStmt.bindLong(3, target.dataOffset)
                                insertStmt.bindLong(4, target.dataSize.toLong())
                                insertStmt.bindLong(5, 1L)
                                insertStmt.step()
                                insertStmt.reset()
                                totalInserted++
                                if (totalInserted % PROGRESS_BATCH_SIZE == 0) {
                                    onProgress?.invoke(totalInserted, indexedHeadwords.size)
                                }
                            }
                        }
                    }

                    onProgress?.invoke(totalInserted, indexedHeadwords.size)
                } finally {
                    insertStmt.close()
                }

                connection.execSQL("CREATE INDEX idx_entries_norm_word ON entries(norm_word)")
                connection.execSQL("COMMIT")
            } catch (t: Throwable) {
                runCatching { connection.execSQL("ROLLBACK") }
                throw t
            }
            return indexedHeadwords.size
        } finally {
            connection.close()
        }
    }

    fun query(
        indexDbPath: Path,
        normalizedCandidates: List<String>,
        exactCaseWord: String? = null,
        maxResults: Int = 8,
    ): List<StarDictIndexEntry> {
        if (normalizedCandidates.isEmpty()) return emptyList()
        val connection = driver.open(indexDbPath.toString())
        try {
            for (candidate in normalizedCandidates) {
                val hits = queryExact(connection, candidate, exactCaseWord, maxResults)
                if (hits.isNotEmpty()) {
                    return hits
                }
            }
            return emptyList()
        } finally {
            connection.close()
        }
    }

    private fun queryExact(
        connection: SQLiteConnection,
        normWord: String,
        exactCaseWord: String?,
        maxResults: Int,
    ): List<StarDictIndexEntry> {
        val results = mutableListOf<StarDictIndexEntry>()
        val seenOffsets = HashSet<Long>()
        val stmt = connection.prepare(
            """
            SELECT headword, dict_offset, dict_length, is_synonym
            FROM entries
            WHERE norm_word = ?
            ORDER BY
                is_synonym ASC,
                CASE
                    WHEN headword = ? THEN 0
                    WHEN headword = lower(headword) THEN 1
                    ELSE 2
                END ASC
            LIMIT ?
            """.trimIndent(),
        )
        try {
            stmt.bindText(1, normWord)
            stmt.bindText(2, exactCaseWord ?: normWord)
            stmt.bindLong(3, maxResults.toLong())
            while (stmt.step()) {
                val headword = stmt.getText(0)
                val offset = stmt.getLong(1)
                val length = stmt.getLong(2).toInt()
                val isSynonym = stmt.getLong(3) != 0L
                if (seenOffsets.add(offset)) {
                    results.add(
                        StarDictIndexEntry(
                            headword = headword,
                            dataOffset = offset,
                            dataSize = length,
                            isSynonym = isSynonym,
                        ),
                    )
                }
            }
        } finally {
            stmt.close()
        }
        return results
    }

    private companion object {
        const val PROGRESS_BATCH_SIZE = 5_000
    }
}
