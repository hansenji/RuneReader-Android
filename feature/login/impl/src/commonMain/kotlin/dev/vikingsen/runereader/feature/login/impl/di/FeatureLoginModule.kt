package dev.vikingsen.runereader.feature.login.impl.di

import dev.vikingsen.runereader.feature.login.impl.LoginViewModel
import org.koin.dsl.module
import org.koin.plugin.module.dsl.viewModel

val featureLoginModule = module {
    viewModel<LoginViewModel>()
}
