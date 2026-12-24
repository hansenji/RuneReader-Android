package dev.vikingsen.runereader.feature.reader.impl

import android.graphics.Bitmap
import android.os.Build
import androidx.core.graphics.scale
import coil3.BitmapImage
import coil3.Image
import dev.vikingsen.runereader.core.panels.PanelImage

internal actual fun readPanelImage(image: Image, maxWidth: Int): PanelImage? {
    val source = (image as? BitmapImage)?.bitmap ?: return null
    if (source.width <= 0 || source.height <= 0) return null
    // Hardware bitmaps cannot be read or scaled in software: copy first.
    val readable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && source.config == Bitmap.Config.HARDWARE) {
        source.copy(Bitmap.Config.ARGB_8888, false) ?: return null
    } else {
        source
    }
    // Nearest-neighbour, like the JVM path: filtering blurs thin panel borders into "gutters".
    val scaled = if (readable.width > maxWidth) {
        readable.scale(maxWidth, (readable.height * maxWidth / readable.width).coerceAtLeast(1), filter = false)
    } else {
        readable
    }
    val pixels = IntArray(scaled.width * scaled.height)
    scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
    val result = PanelImage(scaled.width, scaled.height, pixels)
    if (scaled !== readable && scaled !== source) scaled.recycle()
    if (readable !== source) readable.recycle()
    return result
}
