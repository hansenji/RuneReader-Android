package dev.vikingsen.runereader.core.network

import io.ktor.client.engine.HttpClientEngine

internal expect fun createDefaultHttpClientEngine(): HttpClientEngine

internal expect fun platformLogDebug(tag: String, message: String)
