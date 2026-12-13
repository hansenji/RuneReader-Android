package dev.vikingsen.runereader.feature.reader.impl

import android.graphics.Bitmap
import android.os.Build
import coil3.BitmapImage
import coil3.Image
import coil3.asImage
import coil3.request.ImageRequest
import coil3.request.allowHardware

internal actual fun cropCoilImageMargins(image: Image): Image {
    val bitmapImage = image as? BitmapImage ?: return image
    val source = bitmapImage.bitmap
    val readable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && source.config == Bitmap.Config.HARDWARE) {
        source.copy(Bitmap.Config.ARGB_8888, false) ?: return image
    } else {
        source
    }

    val width = readable.width
    val height = readable.height
    if (width <= 0 || height <= 0) return image

    val pixels = IntArray(width * height)
    readable.getPixels(pixels, 0, width, 0, 0, width, height)

    val bounds = MarginCropDetector.detectBounds(width, height) { x, y ->
        pixels[y * width + x]
    }
    if (bounds == null) {
        if (readable !== source) readable.recycle()
        return image
    }

    val cropped = Bitmap.createBitmap(
        readable,
        bounds.left,
        bounds.top,
        bounds.width,
        bounds.height,
    )
    if (readable !== source) readable.recycle()
    return cropped.asImage()
}

internal actual fun ImageRequest.Builder.configureAutoCropMargins(enabled: Boolean): ImageRequest.Builder {
    if (!enabled) return this
    extras[AutoCropMarginsKey] = true
    memoryCacheKeyExtra("auto_crop", "1")
    allowHardware(false)
    return this
}
