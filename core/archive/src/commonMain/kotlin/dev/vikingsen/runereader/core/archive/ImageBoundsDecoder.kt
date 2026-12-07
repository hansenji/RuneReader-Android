package dev.vikingsen.runereader.core.archive

import okio.BufferedSource

interface ImageBoundsDecoder {
    fun decodeBounds(source: BufferedSource): Pair<Int, Int>?
}

expect fun defaultImageBoundsDecoder(): ImageBoundsDecoder
