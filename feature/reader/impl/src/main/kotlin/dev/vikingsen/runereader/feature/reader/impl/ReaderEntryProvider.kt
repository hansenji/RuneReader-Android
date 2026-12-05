package dev.vikingsen.runereader.feature.reader.impl

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import dev.vikingsen.runereader.feature.reader.api.ReaderRoute
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

fun EntryProviderScope<NavKey>.readerEntries(
    onNavigateBack: () -> Unit,
    onOpenChapter: (chapterId: Int, seriesId: Int, volumeId: Int, libraryId: Int) -> Unit,
) {
    entry<ReaderRoute.KavitaChapter> { route ->
        val viewModel: ReaderViewModel = koinViewModel(
            key = "kavita_reader_${route.chapterId}",
        ) {
            parametersOf(route)
        }
        ReaderRouteScreen(
            viewModel = viewModel,
            onNavigateBack = onNavigateBack,
            onOpenChapter = onOpenChapter,
        )
    }

    entry<ReaderRoute.LocalComic> { route ->
        val viewModel: ReaderViewModel = koinViewModel(
            key = "local_reader_${route.localComicId}",
        ) {
            parametersOf(route)
        }
        ReaderRouteScreen(
            viewModel = viewModel,
            onNavigateBack = onNavigateBack,
            onOpenChapter = onOpenChapter,
        )
    }
}
