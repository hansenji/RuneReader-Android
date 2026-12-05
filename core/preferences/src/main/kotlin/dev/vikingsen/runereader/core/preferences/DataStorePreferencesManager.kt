package dev.vikingsen.runereader.core.preferences

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.FitMode
import dev.vikingsen.runereader.core.model.PrefetchScope
import dev.vikingsen.runereader.core.model.ReaderBackground
import dev.vikingsen.runereader.core.model.ReaderMode
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

class DataStorePreferencesManager(context: Context) : PreferencesManager {

    private val appContext = context.applicationContext ?: context

    private val dataStore: DataStore<AppPreferencesDto> = DataStoreFactory.create(
        serializer = AppPreferencesSerializer,
        corruptionHandler = ReplaceFileCorruptionHandler { AppPreferencesDto() },
        produceFile = { File(appContext.filesDir, PREFS_FILE_NAME) },
    )

    override val preferencesFlow: Flow<AppPreferences> =
        dataStore.data.map { it.toModel() }

    override suspend fun getPreferences(): AppPreferences = preferencesFlow.first()

    override suspend fun getServerUrl(): String? = getPreferences().serverUrl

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
    internal data class AppPreferencesDto(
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
        val showPageCounterWhenHudHidden: Boolean = true,
        val prefetchScope: PrefetchScope = PrefetchScope.ACTIVE_CHAPTER,
        val prefetchWifiOnly: Boolean = true,
        val prefetchCacheLimitMb: Int = 512,
    ) {
        fun toModel(): AppPreferences = AppPreferences(
            serverUrl = serverUrl,
            username = username,
            isLocalOnlyMode = isLocalOnlyMode,
            selectedLibraryId = selectedLibraryId,
            defaultReaderMode = defaultReaderMode,
            defaultFitMode = defaultFitMode,
            defaultDoublePageMode = defaultDoublePageMode,
            coverOffsetEnabled = coverOffsetEnabled,
            volumeKeysEnabled = volumeKeysEnabled,
            readerBackground = readerBackground,
            showPageCounterWhenHudHidden = showPageCounterWhenHudHidden,
            prefetchScope = prefetchScope,
            prefetchWifiOnly = prefetchWifiOnly,
            prefetchCacheLimitMb = prefetchCacheLimitMb,
        )
    }

    private object AppPreferencesSerializer : Serializer<AppPreferencesDto> {
        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        override val defaultValue: AppPreferencesDto = AppPreferencesDto()

        override suspend fun readFrom(input: InputStream): AppPreferencesDto {
            val content = input.readBytes().decodeToString()
            if (content.isBlank()) return defaultValue
            return try {
                json.decodeFromString(AppPreferencesDto.serializer(), content)
            } catch (e: SerializationException) {
                throw CorruptionException("Cannot read app preferences.", e)
            }
        }

        override suspend fun writeTo(t: AppPreferencesDto, output: OutputStream) {
            val encoded = json.encodeToString(AppPreferencesDto.serializer(), t)
            output.write(encoded.encodeToByteArray())
        }
    }

    private companion object {
        const val PREFS_FILE_NAME = "app_preferences.json"

        fun AppPreferences.toDto(): AppPreferencesDto = AppPreferencesDto(
            serverUrl = serverUrl,
            username = username,
            isLocalOnlyMode = isLocalOnlyMode,
            selectedLibraryId = selectedLibraryId,
            defaultReaderMode = defaultReaderMode,
            defaultFitMode = defaultFitMode,
            defaultDoublePageMode = defaultDoublePageMode,
            coverOffsetEnabled = coverOffsetEnabled,
            volumeKeysEnabled = volumeKeysEnabled,
            readerBackground = readerBackground,
            showPageCounterWhenHudHidden = showPageCounterWhenHudHidden,
            prefetchScope = prefetchScope,
            prefetchWifiOnly = prefetchWifiOnly,
            prefetchCacheLimitMb = prefetchCacheLimitMb,
        )
    }
}
