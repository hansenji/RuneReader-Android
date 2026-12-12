package dev.vikingsen.runereader.core.network.coil

import coil3.key.Keyer
import coil3.request.Options
import dev.vikingsen.runereader.core.model.OpdsImage

class OpdsImageKeyer : Keyer<OpdsImage> {
    override fun key(data: OpdsImage, options: Options): String =
        "opds|${data.catalogId}|${data.url}"
}
