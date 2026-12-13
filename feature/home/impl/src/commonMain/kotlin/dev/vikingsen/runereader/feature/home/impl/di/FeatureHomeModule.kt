package dev.vikingsen.runereader.feature.home.impl.di

import dev.vikingsen.runereader.feature.home.impl.HomeViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val featureHomeModule = module {
    viewModel {
        HomeViewModel(
            authRepository = get(),
            libraryRepository = get(),
            localComicRepository = get(),
            offlineRepository = get(),
            networkMonitor = get(),
            settingsRepository = getOrNull(),
            sourceRepository = getOrNull(),
        )
    }
}
