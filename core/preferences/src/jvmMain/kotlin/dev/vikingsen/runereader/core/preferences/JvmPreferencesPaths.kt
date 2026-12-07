package dev.vikingsen.runereader.core.preferences

import java.io.File
import okio.Path
import okio.Path.Companion.toOkioPath

object JvmPreferencesPaths {
    fun defaultConfigDir(): Path {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        val home = System.getProperty("user.home").orEmpty()
        val dir = when {
            os.contains("mac") -> File(home, "Library/Application Support/RuneReader")
            os.contains("win") -> {
                val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() } ?: home
                File(appData, "RuneReader")
            }
            else -> {
                val xdg = System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() }
                    ?: File(home, ".config").path
                File(xdg, "runereader")
            }
        }
        dir.mkdirs()
        return dir.toOkioPath()
    }
}
