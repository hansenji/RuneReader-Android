package dev.vikingsen.runereader.core.archive

import okio.Path

interface ArchiveUriResolver {
    fun resolveToPath(uriOrPath: String): Path
}
