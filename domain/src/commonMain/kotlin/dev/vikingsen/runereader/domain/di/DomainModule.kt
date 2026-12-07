package dev.vikingsen.runereader.domain.di

import dev.vikingsen.runereader.domain.usecase.ComputeReaderSpreadsUseCase
import dev.vikingsen.runereader.domain.usecase.DetectReadingDirectionUseCase
import dev.vikingsen.runereader.domain.usecase.LoginUseCase
import dev.vikingsen.runereader.domain.usecase.NormalizeServerUrlUseCase
import org.koin.dsl.module
import org.koin.plugin.module.dsl.factory

val domainModule = module {
    factory<NormalizeServerUrlUseCase>()
    factory<LoginUseCase>()
    factory<ComputeReaderSpreadsUseCase>()
    factory<DetectReadingDirectionUseCase>()
}
