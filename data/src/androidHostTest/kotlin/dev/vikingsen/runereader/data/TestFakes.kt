package dev.vikingsen.runereader.data

import android.graphics.Bitmap
import android.graphics.Color
import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID
import dev.vikingsen.runereader.core.model.ServerProfile
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.core.preferences.SecureTokens
import dev.vikingsen.runereader.core.preferences.TokenStorage
import dev.vikingsen.runereader.domain.network.NetworkMonitor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal class FakePreferencesManager(
    initial: AppPreferences = AppPreferences(),
) : PreferencesManager {
    private val state = MutableStateFlow(initial)
    override val preferencesFlow: Flow<AppPreferences> = state.asStateFlow()

    override suspend fun getPreferences(): AppPreferences = state.value

    override suspend fun getServerUrl(serverId: String): String? =
        state.value.serverProfiles.firstOrNull { it.id == serverId }?.serverUrl
            ?: if (serverId == DEFAULT_LEGACY_SERVER_ID) state.value.serverUrl else null

    override suspend fun getServerProfile(serverId: String): ServerProfile? =
        state.value.serverProfiles.firstOrNull { it.id == serverId }

    override suspend fun getServerUrl(): String? = state.value.activeServerProfile?.serverUrl ?: state.value.serverUrl

    override suspend fun updatePreferences(transform: (AppPreferences) -> AppPreferences) {
        state.value = transform(state.value)
    }

    override suspend fun setSessionMetadata(
        serverUrl: String,
        username: String,
        isLocalOnly: Boolean,
    ) {
        state.value = state.value.copy(
            serverUrl = serverUrl,
            username = username,
            isLocalOnlyMode = isLocalOnly,
        )
    }
}

internal class FakeTokenStorage(
    initial: SecureTokens = SecureTokens(),
    initialByServer: Map<String, SecureTokens>? = null,
) : TokenStorage {
    private val state = MutableStateFlow(
        initialByServer ?: if (initial.accessToken != null || initial.refreshToken != null || initial.apiKey != null) {
            mapOf(DEFAULT_LEGACY_SERVER_ID to initial)
        } else {
            emptyMap()
        },
    )
    override val tokensByServerFlow: Flow<Map<String, SecureTokens>> = state.asStateFlow()

    override suspend fun getAllTokens(): Map<String, SecureTokens> = state.value

    override suspend fun getTokens(serverId: String): SecureTokens =
        state.value[serverId] ?: SecureTokens()

    override suspend fun saveTokens(serverId: String, tokens: SecureTokens) {
        state.value = state.value + (serverId to tokens)
    }

    override suspend fun clearAuthTokens(serverId: String) {
        val existing = state.value[serverId] ?: SecureTokens()
        state.value = state.value + (
            serverId to existing.copy(accessToken = null, refreshToken = null)
        )
    }

    override suspend fun removeServerTokens(serverId: String) {
        state.value = state.value - serverId
    }

    override suspend fun clearAll() {
        state.value = emptyMap()
    }
}

internal class FakeNetworkMonitor(
    initialOnline: Boolean = true,
    var unmetered: Boolean = true,
) : NetworkMonitor {
    val mutableOnline = MutableStateFlow(initialOnline)
    override val isOnline: StateFlow<Boolean> = mutableOnline.asStateFlow()
    override val isUnmetered: Boolean
        get() = unmetered
}

internal fun createPngBytes(width: Int, height: Int, color: Int = Color.BLUE): ByteArray {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    bitmap.eraseColor(color)
    return ByteArrayOutputStream().use { baos ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
        bitmap.recycle()
        baos.toByteArray()
    }
}

internal fun createTestCbz(
    destFile: File,
    pages: List<Pair<String, ByteArray>>,
): File {
    destFile.parentFile?.mkdirs()
    ZipOutputStream(destFile.outputStream()).use { zos ->
        for ((name, bytes) in pages) {
            zos.putNextEntry(ZipEntry(name))
            zos.write(bytes)
            zos.closeEntry()
        }
    }
    return destFile
}
