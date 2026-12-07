package dev.vikingsen.runereader.core.archive

import javax.imageio.ImageIO
import okio.BufferedSource

class JvmImageBoundsDecoder : ImageBoundsDecoder {
    override fun decodeBounds(source: BufferedSource): Pair<Int, Int>? = runCatching {
        ImageIO.createImageInputStream(source.inputStream())?.use { stream ->
            val readers = ImageIO.getImageReaders(stream)
            if (!readers.hasNext()) return@use null
            val reader = readers.next()
            try {
                reader.setInput(stream, true, true)
                val width = reader.getWidth(0)
                val height = reader.getHeight(0)
                if (width > 0 && height > 0) width to height else null
            } finally {
                reader.dispose()
            }
        }
    }.getOrNull()
}
