package dev.vikingsen.runereader.core.preferences

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.core.okio.OkioSerializer
import androidx.datastore.core.okio.OkioStorage
import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.EpubFontFamily
import dev.vikingsen.runereader.core.model.EpubLayoutMode
import dev.vikingsen.runereader.core.model.EpubTextAlign
import dev.vikingsen.runereader.core.model.EpubTheme
import dev.vikingsen.runereader.core.model.FitMode
import dev.vikingsen.runereader.core.model.GuidedViewMode
import dev.vikingsen.runereader.core.model.KosyncConfig
import dev.vikingsen.runereader.core.model.KosyncDocumentMatchMode
import dev.vikingsen.runereader.core.model.KosyncServerType
import dev.vikingsen.runereader.core.model.OpdsCatalogProfile
import dev.vikingsen.runereader.core.model.OpdsServerType
import dev.vikingsen.runereader.core.model.PrefetchScope
import dev.vikingsen.runereader.core.model.ReaderBackground
import dev.vikingsen.runereader.core.model.ReaderColorFilter
import dev.vikingsen.runereader.core.model.ReaderMode
import dev.vikingsen.runereader.core.model.ReaderScreenTimeout
import dev.vikingsen.runereader.core.model.ServerProfile
import dev.vikingsen.runereader.core.model.TapZoneLayout
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okio.BufferedSink
import okio.BufferedSource
import okio.FileSystem
import okio.Path

class DataStorePreferencesManager(
    producePath: () -> Path,
    fileSystem: FileSystem = FileSystem.SYSTEM,
) : PreferencesManager {

    private val dataStore: DataStore<AppPreferencesDto> = DataStoreFactory.create(
        storage = OkioStorage(
            fileSystem = fileSystem,
            serializer = AppPreferencesSerializer,
            producePath = producePath,
        ),
        corruptionHandler = ReplaceFileCorruptionHandler { AppPreferencesDto() },
    )

    override val preferencesFlow: Flow<AppPreferences> =
        dataStore.data.map { it.toModel() }

    override suspend fun getPreferences(): AppPreferences = preferencesFlow.first()

    override suspend fun getServerUrl(): String? {
        val prefs = getPreferences()
        return prefs.activeServerProfile?.serverUrl ?: prefs.serverUrl
    }

    override suspend fun getServerUrl(serverId: String): String? =
        getServerProfile(serverId)?.serverUrl

    override suspend fun getServerProfile(serverId: String): ServerProfile? =
        getPreferences().serverProfiles.firstOrNull { it.id == serverId }

    override suspend fun updatePreferences(transform: (AppPreferences) -> AppPreferences) {
        dataStore.updateData { current ->
            transform(current.toModel()).toDto()
        }
    }

    override suspend fun setSessionMetadata(
        serverUrl: String,
        username: String,
        isLocalOnly: Boolean,
    ) {
        updatePreferences { current ->
            current.copy(
                serverUrl = serverUrl,
                username = username,
                isLocalOnlyMode = isLocalOnly,
            )
        }
    }

    @Serializable
    internal data class ServerProfileDto(
        val id: String,
        val name: String,
        val serverUrl: String,
        val username: String,
        val selectedLibraryId: Int? = null,
        val createdAtEpochMs: Long = 0L,
        val kosyncEnabled: Boolean = false,
    ) {
        fun toModel(): ServerProfile = ServerProfile(
            id = id,
            name = name,
            serverUrl = serverUrl,
            username = username,
            selectedLibraryId = selectedLibraryId,
            createdAtEpochMs = createdAtEpochMs,
            kosyncEnabled = kosyncEnabled,
        )
    }

    @Serializable
    internal data class OpdsCatalogProfileDto(
        val id: String,
        val name: String,
        val catalogUrl: String,
        val username: String? = null,
        val createdAtEpochMs: Long = 0L,
        val serverType: OpdsServerType = OpdsServerType.GENERIC,
        val kosyncEnabled: Boolean = false,
        val kosyncUrlOverride: String? = null,
    ) {
        fun toModel(): OpdsCatalogProfile = OpdsCatalogProfile(
            id = id,
            name = name,
            catalogUrl = catalogUrl,
            username = username,
            createdAtEpochMs = createdAtEpochMs,
            serverType = serverType,
            kosyncEnabled = kosyncEnabled,
            kosyncUrlOverride = kosyncUrlOverride,
        )
    }

    @Serializable
    internal data class KosyncConfigDto(
        val enabled: Boolean = false,
        val serverType: KosyncServerType = KosyncServerType.STANDARD,
        val serverUrl: String = "",
        val username: String = "",
        val deviceName: String = "Rune Reader",
        val deviceId: String = "",
        val matchMode: KosyncDocumentMatchMode = KosyncDocumentMatchMode.PARTIAL_MD5,
    ) {
        fun toModel(): KosyncConfig = KosyncConfig(
            enabled = enabled,
            serverType = serverType,
            serverUrl = serverUrl,
            username = username,
            deviceName = deviceName,
            deviceId = deviceId,
            matchMode = matchMode,
        )
    }

    @Serializable
    internal data class AppPreferencesDto(
        val serverProfiles: List<ServerProfileDto> = emptyList(),
        val activeServerId: String? = null,
        val homeServerFilterId: String? = null,
        val opdsCatalogs: List<OpdsCatalogProfileDto> = emptyList(),
        val activeOpdsCatalogId: String? = null,
        val kosyncConfig: KosyncConfigDto = KosyncConfigDto(),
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
        fun toModel(): AppPreferences = AppPreferences(
            serverProfiles = serverProfiles.map { it.toModel() },
            activeServerId = activeServerId,
            homeServerFilterId = homeServerFilterId,
            opdsCatalogs = opdsCatalogs.map { it.toModel() },
            activeOpdsCatalogId = activeOpdsCatalogId,
            kosyncConfig = kosyncConfig.toModel(),
            serverUrl = serverUrl,
            username = username,
            isLocalOnlyMode = isLocalOnlyMode,
            selectedLibraryId = selectedLibraryId,
            defaultReaderMode = defaultReaderMode,
            defaultFitMode = defaultFitMode,
            defaultDoublePageMode = defaultDoublePageMode,
            defaultGuidedViewMode = defaultGuidedViewMode,
            guidedSpotlight = guidedSpotlight,
            coverOffsetEnabled = coverOffsetEnabled,
            volumeKeysEnabled = volumeKeysEnabled,
            readerBackground = readerBackground,
            readerScreenTimeout = readerScreenTimeout,
            showPageCounterWhenHudHidden = showPageCounterWhenHudHidden,
            autoCropMargins = autoCropMargins,
            customBrightnessEnabled = customBrightnessEnabled,
            customBrightness = customBrightness,
            readerColorFilter = readerColorFilter,
            readerContrast = readerContrast,
            tapZoneLayout = tapZoneLayout,
            invertTapZones = invertTapZones,
            prefetchScope = prefetchScope,
            prefetchWifiOnly = prefetchWifiOnly,
            prefetchCacheLimitMb = prefetchCacheLimitMb,
            downloadsWifiOnly = downloadsWifiOnly,
            downloadNotificationPromptShown = downloadNotificationPromptShown,
            epubFontFamily = epubFontFamily,
            epubFontSizeSp = epubFontSizeSp,
            epubLineHeightMultiplier = epubLineHeightMultiplier,
            epubHorizontalMarginDp = epubHorizontalMarginDp,
            epubTextAlign = epubTextAlign,
            epubTheme = epubTheme,
            epubLayoutMode = epubLayoutMode,
            epubSpreadMode = epubSpreadMode,
            dictionaryOnlineFallbackEnabled = dictionaryOnlineFallbackEnabled,
            dictionaryPreferredLanguage = dictionaryPreferredLanguage,
        )
    }

    private object AppPreferencesSerializer : OkioSerializer<AppPreferencesDto> {
        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        override val defaultValue: AppPreferencesDto = AppPreferencesDto()

        override suspend fun readFrom(source: BufferedSource): AppPreferencesDto {
            val content = source.readUtf8()
            if (content.isBlank()) return defaultValue
            return try {
                json.decodeFromString(AppPreferencesDto.serializer(), content)
            } catch (e: SerializationException) {
                throw CorruptionException("Cannot read app preferences.", e)
            }
        }

        override suspend fun writeTo(t: AppPreferencesDto, sink: BufferedSink) {
            val encoded = json.encodeToString(AppPreferencesDto.serializer(), t)
            sink.writeUtf8(encoded)
        }
    }

    companion object {
        const val PREFS_FILE_NAME = "app_preferences.json"

        private fun ServerProfile.toDto(): ServerProfileDto = ServerProfileDto(
            id = id,
            name = name,
            serverUrl = serverUrl,
            username = username,
            selectedLibraryId = selectedLibraryId,
            createdAtEpochMs = createdAtEpochMs,
            kosyncEnabled = kosyncEnabled,
        )

        private fun OpdsCatalogProfile.toDto(): OpdsCatalogProfileDto = OpdsCatalogProfileDto(
            id = id,
            name = name,
            catalogUrl = catalogUrl,
            username = username,
            createdAtEpochMs = createdAtEpochMs,
            serverType = serverType,
            kosyncEnabled = kosyncEnabled,
            kosyncUrlOverride = kosyncUrlOverride,
        )

        private fun KosyncConfig.toDto(): KosyncConfigDto = KosyncConfigDto(
            enabled = enabled,
            serverType = serverType,
            serverUrl = serverUrl,
            username = username,
            deviceName = deviceName,
            deviceId = deviceId,
            matchMode = matchMode,
        )

        private fun AppPreferences.toDto(): AppPreferencesDto = AppPreferencesDto(
            serverProfiles = serverProfiles.map { it.toDto() },
            activeServerId = activeServerId,
            homeServerFilterId = homeServerFilterId,
            opdsCatalogs = opdsCatalogs.map { it.toDto() },
            activeOpdsCatalogId = activeOpdsCatalogId,
            kosyncConfig = kosyncConfig.toDto(),
            serverUrl = serverUrl,
            username = username,
            isLocalOnlyMode = isLocalOnlyMode,
            selectedLibraryId = selectedLibraryId,
            defaultReaderMode = defaultReaderMode,
            defaultFitMode = defaultFitMode,
            defaultDoublePageMode = defaultDoublePageMode,
            defaultGuidedViewMode = defaultGuidedViewMode,
            guidedSpotlight = guidedSpotlight,
            coverOffsetEnabled = coverOffsetEnabled,
            volumeKeysEnabled = volumeKeysEnabled,
            readerBackground = readerBackground,
            readerScreenTimeout = readerScreenTimeout,
            showPageCounterWhenHudHidden = showPageCounterWhenHudHidden,
            autoCropMargins = autoCropMargins,
            customBrightnessEnabled = customBrightnessEnabled,
            customBrightness = customBrightness,
            readerColorFilter = readerColorFilter,
            readerContrast = readerContrast,
            tapZoneLayout = tapZoneLayout,
            invertTapZones = invertTapZones,
            prefetchScope = prefetchScope,
            prefetchWifiOnly = prefetchWifiOnly,
            prefetchCacheLimitMb = prefetchCacheLimitMb,
            downloadsWifiOnly = downloadsWifiOnly,
            downloadNotificationPromptShown = downloadNotificationPromptShown,
            epubFontFamily = epubFontFamily,
            epubFontSizeSp = epubFontSizeSp,
            epubLineHeightMultiplier = epubLineHeightMultiplier,
            epubHorizontalMarginDp = epubHorizontalMarginDp,
            epubTextAlign = epubTextAlign,
            epubTheme = epubTheme,
            epubLayoutMode = epubLayoutMode,
            epubSpreadMode = epubSpreadMode,
            dictionaryOnlineFallbackEnabled = dictionaryOnlineFallbackEnabled,
            dictionaryPreferredLanguage = dictionaryPreferredLanguage,
        )
    }
}
