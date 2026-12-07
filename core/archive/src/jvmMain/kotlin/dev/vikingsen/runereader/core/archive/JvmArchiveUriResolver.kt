package dev.vikingsen.runereader.core.archive

import java.net.URI
import okio.Path
import okio.Path.Companion.toPath

class JvmArchiveUriResolver : ArchiveUriResolver {
    override fun resolveToPath(uriOrPath: String): Path = when {
        uriOrPath.startsWith("file:", ignoreCase = true) -> {
            val parsedPath = URI(uriOrPath).path
                ?: throw IllegalArgumentException("Invalid file URI: $uriOrPath")
            parsedPath.toPath()
        }
        else -> uriOrPath.toPath()
    }
}
