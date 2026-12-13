package dev.vikingsen.runereader.feature.library.impl.di

import dev.vikingsen.runereader.feature.library.impl.ui.CollectionDetailViewModel
import dev.vikingsen.runereader.feature.library.impl.ui.LibraryViewModel
import dev.vikingsen.runereader.feature.library.impl.ui.OpdsCatalogViewModel
import dev.vikingsen.runereader.feature.library.impl.ui.ReadingListDetailViewModel
import dev.vikingsen.runereader.feature.library.impl.ui.SeriesDetailViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import org.koin.plugin.module.dsl.viewModel as pluginViewModel

val featureLibraryModule = module {
    viewModel { params ->
        LibraryViewModel(
            initialShowLocalTab = params.getOrNull() ?: false,
            authRepository = get(),
            libraryRepository = get(),
            localComicRepository = get(),
            offlineRepository = get(),
            settingsRepository = get(),
            networkMonitor = get(),
            sourceRepository = getOrNull(),
        )
    }
    viewModel {
        OpdsCatalogViewModel(
            opdsRepository = get(),
            sourceRepository = getOrNull(),
        )
    }
    pluginViewModel<SeriesDetailViewModel>()
    pluginViewModel<CollectionDetailViewModel>()
    pluginViewModel<ReadingListDetailViewModel>()
}
