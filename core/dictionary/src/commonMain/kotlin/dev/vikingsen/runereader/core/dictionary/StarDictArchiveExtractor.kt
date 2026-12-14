package dev.vikingsen.runereader.core.dictionary

import okio.FileSystem
import okio.Path

object StarDictArchiveExtractor {
    const val INDEX_DB_FILENAME = "rune_index.db"

    fun extractAndValidate(
        fileSystem: FileSystem,
        zipPath: Path,
        destinationDir: Path,
    ): StarDictDirectoryFiles {
        val extractedPaths = extractZipArchiveSafely(zipPath, destinationDir)
        return locateStarDictFiles(fileSystem, destinationDir, extractedPaths)
    }

    fun locateStarDictFiles(
        fileSystem: FileSystem,
        directory: Path,
        knownFiles: List<Path>? = null,
    ): StarDictDirectoryFiles {
        val allFiles = knownFiles ?: listAllFiles(fileSystem, directory)

        val ifoPath = allFiles.firstOrNull { it.name.lowercase().endsWith(".ifo") }
            ?: throw IllegalArgumentException("StarDict archive is missing a .ifo file")

        val basePrefix = ifoPath.name.dropLast(4).lowercase()
        val siblingDir = ifoPath.parent ?: directory
        val siblings = allFiles.filter { it.parent == siblingDir }

        fun findBySuffix(suffix: String): Path? {
            return siblings.firstOrNull {
                val lower = it.name.lowercase()
                lower == "$basePrefix$suffix"
            } ?: allFiles.firstOrNull { it.name.lowercase().endsWith(suffix) }
        }

        val plainIdx = findBySuffix(".idx")
        val gzIdx = findBySuffix(".idx.gz")
        val (idxPath, isIdxGzipped) = when {
            plainIdx != null -> plainIdx to false
            gzIdx != null -> gzIdx to true
            else -> throw IllegalArgumentException("StarDict archive is missing a .idx or .idx.gz file")
        }

        val dzDict = findBySuffix(".dict.dz")
        val plainDict = findBySuffix(".dict")
        val (dictPath, isDictCompressed) = when {
            dzDict != null -> dzDict to true
            plainDict != null -> plainDict to false
            else -> throw IllegalArgumentException("StarDict archive is missing a .dict or .dict.dz file")
        }

        val synPath = findBySuffix(".syn")

        return StarDictDirectoryFiles(
            directory = directory,
            ifoPath = ifoPath,
            idxPath = idxPath,
            isIdxGzipped = isIdxGzipped,
            dictPath = dictPath,
            isDictCompressed = isDictCompressed,
            synPath = synPath,
            indexDbPath = directory / INDEX_DB_FILENAME,
        )
    }

    fun computeDirectorySizeBytes(fileSystem: FileSystem, directory: Path): Long {
        return listAllFiles(fileSystem, directory).sumOf { path ->
            fileSystem.metadataOrNull(path)?.size ?: 0L
        }
    }

    private fun listAllFiles(fileSystem: FileSystem, directory: Path): List<Path> {
        if (!fileSystem.exists(directory)) return emptyList()
        val result = mutableListOf<Path>()
        val queue = ArrayDeque<Path>()
        queue.add(directory)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            val children = runCatching { fileSystem.list(current) }.getOrDefault(emptyList())
            for (child in children) {
                val meta = fileSystem.metadataOrNull(child) ?: continue
                if (meta.isDirectory) {
                    queue.add(child)
                } else {
                    result.add(child)
                }
            }
        }
        return result
    }
}
