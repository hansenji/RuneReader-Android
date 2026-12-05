package dev.vikingsen.runereader.di

import dev.vikingsen.runereader.AppNavViewModel
import org.koin.dsl.module
import org.koin.plugin.module.dsl.viewModel

val appModule = module {
    viewModel<AppNavViewModel>()
}
