package dev.vikingsen.runereader.core.dictionary

import okio.Path
import okio.Path.Companion.toPath
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.Normalizer
import java.util.zip.GZIPInputStream
import java.util.zip.Inflater
import java.util.zip.ZipInputStream

private val COMBINING_DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")

internal actual fun inflateRawDeflate(
    compressed: ByteArray,
    offset: Int,
    length: Int,
    expectedSize: Int,
): ByteArray {
    val inflater = Inflater(true)
    return try {
        inflater.setInput(compressed, offset, length)
        val out = ByteArrayOutputStream(expectedSize.coerceAtLeast(256))
        val buffer = ByteArray(8192)
        while (!inflater.finished()) {
            val count = inflater.inflate(buffer)
            if (count > 0) {
                out.write(buffer, 0, count)
            } else if (inflater.needsInput() || inflater.needsDictionary()) {
                break
            }
        }
        out.toByteArray()
    } finally {
        inflater.end()
    }
}

internal actual fun gunzipBytes(compressed: ByteArray): ByteArray {
    return GZIPInputStream(ByteArrayInputStream(compressed)).use { it.readBytes() }
}

internal actual fun normalizeNfdStripDiacritics(input: String): String {
    val nfd = Normalizer.normalize(input, Normalizer.Form.NFD)
    return COMBINING_DIACRITICS_REGEX.replace(nfd, "")
}

internal actual fun extractZipArchiveSafely(
    zipPath: Path,
    destinationDir: Path,
): List<Path> {
    val destRoot = File(destinationDir.toString()).canonicalFile
    if (!destRoot.exists()) {
        destRoot.mkdirs()
    }
    val extracted = mutableListOf<Path>()
    ZipInputStream(FileInputStream(File(zipPath.toString()))).use { zis ->
        while (true) {
            val entry = zis.nextEntry ?: break
            try {
                if (entry.isDirectory) continue
                val entryName = entry.name.replace('\\', '/')
                if (entryName.startsWith("__MACOSX/") || entryName.contains("/._")) continue
                val targetFile = File(destRoot, entryName).canonicalFile
                val rootPrefix = destRoot.path + File.separator
                if (targetFile.path != destRoot.path && !targetFile.path.startsWith(rootPrefix)) {
                    throw IllegalArgumentException("Zip entry escapes destination directory: $entryName")
                }
                targetFile.parentFile?.mkdirs()
                FileOutputStream(targetFile).use { fos ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = zis.read(buffer)
                        if (read <= 0) break
                        fos.write(buffer, 0, read)
                    }
                }
                extracted.add(targetFile.absolutePath.toPath())
            } finally {
                zis.closeEntry()
            }
        }
    }
    return extracted
}
