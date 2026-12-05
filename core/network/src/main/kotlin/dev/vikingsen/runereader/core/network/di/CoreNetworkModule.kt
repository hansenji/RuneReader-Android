package dev.vikingsen.runereader.core.network.di

import android.util.Log
import dev.vikingsen.runereader.core.network.AuthEventBus
import dev.vikingsen.runereader.core.network.HttpClientFactory
import dev.vikingsen.runereader.core.network.KavitaRemoteDataSource
import dev.vikingsen.runereader.core.network.SanitizedKtorLogger
import dev.vikingsen.runereader.core.network.coil.KavitaImageFetcher
import dev.vikingsen.runereader.core.network.coil.KavitaImageKeyer
import dev.vikingsen.runereader.core.network.createKavitaJson
import io.ktor.client.HttpClient
import org.koin.dsl.module
import org.koin.plugin.module.dsl.single

val coreNetworkModule = module {
    single { createKavitaJson() }
    single<AuthEventBus>()
    single {
        SanitizedKtorLogger { message ->
            try {
                Log.d(SanitizedKtorLogger.TAG, message)
            } catch (_: RuntimeException) {
                println("${SanitizedKtorLogger.TAG}: $message")
            }
        }
    }
    single {
        HttpClientFactory(
            json = get(),
            tokenStorage = get(),
            preferencesManager = get(),
            authEventBus = get(),
            sanitizedLogger = get(),
        )
    }
    single<HttpClient> { get<HttpClientFactory>().create() }
    single<KavitaRemoteDataSource>()
    single<KavitaImageFetcher.Factory>()
    single<KavitaImageKeyer>()
}
