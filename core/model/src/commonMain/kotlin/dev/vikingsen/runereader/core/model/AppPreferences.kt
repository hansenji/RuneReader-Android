package dev.vikingsen.runereader.core.model

data class AppPreferences(
    val serverProfiles: List<ServerProfile> = emptyList(),
    val activeServerId: String? = null,
    val homeServerFilterId: String? = null,
    val opdsCatalogs: List<OpdsCatalogProfile> = emptyList(),
    val activeOpdsCatalogId: String? = null,
    val kosyncConfig: KosyncConfig = KosyncConfig(),
    val serverUrl: String? = null,
    val username: String? = null,
    val isLocalOnlyMode: Boolean = false,
    val selectedLibraryId: Int? = null,
    val defaultReaderMode: ReaderMode = ReaderMode.LTR,
    val defaultFitMode: FitMode = FitMode.SCREEN,
    val defaultDoublePageMode: DoublePageMode = DoublePageMode.AUTO,
    val defaultGuidedViewMode: GuidedViewMode = GuidedViewMode.OFF,
    val guidedSpotlight: Boolean = true,
    val coverOffsetEnabled: Boolean = true,
    val volumeKeysEnabled: Boolean = false,
    val readerBackground: ReaderBackground = ReaderBackground.PURE_BLACK,
    val readerScreenTimeout: ReaderScreenTimeout = ReaderScreenTimeout.SYSTEM_DEFAULT,
    val showPageCounterWhenHudHidden: Boolean = true,
    val autoCropMargins: Boolean = false,
    val customBrightnessEnabled: Boolean = false,
    val customBrightness: Float = 0.5f,
    val readerColorFilter: ReaderColorFilter = ReaderColorFilter.NONE,
    val readerContrast: Float = 1.0f,
    val tapZoneLayout: TapZoneLayout = TapZoneLayout.DEFAULT,
    val invertTapZones: Boolean = false,
    val prefetchScope: PrefetchScope = PrefetchScope.NEXT_CHAPTER,
    val prefetchWifiOnly: Boolean = true,
    val prefetchCacheLimitMb: Int = 512,
    val downloadsWifiOnly: Boolean = false,
    val downloadNotificationPromptShown: Boolean = false,
    val epubFontFamily: EpubFontFamily = EpubFontFamily.SERIF,
    val epubFontSizeSp: Int = 18,
    val epubLineHeightMultiplier: Float = 1.5f,
    val epubHorizontalMarginDp: Int = 20,
    val epubTextAlign: EpubTextAlign = EpubTextAlign.START,
    val epubTheme: EpubTheme = EpubTheme.DARK,
    val epubLayoutMode: EpubLayoutMode = EpubLayoutMode.PAGINATED,
    val epubSpreadMode: DoublePageMode = DoublePageMode.AUTO,
    val dictionaryOnlineFallbackEnabled: Boolean = false,
    val dictionaryPreferredLanguage: String? = null,
) {
    val activeServerProfile: ServerProfile?
        get() = serverProfiles.firstOrNull { it.id == activeServerId } ?: serverProfiles.firstOrNull()

    val activeOpdsCatalog: OpdsCatalogProfile?
        get() = opdsCatalogs.firstOrNull { it.id == activeOpdsCatalogId } ?: opdsCatalogs.firstOrNull()
}
