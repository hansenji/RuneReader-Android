package dev.vikingsen.runereader.core.archive

import android.content.Context
import android.net.Uri
import okio.ByteString.Companion.encodeUtf8
import okio.FileNotFoundException
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toOkioPath
import okio.Path.Companion.toPath
import okio.buffer
import okio.source

class AndroidArchiveUriResolver(
    private val context: Context,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : ArchiveUriResolver {

    private val uriCopyLocks = mutableMapOf<String, Any>()

    override fun resolveToPath(uriOrPath: String): Path = when {
        uriOrPath.startsWith("content://", ignoreCase = true) -> copyContentUriOnce(uriOrPath)
        uriOrPath.startsWith("file:", ignoreCase = true) -> {
            val parsedPath = Uri.parse(uriOrPath).path
                ?: throw IllegalArgumentException("Invalid file URI: $uriOrPath")
            parsedPath.toPath()
        }
        else -> uriOrPath.toPath()
    }

    private fun copyContentUriOnce(uriString: String): Path {
        val lock = synchronized(uriCopyLocks) { uriCopyLocks.getOrPut(uriString) { Any() } }
        synchronized(lock) {
            val cacheDir = context.cacheDir.toOkioPath() / CBZ_CACHE_DIR
            val hash = uriString.encodeUtf8().sha256().hex()
            val cachedPath = cacheDir / "$hash.cbz"
            val existingMeta = fileSystem.metadataOrNull(cachedPath)
            if (existingMeta != null && existingMeta.isRegularFile && (existingMeta.size ?: 0L) > 0L) {
                return cachedPath
            }
            fileSystem.createDirectories(cacheDir)
            val tempPath = cacheDir / "$hash.cbz.tmp"
            try {
                val uri = Uri.parse(uriString)
                val inputStream = context.contentResolver.openInputStream(uri)
                    ?: throw FileNotFoundException("Unable to open content URI: $uriString")
                inputStream.source().use { src ->
                    fileSystem.sink(tempPath).buffer().use { dst ->
                        dst.writeAll(src)
                    }
                }
                if ((fileSystem.metadataOrNull(tempPath)?.size ?: 0L) == 0L) {
                    throw IOException("Content URI archive is empty: $uriString")
                }
                try {
                    fileSystem.atomicMove(tempPath, cachedPath)
                } catch (_: Throwable) {
                    if (fileSystem.exists(cachedPath)) {
                        fileSystem.delete(cachedPath)
                    }
                    fileSystem.copy(tempPath, cachedPath)
                    fileSystem.delete(tempPath)
                }
                return cachedPath
            } catch (t: Throwable) {
                runCatching { fileSystem.delete(tempPath) }
                throw t
            }
        }
    }

    private companion object {
        const val CBZ_CACHE_DIR = "cbz_cache"
    }
}
