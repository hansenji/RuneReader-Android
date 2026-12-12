package dev.vikingsen.runereader.core.network

import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID
import dev.vikingsen.runereader.core.model.ServerProfile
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
    initialTokensByServer: Map<String, SecureTokens> = emptyMap(),
) : TokenStorage {
    constructor(initialTokens: SecureTokens) : this(
        if (initialTokens == SecureTokens()) emptyMap() else mapOf(DEFAULT_LEGACY_SERVER_ID to initialTokens),
    )

    private val mutex = Mutex()
    private val mutableTokens = MutableStateFlow(initialTokensByServer)
    private val opdsPasswords = mutableMapOf<String, String>()

    var clearAuthTokensCount: Int = 0
        private set

    override val tokensByServerFlow: Flow<Map<String, SecureTokens>> = mutableTokens.asStateFlow()

    override suspend fun getAllTokens(): Map<String, SecureTokens> = mutex.withLock { mutableTokens.value }

    override suspend fun getTokens(serverId: String): SecureTokens =
        mutex.withLock { mutableTokens.value[serverId] ?: SecureTokens() }

    override suspend fun saveTokens(serverId: String, tokens: SecureTokens) {
        mutex.withLock {
            mutableTokens.value = mutableTokens.value + (serverId to tokens)
        }
    }

    override suspend fun clearAuthTokens(serverId: String) {
        mutex.withLock {
            clearAuthTokensCount++
            val current = mutableTokens.value[serverId] ?: SecureTokens()
            mutableTokens.value = mutableTokens.value + (
                serverId to current.copy(accessToken = null, refreshToken = null)
                )
        }
    }

    override suspend fun removeServerTokens(serverId: String) {
        mutex.withLock {
            mutableTokens.value = mutableTokens.value - serverId
        }
    }

    override suspend fun clearAll() {
        mutex.withLock {
            mutableTokens.value = emptyMap()
        }
    }

    override suspend fun getOpdsPassword(catalogId: String): String? = mutex.withLock {
        opdsPasswords[catalogId]
    }

    override suspend fun saveOpdsPassword(catalogId: String, password: String) {
        mutex.withLock {
            opdsPasswords[catalogId] = password
        }
    }

    override suspend fun removeOpdsPassword(catalogId: String) {
        mutex.withLock {
            opdsPasswords.remove(catalogId)
        }
    }
}

class FakePreferencesManager(
    initialPreferences: AppPreferences = AppPreferences(),
) : PreferencesManager {
    private val mutablePrefs = MutableStateFlow(normalizePrefs(initialPreferences))

    override val preferencesFlow: Flow<AppPreferences> = mutablePrefs.asStateFlow()

    override suspend fun getPreferences(): AppPreferences = mutablePrefs.value

    override suspend fun getServerUrl(): String? =
        mutablePrefs.value.activeServerProfile?.serverUrl ?: mutablePrefs.value.serverUrl

    override suspend fun getServerUrl(serverId: String): String? =
        getServerProfile(serverId)?.serverUrl

    override suspend fun getServerProfile(serverId: String): ServerProfile? =
        mutablePrefs.value.serverProfiles.firstOrNull { it.id == serverId }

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

    companion object {
        private fun normalizePrefs(prefs: AppPreferences): AppPreferences {
            if (prefs.serverProfiles.isEmpty() && !prefs.serverUrl.isNullOrBlank()) {
                val profile = ServerProfile(
                    id = DEFAULT_LEGACY_SERVER_ID,
                    name = "Test Server",
                    serverUrl = prefs.serverUrl!!,
                    username = prefs.username ?: "tester",
                )
                return prefs.copy(
                    serverProfiles = listOf(profile),
                    activeServerId = DEFAULT_LEGACY_SERVER_ID,
                )
            }
            return prefs
        }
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
