package dev.vikingsen.runereader.data.offline

import okio.FileSystem
import okio.Path

interface AppStorageProvider {
    val fileSystem: FileSystem
    val filesDir: Path
    val cacheDir: Path
    fun usableSpaceBytes(path: Path): Long
}
