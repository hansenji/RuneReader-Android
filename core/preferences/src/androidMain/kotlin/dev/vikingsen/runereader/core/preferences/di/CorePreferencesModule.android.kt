package dev.vikingsen.runereader.core.preferences.di

import dev.vikingsen.runereader.core.preferences.DataStorePreferencesManager
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.core.preferences.TinkTokenStorage
import dev.vikingsen.runereader.core.preferences.TokenStorage
import okio.Path.Companion.toOkioPath
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.plugin.module.dsl.single

actual val corePreferencesModule: Module = module {
    single<TinkTokenStorage>() bind TokenStorage::class
    single<PreferencesManager> {
        val appContext = androidContext().applicationContext ?: androidContext()
        DataStorePreferencesManager(
            producePath = { appContext.filesDir.toOkioPath() / DataStorePreferencesManager.PREFS_FILE_NAME },
        )
    }
}
