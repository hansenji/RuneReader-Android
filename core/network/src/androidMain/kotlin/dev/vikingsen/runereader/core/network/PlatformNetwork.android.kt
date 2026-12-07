package dev.vikingsen.runereader.core.network

import android.util.Log
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp

internal actual fun createDefaultHttpClientEngine(): HttpClientEngine = OkHttp.create {
    config {
        followRedirects(false)
        followSslRedirects(false)
    }
}

internal actual fun platformLogDebug(tag: String, message: String) {
    try {
        Log.d(tag, message)
    } catch (_: RuntimeException) {
        println("$tag: $message")
    }
}
