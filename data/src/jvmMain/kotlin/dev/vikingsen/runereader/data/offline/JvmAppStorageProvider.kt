package dev.vikingsen.runereader.data.offline

import java.io.File
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toOkioPath

class JvmAppStorageProvider(
    private val dataRoot: File = defaultDataDir(),
    private val cacheRoot: File = defaultCacheDir(),
    override val fileSystem: FileSystem = FileSystem.SYSTEM,
) : AppStorageProvider {

    override val filesDir: Path
        get() {
            dataRoot.mkdirs()
            return dataRoot.toOkioPath()
        }

    override val cacheDir: Path
        get() {
            cacheRoot.mkdirs()
            return cacheRoot.toOkioPath()
        }

    override fun usableSpaceBytes(path: Path): Long {
        val target = path.toFile()
        val existing = if (target.exists()) target else dataRoot.apply { mkdirs() }
        return existing.usableSpace
    }

    companion object {
        fun defaultDataDir(): File {
            val os = System.getProperty("os.name").orEmpty().lowercase()
            val home = System.getProperty("user.home").orEmpty()
            return when {
                os.contains("mac") -> File(home, "Library/Application Support/RuneReader")
                os.contains("win") -> {
                    val appData = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() } ?: home
                    File(appData, "RuneReader")
                }
                else -> {
                    val xdg = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
                        ?: File(home, ".local/share").path
                    File(xdg, "runereader")
                }
            }
        }

        fun defaultCacheDir(): File {
            val os = System.getProperty("os.name").orEmpty().lowercase()
            val home = System.getProperty("user.home").orEmpty()
            return when {
                os.contains("mac") -> File(home, "Library/Caches/RuneReader")
                os.contains("win") -> {
                    val appData = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() } ?: home
                    File(appData, "RuneReader/Cache")
                }
                else -> {
                    val xdg = System.getenv("XDG_CACHE_HOME")?.takeIf { it.isNotBlank() }
                        ?: File(home, ".cache").path
                    File(xdg, "runereader")
                }
            }
        }
    }
}
