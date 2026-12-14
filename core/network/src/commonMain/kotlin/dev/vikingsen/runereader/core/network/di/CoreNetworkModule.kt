package dev.vikingsen.runereader.core.network.di

import dev.vikingsen.runereader.core.network.AuthEventBus
import dev.vikingsen.runereader.core.network.DictionaryRemoteDataSource
import dev.vikingsen.runereader.core.network.HttpClientFactory
import dev.vikingsen.runereader.core.network.KavitaRemoteDataSource
import dev.vikingsen.runereader.core.network.KosyncRemoteDataSource
import dev.vikingsen.runereader.core.network.OpdsRemoteDataSource
import dev.vikingsen.runereader.core.network.SanitizedKtorLogger
import dev.vikingsen.runereader.core.network.coil.KavitaImageFetcher
import dev.vikingsen.runereader.core.network.coil.KavitaImageKeyer
import dev.vikingsen.runereader.core.network.coil.OpdsImageFetcher
import dev.vikingsen.runereader.core.network.coil.OpdsImageKeyer
import dev.vikingsen.runereader.core.network.createKavitaJson
import dev.vikingsen.runereader.core.network.platformLogDebug
import io.ktor.client.HttpClient
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.koin.plugin.module.dsl.single

val OPDS_HTTP_CLIENT_QUALIFIER = named("opdsHttpClient")

val coreNetworkModule = module {
    single { createKavitaJson() }
    single<AuthEventBus>()
    single {
        SanitizedKtorLogger { message ->
            platformLogDebug(SanitizedKtorLogger.TAG, message)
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
    single<HttpClient>(OPDS_HTTP_CLIENT_QUALIFIER) { get<HttpClientFactory>().createOpdsClient() }
    single<KavitaRemoteDataSource>()
    single<KavitaImageFetcher.Factory>()
    single<KavitaImageKeyer>()
    single {
        OpdsRemoteDataSource(
            httpClient = get(OPDS_HTTP_CLIENT_QUALIFIER),
            preferencesManager = get(),
            tokenStorage = get(),
        )
    }
    single {
        KosyncRemoteDataSource(
            httpClient = get(OPDS_HTTP_CLIENT_QUALIFIER),
            json = get(),
        )
    }
    single {
        DictionaryRemoteDataSource(
            httpClient = get(OPDS_HTTP_CLIENT_QUALIFIER),
            json = get(),
        )
    }
    single {
        OpdsImageFetcher.Factory(
            httpClient = get(OPDS_HTTP_CLIENT_QUALIFIER),
            preferencesManager = get(),
            tokenStorage = get(),
        )
    }
    single<OpdsImageKeyer>()
}
