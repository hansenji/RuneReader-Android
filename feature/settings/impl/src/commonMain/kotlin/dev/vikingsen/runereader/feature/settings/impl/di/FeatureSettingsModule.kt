package dev.vikingsen.runereader.feature.settings.impl.di

import dev.vikingsen.runereader.feature.settings.impl.SettingsViewModel
import org.koin.dsl.module
import org.koin.plugin.module.dsl.viewModel

val featureSettingsModule = module {
    viewModel<SettingsViewModel>()
}
