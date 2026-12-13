package dev.vikingsen.runereader.feature.reader.impl

import coil3.BitmapImage
import coil3.Image
import coil3.asImage
import coil3.request.ImageRequest
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Rect

internal actual fun cropCoilImageMargins(image: Image): Image {
    val bitmapImage = image as? BitmapImage ?: return image
    val source = bitmapImage.bitmap
    val width = source.width
    val height = source.height
    if (width <= 0 || height <= 0) return image

    val bounds = MarginCropDetector.detectBounds(width, height) { x, y ->
        source.getColor(x, y)
    } ?: return image

    val cropped = Bitmap()
    cropped.allocN32Pixels(bounds.width, bounds.height)
    val skiaImage = org.jetbrains.skia.Image.makeFromBitmap(source)
    Canvas(cropped).drawImageRect(
        image = skiaImage,
        src = Rect.makeXYWH(
            bounds.left.toFloat(),
            bounds.top.toFloat(),
            bounds.width.toFloat(),
            bounds.height.toFloat(),
        ),
        dst = Rect.makeWH(
            bounds.width.toFloat(),
            bounds.height.toFloat(),
        ),
    )
    cropped.setImmutable()
    return cropped.asImage()
}

internal actual fun ImageRequest.Builder.configureAutoCropMargins(enabled: Boolean): ImageRequest.Builder {
    if (!enabled) return this
    extras[AutoCropMarginsKey] = true
    memoryCacheKeyExtra("auto_crop", "1")
    return this
}
