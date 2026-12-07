package dev.vikingsen.runereader.feature.reader.impl.di

import dev.vikingsen.runereader.feature.reader.impl.ReaderViewModel
import org.koin.dsl.module
import org.koin.plugin.module.dsl.viewModel

val featureReaderModule = module {
    viewModel<ReaderViewModel>()
}
