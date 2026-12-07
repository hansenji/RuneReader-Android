package dev.vikingsen.runereader.core.model

data class AppPreferences(
    val serverUrl: String? = null,
    val username: String? = null,
    val isLocalOnlyMode: Boolean = false,
    val selectedLibraryId: Int? = null,
    val defaultReaderMode: ReaderMode = ReaderMode.LTR,
    val defaultFitMode: FitMode = FitMode.SCREEN,
    val defaultDoublePageMode: DoublePageMode = DoublePageMode.AUTO,
    val coverOffsetEnabled: Boolean = true,
    val volumeKeysEnabled: Boolean = false,
    val readerBackground: ReaderBackground = ReaderBackground.PURE_BLACK,
    val readerScreenTimeout: ReaderScreenTimeout = ReaderScreenTimeout.SYSTEM_DEFAULT,
    val showPageCounterWhenHudHidden: Boolean = true,
    val prefetchScope: PrefetchScope = PrefetchScope.NEXT_CHAPTER,
    val prefetchWifiOnly: Boolean = true,
    val prefetchCacheLimitMb: Int = 512,
    val downloadsWifiOnly: Boolean = false,
    val downloadNotificationPromptShown: Boolean = false,
)
