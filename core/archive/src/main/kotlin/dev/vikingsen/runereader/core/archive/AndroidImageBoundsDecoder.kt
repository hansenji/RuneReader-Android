package dev.vikingsen.runereader.core.archive

import android.graphics.BitmapFactory
import okio.BufferedSource

class AndroidImageBoundsDecoder : ImageBoundsDecoder {
    override fun decodeBounds(source: BufferedSource): Pair<Int, Int>? = runCatching {
        val options = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeStream(source.inputStream(), null, options)
        if (options.outWidth > 0 && options.outHeight > 0) {
            options.outWidth to options.outHeight
        } else {
            null
        }
    }.getOrNull()
}
