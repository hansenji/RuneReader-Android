package dev.vikingsen.runereader.feature.library.impl

import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.domain.network.NetworkMonitor
import dev.vikingsen.runereader.domain.repository.AuthRepository
import dev.vikingsen.runereader.domain.repository.LibraryRepository
import dev.vikingsen.runereader.domain.repository.LocalComicRepository
import dev.vikingsen.runereader.domain.repository.OfflineRepository
import dev.vikingsen.runereader.domain.repository.SettingsRepository
import dev.vikingsen.runereader.feature.library.impl.di.featureLibraryModule
import dev.vikingsen.runereader.feature.library.impl.ui.CollectionDetailViewModel
import dev.vikingsen.runereader.feature.library.impl.ui.LibraryViewModel
import dev.vikingsen.runereader.feature.library.impl.ui.ReadingListDetailViewModel
import dev.vikingsen.runereader.feature.library.impl.ui.SeriesDetailViewModel
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.parameter.parametersOf
import org.koin.dsl.module

@OptIn(ExperimentalCoroutinesApi::class)
class FeatureLibraryModuleTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `featureLibraryModule resolves all ViewModels with parameters`() {
        val authRepository: AuthRepository = mockk(relaxed = true)
        val libraryRepository: LibraryRepository = mockk(relaxed = true)
        val localComicRepository: LocalComicRepository = mockk(relaxed = true)
        val offlineRepository: OfflineRepository = mockk(relaxed = true)
        val settingsRepository: SettingsRepository = mockk(relaxed = true)
        val networkMonitor: NetworkMonitor = mockk(relaxed = true)

        every { authRepository.authState } returns MutableStateFlow(AuthState.LocalOnly)
        every { libraryRepository.observeLibraries(any()) } returns emptyFlow()
        coEvery { libraryRepository.getSeriesDetail(any(), any()) } returns Result.failure(RuntimeException("skip"))
        coEvery { libraryRepository.getSeriesInCollection(any(), any()) } returns Result.success(emptyList())
        coEvery { libraryRepository.getReadingListItems(any(), any()) } returns Result.success(emptyList())
        every { localComicRepository.observeLocalComics() } returns emptyFlow()
        every { offlineRepository.observePinnedChapters() } returns emptyFlow()
        every { offlineRepository.observeDownloadStates(any()) } returns emptyFlow()
        every { settingsRepository.observePreferences() } returns MutableStateFlow(AppPreferences())
        every { networkMonitor.isOnline } returns MutableStateFlow(true)

        val koinApp = startKoin {
            modules(
                module {
                    single { authRepository }
                    single { libraryRepository }
                    single { localComicRepository }
                    single { offlineRepository }
                    single { settingsRepository }
                    single { networkMonitor }
                },
                featureLibraryModule,
            )
        }

        try {
            val koin = koinApp.koin
            assertNotNull(koin.get<LibraryViewModel> { parametersOf(true) })
            assertNotNull(koin.get<SeriesDetailViewModel> { parametersOf("default", 42) })
            assertNotNull(koin.get<CollectionDetailViewModel> { parametersOf("default", 7, "Col") })
            assertNotNull(koin.get<ReadingListDetailViewModel> { parametersOf("default", 9, "RL") })
        } finally {
            stopKoin()
        }
    }
}
