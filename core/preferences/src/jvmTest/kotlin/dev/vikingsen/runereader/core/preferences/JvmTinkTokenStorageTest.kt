package dev.vikingsen.runereader.core.preferences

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
    fun savesEncryptsAndClearsTokens() = runTest {
        val dir = tempFolder.newFolder("prefs")
        val storage = JvmTinkTokenStorage(configDir = dir.toOkioPath())

        val tokens = SecureTokens(
            accessToken = "jwt-access-secret",
            refreshToken = "jwt-refresh-secret",
            apiKey = "kavita-api-key",
        )
        storage.saveTokens(tokens)
        assertEquals(tokens, storage.getTokens())

        // Verify plaintext token is not stored directly on disk
        val rawTokens = File(dir, JvmTinkTokenStorage.TOKENS_FILE_NAME).readBytes().decodeToString()
        assertFalse(rawTokens.contains("jwt-access-secret"))

        storage.clearAuthTokens()
        val afterPartialClear = storage.getTokens()
        assertNull(afterPartialClear.accessToken)
        assertNull(afterPartialClear.refreshToken)
        assertEquals("kavita-api-key", afterPartialClear.apiKey)

        storage.clearAll()
        assertEquals(SecureTokens(), storage.getTokens())
    }

    @Test
    fun recoversFromCorruptedKeyset() = runTest {
        val dir = tempFolder.newFolder("corrupt-prefs")
        File(dir, JvmTinkTokenStorage.KEYSET_FILE_NAME).writeText("{not-valid-keyset")
        File(dir, JvmTinkTokenStorage.TOKENS_FILE_NAME).writeBytes(byteArrayOf(1, 2, 3, 4))

        val storage = JvmTinkTokenStorage(configDir = dir.toOkioPath())
        assertEquals(SecureTokens(), storage.getTokens())

        val tokens = SecureTokens(accessToken = "fresh-token")
        storage.saveTokens(tokens)
        assertEquals(tokens, storage.getTokens())
    }
}
