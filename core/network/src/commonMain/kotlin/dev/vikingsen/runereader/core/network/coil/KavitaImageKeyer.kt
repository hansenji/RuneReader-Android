package dev.vikingsen.runereader.core.network.coil

import coil3.key.Keyer
import coil3.request.Options
import dev.vikingsen.runereader.core.model.KavitaImage
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import kotlinx.coroutines.runBlocking

class KavitaImageKeyer(
    private val preferencesManager: PreferencesManager,
) : Keyer<KavitaImage> {

    override fun key(data: KavitaImage, options: Options): String {
        val serverUrl = runBlocking { preferencesManager.getServerUrl() }
        return "${serverUrl.orEmpty()}|${data.cacheId}"
    }
}
