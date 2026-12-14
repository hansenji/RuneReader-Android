package dev.vikingsen.runereader.core.dictionary

import okio.FileHandle
import okio.FileSystem
import okio.Path

/**
 * Random-access reader for StarDict `.dict` (plain) and `.dict.dz` (DictZip RA-chunked gzip) files.
 * For DictZip files, only the 1-2 compressed chunks overlapping `[offset, offset + size)` are inflated.
 */
class DictZipReader(
    private val fileSystem: FileSystem,
    private val dictPath: Path,
    private val isCompressed: Boolean,
) {
    private data class RaHeader(
        val chunkLength: Int,
        val chunkOffsets: LongArray,
        val chunkCompressedSizes: IntArray,
    )

    private var cachedRaHeader: RaHeader? = null
    private var raHeaderParsed: Boolean = false

    fun readBytes(offset: Long, size: Int): ByteArray {
        if (size <= 0 || offset < 0L) return ByteArray(0)
        if (!isCompressed) {
            return readPlain(offset, size)
        }
        val ra = getOrParseRaHeader()
        if (ra != null) {
            return readDictZipChunks(ra, offset, size)
        }
        // Fallback: standard gzip without RA extra field
        val allCompressed = fileSystem.read(dictPath) { readByteArray() }
        val inflated = gunzipBytes(allCompressed)
        val start = offset.toInt().coerceIn(0, inflated.size)
        val end = (start + size).coerceIn(start, inflated.size)
        return inflated.copyOfRange(start, end)
    }

    private fun readPlain(offset: Long, size: Int): ByteArray {
        val result = ByteArray(size)
        fileSystem.openReadOnly(dictPath).use { handle ->
            val read = readFully(handle, offset, result, 0, size)
            return if (read == size) result else result.copyOf(read.coerceAtLeast(0))
        }
    }

    private fun readDictZipChunks(
        ra: RaHeader,
        offset: Long,
        size: Int,
    ): ByteArray {
        val chLen = ra.chunkLength.toLong()
        val startChunk = (offset / chLen).toInt()
        val endChunk = ((offset + size - 1L) / chLen).toInt()
            .coerceAtMost(ra.chunkCompressedSizes.lastIndex)
        if (startChunk < 0 || startChunk > endChunk || startChunk >= ra.chunkCompressedSizes.size) {
            return ByteArray(0)
        }

        val out = ByteArray(size)
        var outPos = 0
        var remaining = size

        fileSystem.openReadOnly(dictPath).use { handle ->
            for (chunkIdx in startChunk..endChunk) {
                val compOffset = ra.chunkOffsets[chunkIdx]
                val compSize = ra.chunkCompressedSizes[chunkIdx]
                val compressedChunk = ByteArray(compSize)
                val read = readFully(handle, compOffset, compressedChunk, 0, compSize)
                if (read <= 0) break

                val inflatedChunk = inflateRawDeflate(
                    compressed = compressedChunk,
                    offset = 0,
                    length = read,
                    expectedSize = ra.chunkLength,
                )

                val intraStart = if (chunkIdx == startChunk) (offset % chLen).toInt() else 0
                val available = (inflatedChunk.size - intraStart).coerceAtLeast(0)
                val toCopy = remaining.coerceAtMost(available)
                if (toCopy > 0) {
                    inflatedChunk.copyInto(
                        destination = out,
                        destinationOffset = outPos,
                        startIndex = intraStart,
                        endIndex = intraStart + toCopy,
                    )
                    outPos += toCopy
                    remaining -= toCopy
                }
                if (remaining <= 0) break
            }
        }

        return if (outPos == size) out else out.copyOf(outPos)
    }

    private fun getOrParseRaHeader(): RaHeader? {
        if (raHeaderParsed) return cachedRaHeader
        raHeaderParsed = true
        cachedRaHeader = parseRaHeader()
        return cachedRaHeader
    }

    private fun parseRaHeader(): RaHeader? {
        fileSystem.openReadOnly(dictPath).use { handle ->
            val fixed = ByteArray(10)
            if (readFully(handle, 0L, fixed, 0, 10) < 10) return null
            if ((fixed[0].toInt() and 0xFF) != 0x1F || (fixed[1].toInt() and 0xFF) != 0x8B) {
                return null
            }
            if ((fixed[2].toInt() and 0xFF) != 0x08) return null

            val flags = fixed[3].toInt() and 0xFF
            val hasFextra = (flags and 0x04) != 0
            if (!hasFextra) return null

            var pos = 10L
            val xlenBytes = ByteArray(2)
            if (readFully(handle, pos, xlenBytes, 0, 2) < 2) return null
            pos += 2
            val xlen = readUShortLE(xlenBytes, 0)
            val extra = ByteArray(xlen)
            if (readFully(handle, pos, extra, 0, xlen) < xlen) return null
            pos += xlen

            // Scan FEXTRA subfields for 'R','A'
            var chunkLength = 0
            var chunkSizes: IntArray? = null
            var subPos = 0
            while (subPos + 4 <= xlen) {
                val si1 = extra[subPos].toInt() and 0xFF
                val si2 = extra[subPos + 1].toInt() and 0xFF
                val subLen = readUShortLE(extra, subPos + 2)
                subPos += 4
                if (subPos + subLen > xlen) break

                if (si1 == 'R'.code && si2 == 'A'.code && subLen >= 6) {
                    val version = readUShortLE(extra, subPos)
                    if (version == 1) {
                        chunkLength = readUShortLE(extra, subPos + 2)
                        val chunkCount = readUShortLE(extra, subPos + 4)
                        if (chunkLength > 0 && subPos + 6 + chunkCount * 2 <= subPos + subLen) {
                            chunkSizes = IntArray(chunkCount) { i ->
                                readUShortLE(extra, subPos + 6 + i * 2)
                            }
                        }
                    }
                    break
                }
                subPos += subLen
            }

            val sizes = chunkSizes ?: return null

            // Skip optional FNAME
            if ((flags and 0x08) != 0) {
                pos = skipNullTerminated(handle, pos)
            }
            // Skip optional FCOMMENT
            if ((flags and 0x10) != 0) {
                pos = skipNullTerminated(handle, pos)
            }
            // Skip optional FHCRC
            if ((flags and 0x02) != 0) {
                pos += 2
            }

            val offsets = LongArray(sizes.size)
            var currentOffset = pos
            for (i in sizes.indices) {
                offsets[i] = currentOffset
                currentOffset += sizes[i].toLong()
            }

            return RaHeader(
                chunkLength = chunkLength,
                chunkOffsets = offsets,
                chunkCompressedSizes = sizes,
            )
        }
    }

    private fun skipNullTerminated(handle: FileHandle, startPos: Long): Long {
        var pos = startPos
        val buf = ByteArray(256)
        while (true) {
            val read = handle.read(pos, buf, 0, buf.size)
            if (read <= 0) return pos
            for (i in 0 until read) {
                if (buf[i] == 0.toByte()) {
                    return pos + i + 1
                }
            }
            pos += read
        }
    }

    private fun readFully(
        handle: FileHandle,
        fileOffset: Long,
        array: ByteArray,
        arrayOffset: Int,
        byteCount: Int,
    ): Int {
        var total = 0
        while (total < byteCount) {
            val read = handle.read(
                fileOffset = fileOffset + total,
                array = array,
                arrayOffset = arrayOffset + total,
                byteCount = byteCount - total,
            )
            if (read <= 0) break
            total += read
        }
        return total
    }

    private fun readUShortLE(bytes: ByteArray, offset: Int): Int {
        return (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)
    }
}
