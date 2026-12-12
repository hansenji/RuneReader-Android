package dev.vikingsen.runereader.data.repository

import android.content.Context
import dev.vikingsen.runereader.core.database.RuneReaderDatabase
import dev.vikingsen.runereader.core.network.AuthEventBus
import dev.vikingsen.runereader.core.network.KavitaRemoteDataSource
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.core.preferences.TokenStorage
import dev.vikingsen.runereader.data.offline.AndroidAppStorageProvider
import dev.vikingsen.runereader.data.offline.AppStorageProvider
import dev.vikingsen.runereader.data.sync.ProgressSyncEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

fun AuthRepositoryImpl(
    context: Context,
    remoteDataSource: KavitaRemoteDataSource,
    preferencesManager: PreferencesManager,
    tokenStorage: TokenStorage,
    authEventBus: AuthEventBus,
    database: RuneReaderDatabase,
    progressSyncEngine: ProgressSyncEngine,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    storageProvider: AppStorageProvider = AndroidAppStorageProvider(context),
    onClearKavitaDownloads: suspend (serverId: String?) -> Unit = {},
): AuthRepositoryImpl = AuthRepositoryImpl(
    remoteDataSource = remoteDataSource,
    preferencesManager = preferencesManager,
    tokenStorage = tokenStorage,
    authEventBus = authEventBus,
    database = database,
    progressSyncEngine = progressSyncEngine,
    storageProvider = storageProvider,
    scope = scope,
    onClearKavitaDownloads = onClearKavitaDownloads,
)
