package dev.vikingsen.runereader.feature.reader.impl

import coil3.BitmapImage
import coil3.Image
import dev.vikingsen.runereader.core.panels.PanelImage

internal actual fun readPanelImage(image: Image, maxWidth: Int): PanelImage? {
    val source = (image as? BitmapImage)?.bitmap ?: return null
    if (source.width <= 0 || source.height <= 0) return null
    val scale = maxOf(1f, source.width.toFloat() / maxWidth)
    val width = (source.width / scale).toInt().coerceAtLeast(1)
    val height = (source.height / scale).toInt().coerceAtLeast(1)
    val pixels = IntArray(width * height)
    for (y in 0 until height) {
        val sy = (y * scale).toInt().coerceAtMost(source.height - 1)
        for (x in 0 until width) {
            pixels[y * width + x] = source.getColor((x * scale).toInt().coerceAtMost(source.width - 1), sy)
        }
    }
    return PanelImage(width, height, pixels)
}
