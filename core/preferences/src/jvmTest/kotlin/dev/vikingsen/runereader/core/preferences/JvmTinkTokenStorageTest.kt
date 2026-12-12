package dev.vikingsen.runereader.core.preferences

import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID
import java.io.File
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class JvmTinkTokenStorageTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun savesEncryptsAndClearsPerServerTokens() = runTest {
        val dir = tempFolder.newFolder("prefs")
        val storage = JvmTinkTokenStorage(configDir = dir.toOkioPath())

        val tokensA = SecureTokens(
            accessToken = "jwt-access-secret-a",
            refreshToken = "jwt-refresh-secret-a",
            apiKey = "kavita-api-key-a",
        )
        val tokensB = SecureTokens(
            accessToken = "jwt-access-secret-b",
            refreshToken = "jwt-refresh-secret-b",
            apiKey = "kavita-api-key-b",
        )
        storage.saveTokens("server-a", tokensA)
        storage.saveTokens("server-b", tokensB)
        assertEquals(tokensA, storage.getTokens("server-a"))
        assertEquals(tokensB, storage.getTokens("server-b"))

        // Verify plaintext token is not stored directly on disk
        val rawTokens = File(dir, JvmTinkTokenStorage.TOKENS_FILE_NAME).readBytes().decodeToString()
        assertFalse(rawTokens.contains("jwt-access-secret-a"))

        storage.clearAuthTokens("server-a")
        val afterPartialClear = storage.getTokens("server-a")
        assertNull(afterPartialClear.accessToken)
        assertNull(afterPartialClear.refreshToken)
        assertEquals("kavita-api-key-a", afterPartialClear.apiKey)
        assertEquals(tokensB, storage.getTokens("server-b"))

        storage.removeServerTokens("server-a")
        assertEquals(SecureTokens(), storage.getTokens("server-a"))
        assertEquals(tokensB, storage.getTokens("server-b"))

        storage.clearAll()
        assertEquals(emptyMap<String, SecureTokens>(), storage.getAllTokens())
    }

    @Test
    fun legacySecureTokenStoreNormalizesIntoDefaultServerId() {
        val legacy = SecureTokenStore(
            accessToken = "legacy-jwt",
            refreshToken = "legacy-refresh",
            apiKey = "legacy-key",
        )
        assertEquals(
            mapOf(
                DEFAULT_LEGACY_SERVER_ID to SecureTokens(
                    accessToken = "legacy-jwt",
                    refreshToken = "legacy-refresh",
                    apiKey = "legacy-key",
                ),
            ),
            legacy.normalized(),
        )
    }

    @Test
    fun recoversFromCorruptedKeyset() = runTest {
        val dir = tempFolder.newFolder("corrupt-prefs")
        File(dir, JvmTinkTokenStorage.KEYSET_FILE_NAME).writeText("{not-valid-keyset")
        File(dir, JvmTinkTokenStorage.TOKENS_FILE_NAME).writeBytes(byteArrayOf(1, 2, 3, 4))

        val storage = JvmTinkTokenStorage(configDir = dir.toOkioPath())
        assertEquals(SecureTokens(), storage.getTokens("server-a"))

        val tokens = SecureTokens(accessToken = "fresh-token")
        storage.saveTokens("server-a", tokens)
        assertEquals(tokens, storage.getTokens("server-a"))
    }
}
