package dev.vikingsen.runereader.data

import android.graphics.Bitmap
import android.graphics.Color
import dev.vikingsen.runereader.core.model.AppPreferences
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

    override suspend fun getServerUrl(): String? = state.value.serverUrl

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
) : TokenStorage {
    private val state = MutableStateFlow(initial)
    override val tokensFlow: Flow<SecureTokens> = state.asStateFlow()

    override suspend fun getTokens(): SecureTokens = state.value

    override suspend fun saveTokens(tokens: SecureTokens) {
        state.value = tokens
    }

    override suspend fun clearAuthTokens() {
        state.value = state.value.copy(accessToken = null, refreshToken = null)
    }

    override suspend fun clearAll() {
        state.value = SecureTokens()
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
