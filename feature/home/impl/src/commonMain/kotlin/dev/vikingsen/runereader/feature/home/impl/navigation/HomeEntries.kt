package dev.vikingsen.runereader.feature.home.impl.navigation

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dev.vikingsen.runereader.feature.home.api.HomeRoute
import dev.vikingsen.runereader.feature.home.impl.HomeScreen
import dev.vikingsen.runereader.feature.home.impl.HomeViewModel
import org.koin.compose.viewmodel.koinViewModel

fun EntryProviderScope<NavKey>.homeEntries(
    onOpenSeries: (serverId: String, seriesId: Int) -> Unit,
    onOpenChapter: (serverId: String, chapterId: Int, seriesId: Int, volumeId: Int, libraryId: Int) -> Unit,
    onOpenLocalComic: (Long) -> Unit,
    onOpenCollection: (serverId: String, collectionId: Int, title: String) -> Unit,
    onOpenReadingList: (serverId: String, readingListId: Int, title: String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    entry<HomeRoute> {
        val viewModel: HomeViewModel = koinViewModel()
        HomeScreen(
            viewModel = viewModel,
            onOpenSeries = onOpenSeries,
            onOpenChapter = onOpenChapter,
            onOpenLocalComic = onOpenLocalComic,
            onOpenCollection = onOpenCollection,
            onOpenReadingList = onOpenReadingList,
            onOpenSettings = onOpenSettings,
        )
    }
}
