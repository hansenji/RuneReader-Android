package dev.vikingsen.runereader.core.preferences.di

import dev.vikingsen.runereader.core.preferences.DataStorePreferencesManager
import dev.vikingsen.runereader.core.preferences.JvmPreferencesPaths
import dev.vikingsen.runereader.core.preferences.JvmTinkTokenStorage
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.core.preferences.TokenStorage
import org.koin.core.module.Module
import org.koin.dsl.module

actual val corePreferencesModule: Module = module {
    single<TokenStorage> {
        JvmTinkTokenStorage(configDir = JvmPreferencesPaths.defaultConfigDir())
    }
    single<PreferencesManager> {
        DataStorePreferencesManager(
            producePath = {
                JvmPreferencesPaths.defaultConfigDir() / DataStorePreferencesManager.PREFS_FILE_NAME
            },
        )
    }
}
