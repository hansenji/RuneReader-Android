package dev.vikingsen.runereader.feature.library.impl

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dev.vikingsen.runereader.feature.library.api.CollectionDetailRoute
import dev.vikingsen.runereader.feature.library.api.LibraryRoute
import dev.vikingsen.runereader.feature.library.api.ReadingListDetailRoute
import dev.vikingsen.runereader.feature.library.api.SeriesDetailRoute
import dev.vikingsen.runereader.feature.library.impl.ui.CollectionDetailScreen
import dev.vikingsen.runereader.feature.library.impl.ui.CollectionDetailViewModel
import dev.vikingsen.runereader.feature.library.impl.ui.LibraryScreen
import dev.vikingsen.runereader.feature.library.impl.ui.LibraryViewModel
import dev.vikingsen.runereader.feature.library.impl.ui.OpdsCatalogViewModel
import dev.vikingsen.runereader.feature.library.impl.ui.ReadingListDetailScreen
import dev.vikingsen.runereader.feature.library.impl.ui.ReadingListDetailViewModel
import dev.vikingsen.runereader.feature.library.impl.ui.SeriesDetailScreen
import dev.vikingsen.runereader.feature.library.impl.ui.SeriesDetailViewModel
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

fun EntryProviderScope<NavKey>.libraryEntries(
    onOpenSeries: (serverId: String, seriesId: Int) -> Unit,
    onOpenChapter: (serverId: String, chapterId: Int, seriesId: Int, volumeId: Int, libraryId: Int) -> Unit,
    onOpenLocalComic: (Long) -> Unit,
    onNavigateBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onAddServer: () -> Unit = onOpenSettings,
) {
    entry<LibraryRoute> { route ->
        val viewModel: LibraryViewModel = koinViewModel {
            parametersOf(route.showLocalTab)
        }
        val opdsViewModel: OpdsCatalogViewModel = koinViewModel()
        LibraryScreen(
            viewModel = viewModel,
            opdsViewModel = opdsViewModel,
            onOpenSeries = onOpenSeries,
            onOpenChapter = onOpenChapter,
            onOpenLocalComic = onOpenLocalComic,
            onOpenSettings = onOpenSettings,
            onAddServer = onAddServer,
        )
    }

    entry<SeriesDetailRoute> { route ->
        val viewModel: SeriesDetailViewModel = koinViewModel(
            key = "series_${route.serverId}_${route.seriesId}",
        ) {
            parametersOf(route.serverId, route.seriesId)
        }
        SeriesDetailScreen(
            viewModel = viewModel,
            onOpenChapter = onOpenChapter,
            onNavigateBack = onNavigateBack,
        )
    }

    entry<CollectionDetailRoute> { route ->
        val viewModel: CollectionDetailViewModel = koinViewModel(
            key = "collection_${route.serverId}_${route.collectionId}",
        ) {
            parametersOf(route.serverId, route.collectionId, route.title)
        }
        CollectionDetailScreen(
            viewModel = viewModel,
            onOpenSeries = onOpenSeries,
            onNavigateBack = onNavigateBack,
        )
    }

    entry<ReadingListDetailRoute> { route ->
        val viewModel: ReadingListDetailViewModel = koinViewModel(
            key = "readinglist_${route.serverId}_${route.readingListId}",
        ) {
            parametersOf(route.serverId, route.readingListId, route.title)
        }
        ReadingListDetailScreen(
            viewModel = viewModel,
            onOpenSeries = onOpenSeries,
            onOpenChapter = onOpenChapter,
            onNavigateBack = onNavigateBack,
        )
    }
}
