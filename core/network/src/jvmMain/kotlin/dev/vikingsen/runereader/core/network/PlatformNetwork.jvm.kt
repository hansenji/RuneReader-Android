package dev.vikingsen.runereader.core.network

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp

internal actual fun createDefaultHttpClientEngine(): HttpClientEngine = OkHttp.create {
    config {
        followRedirects(false)
        followSslRedirects(false)
    }
}

internal actual fun platformLogDebug(tag: String, message: String) {
    println("$tag: $message")
}
