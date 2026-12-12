package dev.vikingsen.runereader.core.network.coil

import coil3.key.Keyer
import coil3.request.Options
import dev.vikingsen.runereader.core.model.KavitaImage

class KavitaImageKeyer : Keyer<KavitaImage> {
    override fun key(data: KavitaImage, options: Options): String =
        "${data.serverId}|${data.cacheId}"
}
