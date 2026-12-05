package dev.vikingsen.runereader.feature.home.impl.di

import dev.vikingsen.runereader.feature.home.impl.HomeViewModel
import org.koin.dsl.module
import org.koin.plugin.module.dsl.viewModel

val featureHomeModule = module {
    viewModel<HomeViewModel>()
}
