package dev.vikingsen.runereader.di

import dev.vikingsen.runereader.AppNavViewModel
import dev.vikingsen.runereader.core.archive.coreArchiveModule
import dev.vikingsen.runereader.core.database.di.coreDatabaseModule
import dev.vikingsen.runereader.core.dictionary.coreDictionaryModule
import dev.vikingsen.runereader.core.epub.coreEpubModule
import dev.vikingsen.runereader.core.network.di.coreNetworkModule
import dev.vikingsen.runereader.core.preferences.di.corePreferencesModule
import dev.vikingsen.runereader.data.di.dataModule
import dev.vikingsen.runereader.domain.di.domainModule
import dev.vikingsen.runereader.feature.home.impl.di.featureHomeModule
import dev.vikingsen.runereader.feature.library.impl.di.featureLibraryModule
import dev.vikingsen.runereader.feature.login.impl.di.featureLoginModule
import dev.vikingsen.runereader.feature.reader.impl.di.featureReaderModule
import dev.vikingsen.runereader.feature.settings.impl.di.featureSettingsModule
import org.koin.core.module.Module
import org.koin.dsl.module
import org.koin.plugin.module.dsl.viewModel

val appModule = module {
    viewModel<AppNavViewModel>()
}

val sharedAppModules: List<Module> = listOf(
    corePreferencesModule,
    coreNetworkModule,
    coreDatabaseModule,
    coreArchiveModule,
    coreEpubModule,
    coreDictionaryModule,
    domainModule,
    dataModule,
    featureLoginModule,
    featureHomeModule,
    featureLibraryModule,
    featureReaderModule,
    featureSettingsModule,
    appModule,
)
