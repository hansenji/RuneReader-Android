package dev.vikingsen.runereader.core.dictionary

object StarDictIndexParser {

    /**
     * Parses a StarDict `.idx` binary payload.
     * Each entry is: UTF-8 headword + NUL (0x00) + big-endian offset (4 or 8 bytes) + big-endian size (4 bytes).
     */
    fun parseIdx(
        bytes: ByteArray,
        idxOffsetBits: Int = 32,
        onEntry: (index: Int, entry: StarDictIndexEntry) -> Unit,
    ): Int {
        val offsetBytes = if (idxOffsetBits == 64) 8 else 4
        var pos = 0
        var count = 0
        val len = bytes.size

        while (pos < len) {
            var nul = pos
            while (nul < len && bytes[nul] != 0.toByte()) {
                nul++
            }
            if (nul >= len) break

            val word = bytes.decodeToString(startIndex = pos, endIndex = nul)
            pos = nul + 1
            if (pos + offsetBytes + 4 > len) break

            val dataOffset = if (offsetBytes == 8) {
                readLongBE(bytes, pos)
            } else {
                readUIntBE(bytes, pos)
            }
            pos += offsetBytes

            val dataSize = readUIntBE(bytes, pos).toInt()
            pos += 4

            onEntry(
                count,
                StarDictIndexEntry(
                    headword = word,
                    dataOffset = dataOffset,
                    dataSize = dataSize,
                    isSynonym = false,
                ),
            )
            count++
        }
        return count
    }

    /**
     * Parses a StarDict `.syn` binary payload.
     * Each entry is: UTF-8 synonym + NUL (0x00) + big-endian 4-byte index into the `.idx` entry list.
     */
    fun parseSyn(
        bytes: ByteArray,
        onSynonym: (synonym: String, originalWordIndex: Int) -> Unit,
    ): Int {
        var pos = 0
        var count = 0
        val len = bytes.size

        while (pos < len) {
            var nul = pos
            while (nul < len && bytes[nul] != 0.toByte()) {
                nul++
            }
            if (nul >= len) break

            val synonym = bytes.decodeToString(startIndex = pos, endIndex = nul)
            pos = nul + 1
            if (pos + 4 > len) break

            val originalIndex = readUIntBE(bytes, pos).toInt()
            pos += 4

            onSynonym(synonym, originalIndex)
            count++
        }
        return count
    }

    private fun readUIntBE(bytes: ByteArray, offset: Int): Long {
        return ((bytes[offset].toLong() and 0xFF) shl 24) or
            ((bytes[offset + 1].toLong() and 0xFF) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFF) shl 8) or
            (bytes[offset + 3].toLong() and 0xFF)
    }

    private fun readLongBE(bytes: ByteArray, offset: Int): Long {
        return ((bytes[offset].toLong() and 0xFF) shl 56) or
            ((bytes[offset + 1].toLong() and 0xFF) shl 48) or
            ((bytes[offset + 2].toLong() and 0xFF) shl 40) or
            ((bytes[offset + 3].toLong() and 0xFF) shl 32) or
            ((bytes[offset + 4].toLong() and 0xFF) shl 24) or
            ((bytes[offset + 5].toLong() and 0xFF) shl 16) or
            ((bytes[offset + 6].toLong() and 0xFF) shl 8) or
            (bytes[offset + 7].toLong() and 0xFF)
    }
}
