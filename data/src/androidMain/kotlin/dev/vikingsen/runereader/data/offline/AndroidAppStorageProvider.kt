package dev.vikingsen.runereader.data.offline

import android.content.Context
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toOkioPath

class AndroidAppStorageProvider(
    private val context: Context,
    override val fileSystem: FileSystem = FileSystem.SYSTEM,
) : AppStorageProvider {

    override val filesDir: Path
        get() = context.filesDir.toOkioPath()

    override val cacheDir: Path
        get() = context.cacheDir.toOkioPath()

    override fun usableSpaceBytes(path: Path): Long {
        val target = path.toFile()
        val existing = if (target.exists()) target else context.filesDir
        return existing.usableSpace
    }
}
