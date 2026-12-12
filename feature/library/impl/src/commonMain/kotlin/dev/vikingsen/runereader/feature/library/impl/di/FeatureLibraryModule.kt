package dev.vikingsen.runereader.feature.library.impl.di

import dev.vikingsen.runereader.feature.library.impl.ui.CollectionDetailViewModel
import dev.vikingsen.runereader.feature.library.impl.ui.LibraryViewModel
import dev.vikingsen.runereader.feature.library.impl.ui.OpdsCatalogViewModel
import dev.vikingsen.runereader.feature.library.impl.ui.ReadingListDetailViewModel
import dev.vikingsen.runereader.feature.library.impl.ui.SeriesDetailViewModel
import org.koin.dsl.module
import org.koin.plugin.module.dsl.viewModel

val featureLibraryModule = module {
    viewModel<LibraryViewModel>()
    viewModel<OpdsCatalogViewModel>()
    viewModel<SeriesDetailViewModel>()
    viewModel<CollectionDetailViewModel>()
    viewModel<ReadingListDetailViewModel>()
}
