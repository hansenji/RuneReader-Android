package dev.vikingsen.runereader.feature.reader.impl

import androidx.compose.runtime.Immutable
import dev.vikingsen.runereader.core.epub.EpubBlock
import dev.vikingsen.runereader.core.epub.EpubBook
import dev.vikingsen.runereader.core.epub.EpubChapterContent
import dev.vikingsen.runereader.core.epub.EpubLocator
import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.DictionaryLookupResult
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.FitMode
import dev.vikingsen.runereader.core.model.GuidedViewMode
import dev.vikingsen.runereader.core.model.PageSource
import dev.vikingsen.runereader.core.model.ReaderBackground
import dev.vikingsen.runereader.core.model.ReaderChapterInfo
import dev.vikingsen.runereader.core.model.ReaderColorFilter
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.model.ReaderScreenTimeout
import dev.vikingsen.runereader.core.model.ReaderSpread
import dev.vikingsen.runereader.core.model.TapZoneLayout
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
    val autoCropMargins: Boolean = false,
    val customBrightnessEnabled: Boolean = false,
    val customBrightness: Float = 0.5f,
    val colorFilter: ReaderColorFilter = ReaderColorFilter.NONE,
    val contrast: Float = 1.0f,
    val tapZoneLayout: TapZoneLayout = TapZoneLayout.DEFAULT,
    val invertTapZones: Boolean = false,
    val guidedViewMode: GuidedViewMode = GuidedViewMode.OFF,
    val guidedSpotlight: Boolean = true,
) {
    /** Guided panel view only applies to the paged (LTR/RTL) comic reader. */
    val isGuidedViewActive: Boolean
        get() = guidedViewMode == GuidedViewMode.PANEL && readerMode != ReaderMode.VERTICAL
}

@Immutable
internal data class EpubFootnoteState(
    val id: String,
    val blocks: List<EpubBlock>,
)

@Immutable
internal data class EpubDictionaryLookupState(
    val queryWord: String,
    val isLoadingOffline: Boolean = false,
    val offlineResults: List<DictionaryLookupResult> = emptyList(),
    val selectedResultIndex: Int = 0,
    val hasInstalledDictionaries: Boolean = true,
    val isLoadingOnline: Boolean = false,
    val onlineResult: DictionaryLookupResult? = null,
    val onlineNotFound: Boolean = false,
    val onlineError: String? = null,
) {
    val activeResult: DictionaryLookupResult?
        get() = offlineResults.getOrNull(selectedResultIndex) ?: onlineResult
}

@Immutable
internal data class KosyncSyncPrompt(
    val remotePercentage: Double,
    val remoteDevice: String,
    val targetIndex: Int,
    val isEpub: Boolean,
)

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
        val kosyncPrompt: KosyncSyncPrompt? = null,
    ) : ReaderUiState {
        val totalPages: Int
            get() = chapterInfo.pageCount

        val currentSpread: ReaderSpread?
            get() = spreads.getOrNull(currentSpreadIndex)
    }

    data class EpubReading(
        val chapterInfo: ReaderChapterInfo,
        val book: EpubBook,
        val currentSpineIndex: Int,
        val chapterContent: EpubChapterContent?,
        val isLoadingChapter: Boolean,
        val locator: EpubLocator,
        val preferences: AppPreferences,
        val isHudVisible: Boolean,
        val isTocSheetVisible: Boolean,
        val isSettingsSheetVisible: Boolean,
        val activeLightboxImage: EpubBlock.ImageBlock?,
        val activeFootnote: EpubFootnoteState?,
        val activeDictionaryLookup: EpubDictionaryLookupState? = null,
        val chapterTransitionBanner: String?,
        val errorMessage: String?,
        val startAtEnd: Boolean = false,
        val navigationEventId: Long = 0L,
        val screenTimeout: ReaderScreenTimeout = preferences.readerScreenTimeout,
        val volumeKeysEnabled: Boolean = preferences.volumeKeysEnabled,
        val kosyncPrompt: KosyncSyncPrompt? = null,
    ) : ReaderUiState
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
        val serverId: String = dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID,
    ) : ReaderEffect
}
