package dev.vikingsen.runereader.core.network

import okio.Buffer
import okio.ByteString.Companion.encodeUtf8
import okio.HashingSink
import okio.blackholeSink

/**
 * Pure-KMP implementation of KOReader's hashing utilities for KOSync:
 * - [md5Hex]: lowercase 32-char MD5 hex digest (used for `x-auth-key` and filename matching).
 * - [partialMd5]: matches KOReader's `util.partialMD5` non-even chunk sampling
 *   (`offset = 0` plus `1024 << (2 * i)` for `i = 0..10`, reading up to 1024 bytes per sample).
 */
object KosyncHasher {
    private const val SAMPLE_SIZE_BYTES = 1024
    private const val STEP_BYTES = 1024L
    private const val MAX_SAMPLE_INDEX = 10

    fun md5Hex(input: String): String = input.encodeUtf8().md5().hex()

    fun partialMd5(readAt: (offset: Long, buffer: ByteArray) -> Int): String {
        val hashingSink = HashingSink.md5(blackholeSink())
        val sampleBuffer = ByteArray(SAMPLE_SIZE_BYTES)
        val okioBuffer = Buffer()

        for (i in -1..MAX_SAMPLE_INDEX) {
            val offset = if (i < 0) 0L else STEP_BYTES shl (2 * i)
            val bytesRead = readAt(offset, sampleBuffer)
            if (bytesRead <= 0) break
            okioBuffer.write(sampleBuffer, 0, bytesRead.coerceAtMost(SAMPLE_SIZE_BYTES))
            hashingSink.write(okioBuffer, okioBuffer.size)
        }

        hashingSink.close()
        return hashingSink.hash.hex()
    }
}
