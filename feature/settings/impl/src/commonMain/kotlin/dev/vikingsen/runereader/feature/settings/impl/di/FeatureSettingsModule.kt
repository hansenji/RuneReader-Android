package dev.vikingsen.runereader.feature.settings.impl.di

import dev.vikingsen.runereader.feature.settings.impl.SettingsViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val featureSettingsModule = module {
    viewModel {
        SettingsViewModel(
            authRepository = get(),
            settingsRepository = get(),
            offlineRepository = get(),
            readerRepository = get(),
            opdsRepository = get(),
            sourceRepository = getOrNull(),
            dictionaryRepository = getOrNull(),
        )
    }
}
