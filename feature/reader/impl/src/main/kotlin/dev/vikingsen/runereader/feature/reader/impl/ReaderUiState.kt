package dev.vikingsen.runereader.feature.reader.impl

import androidx.compose.runtime.Immutable
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.FitMode
import dev.vikingsen.runereader.core.model.PageSource
import dev.vikingsen.runereader.core.model.ReaderBackground
import dev.vikingsen.runereader.core.model.ReaderChapterInfo
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.model.ReaderScreenTimeout
import dev.vikingsen.runereader.core.model.ReaderSpread
import dev.vikingsen.runereader.feature.reader.api.ChapterStartPosition

@Immutable
internal data class ReaderSessionSettings(
    val readerMode: ReaderMode = ReaderMode.LTR,
    val fitMode: FitMode = FitMode.SCREEN,
    val doublePageMode: DoublePageMode = DoublePageMode.AUTO,
    val coverOffsetEnabled: Boolean = true,
    val background: ReaderBackground = ReaderBackground.PURE_BLACK,
    val screenTimeout: ReaderScreenTimeout = ReaderScreenTimeout.SYSTEM_DEFAULT,
    val volumeKeysEnabled: Boolean = false,
    val showPageCounterWhenHudHidden: Boolean = true,
)

@Immutable
internal sealed interface ReaderUiState {
    data object Loading : ReaderUiState

    @Immutable
    data class Error(
        val message: String? = null,
    ) : ReaderUiState

    @Immutable
    data class UnsupportedFormat(
        val seriesName: String,
        val chapterTitle: String,
        val format: ContentFormat,
    ) : ReaderUiState

    @Immutable
    data class Empty(
        val seriesName: String,
        val chapterTitle: String,
    ) : ReaderUiState

    @Immutable
    data class Reading(
        val chapterInfo: ReaderChapterInfo,
        val spreads: List<ReaderSpread>,
        val currentPage: Int,
        val currentSpreadIndex: Int,
        val settings: ReaderSessionSettings,
        val hasSeriesOverrides: Boolean = false,
        val isDoublePageActive: Boolean,
        val isHudVisible: Boolean,
        val isSettingsSheetVisible: Boolean,
        val resolvedPages: Map<Int, PageSource>,
        val showChapterTransitionBanner: Boolean = false,
    ) : ReaderUiState {
        val totalPages: Int
            get() = chapterInfo.pageCount

        val currentSpread: ReaderSpread?
            get() = spreads.getOrNull(currentSpreadIndex)
    }
}

internal sealed interface ReaderEffect {
    data object NavigateBack : ReaderEffect

    data class OpenChapter(
        val chapterId: Int,
        val seriesId: Int,
        val volumeId: Int,
        val libraryId: Int,
        val startPosition: ChapterStartPosition = ChapterStartPosition.RESUME,
        val showTransitionBanner: Boolean = false,
    ) : ReaderEffect
}
