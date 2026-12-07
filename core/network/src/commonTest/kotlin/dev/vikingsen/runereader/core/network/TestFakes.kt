package dev.vikingsen.runereader.core.network

import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.core.preferences.SecureTokens
import dev.vikingsen.runereader.core.preferences.TokenStorage
import kotlin.io.encoding.Base64
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class FakeTokenStorage(
    initialTokens: SecureTokens = SecureTokens(),
) : TokenStorage {
    private val mutex = Mutex()
    private val mutableTokens = MutableStateFlow(initialTokens)

    var clearAuthTokensCount: Int = 0
        private set

    override val tokensFlow: Flow<SecureTokens> = mutableTokens.asStateFlow()

    override suspend fun getTokens(): SecureTokens = mutex.withLock { mutableTokens.value }

    override suspend fun saveTokens(tokens: SecureTokens) {
        mutex.withLock {
            mutableTokens.value = tokens
        }
    }

    override suspend fun clearAuthTokens() {
        mutex.withLock {
            clearAuthTokensCount++
            mutableTokens.value = mutableTokens.value.copy(
                accessToken = null,
                refreshToken = null,
            )
        }
    }

    override suspend fun clearAll() {
        mutex.withLock {
            mutableTokens.value = SecureTokens()
        }
    }
}

class FakePreferencesManager(
    initialPreferences: AppPreferences = AppPreferences(),
) : PreferencesManager {
    private val mutablePrefs = MutableStateFlow(initialPreferences)

    override val preferencesFlow: Flow<AppPreferences> = mutablePrefs.asStateFlow()

    override suspend fun getPreferences(): AppPreferences = mutablePrefs.value

    override suspend fun getServerUrl(): String? = mutablePrefs.value.serverUrl

    override suspend fun updatePreferences(transform: (AppPreferences) -> AppPreferences) {
        mutablePrefs.value = transform(mutablePrefs.value)
    }

    override suspend fun setSessionMetadata(serverUrl: String, username: String, isLocalOnly: Boolean) {
        mutablePrefs.value = mutablePrefs.value.copy(
            serverUrl = serverUrl,
            username = username,
            isLocalOnlyMode = isLocalOnly,
        )
    }
}

fun createTestJwt(
    iatEpochSeconds: Long,
    expEpochSeconds: Long,
    subject: String = "test-user",
): String {
    val encoder = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
    val header = encoder.encode("""{"alg":"HS256","typ":"JWT"}""".encodeToByteArray())
    val payload = encoder.encode(
        """{"sub":"$subject","iat":$iatEpochSeconds,"exp":$expEpochSeconds}""".encodeToByteArray(),
    )
    return "$header.$payload.signature"
}
