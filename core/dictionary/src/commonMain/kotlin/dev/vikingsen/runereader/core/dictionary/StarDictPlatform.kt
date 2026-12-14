package dev.vikingsen.runereader.core.dictionary

import okio.Path

internal expect fun inflateRawDeflate(
    compressed: ByteArray,
    offset: Int = 0,
    length: Int = compressed.size,
    expectedSize: Int = 65536,
): ByteArray

internal expect fun gunzipBytes(compressed: ByteArray): ByteArray

internal expect fun normalizeNfdStripDiacritics(input: String): String

internal expect fun extractZipArchiveSafely(
    zipPath: Path,
    destinationDir: Path,
): List<Path>
