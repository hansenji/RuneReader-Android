package dev.vikingsen.runereader.core.preferences

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TinkTokenStorageTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        File(context.filesDir, "secure_tokens.pb").delete()
        context.getSharedPreferences("runereader_tink_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun `initial tokens are empty`() = runTest {
        val storage = TinkTokenStorage(context)

        assertEquals(SecureTokens(), storage.getTokens("server-a"))
        assertEquals(emptyMap<String, SecureTokens>(), storage.getAllTokens())
    }

    @Test
    fun `saveTokens persists encrypted per-server payloads and emits via tokensByServerFlow`() = runTest {
        val storage = TinkTokenStorage(context)
        val tokensA = SecureTokens(
            accessToken = "synthetic-access-jwt-a",
            refreshToken = "synthetic-refresh-jwt-a",
            apiKey = "synthetic-api-key-a",
        )
        val tokensB = SecureTokens(
            accessToken = "synthetic-access-jwt-b",
            refreshToken = "synthetic-refresh-jwt-b",
            apiKey = "synthetic-api-key-b",
        )

        storage.saveTokens("server-a", tokensA)
        storage.saveTokens("server-b", tokensB)

        assertEquals(mapOf("server-a" to tokensA, "server-b" to tokensB), storage.tokensByServerFlow.first())
        assertEquals(tokensA, storage.getTokens("server-a"))
        assertEquals(tokensB, storage.getTokens("server-b"))

        val storedBytes = File(context.filesDir, "secure_tokens.pb").readBytes()
        val rawString = storedBytes.decodeToString()
        assertFalse(rawString.contains("synthetic-access-jwt-a"))
        assertFalse(rawString.contains("synthetic-refresh-jwt-b"))
        assertFalse(rawString.contains("synthetic-api-key-a"))
    }

    @Test
    fun `clearAuthTokens removes access and refresh tokens for one server while preserving apiKey and other servers`() = runTest {
        val storage = TinkTokenStorage(context)
        storage.saveTokens(
            "server-a",
            SecureTokens(
                accessToken = "synthetic-access-jwt-a",
                refreshToken = "synthetic-refresh-jwt-a",
                apiKey = "synthetic-api-key-a",
            ),
        )
        val tokensB = SecureTokens(accessToken = "jwt-b", refreshToken = "refresh-b", apiKey = "key-b")
        storage.saveTokens("server-b", tokensB)

        storage.clearAuthTokens("server-a")

        val remainingA = storage.getTokens("server-a")
        assertNull(remainingA.accessToken)
        assertNull(remainingA.refreshToken)
        assertEquals("synthetic-api-key-a", remainingA.apiKey)
        assertEquals(tokensB, storage.getTokens("server-b"))
    }

    @Test
    fun `removeServerTokens removes only the target server`() = runTest {
        val storage = TinkTokenStorage(context)
        val tokensB = SecureTokens(accessToken = "jwt-b", refreshToken = "refresh-b", apiKey = "key-b")
        storage.saveTokens("server-a", SecureTokens(accessToken = "jwt-a", apiKey = "key-a"))
        storage.saveTokens("server-b", tokensB)

        storage.removeServerTokens("server-a")

        assertEquals(SecureTokens(), storage.getTokens("server-a"))
        assertEquals(tokensB, storage.getTokens("server-b"))
    }

    @Test
    fun `clearAll removes all tokens across all servers`() = runTest {
        val storage = TinkTokenStorage(context)
        storage.saveTokens(
            "server-a",
            SecureTokens(
                accessToken = "synthetic-access-jwt",
                refreshToken = "synthetic-refresh-jwt",
                apiKey = "synthetic-api-key",
            ),
        )

        storage.clearAll()

        assertEquals(emptyMap<String, SecureTokens>(), storage.getAllTokens())
    }

    @Test
    fun `corrupted encrypted token file recovers to empty tokens`() = runTest {
        File(context.filesDir, "secure_tokens.pb").writeBytes(byteArrayOf(1, 2, 3, 4, 5))
        val storage = TinkTokenStorage(context)

        assertEquals(SecureTokens(), storage.getTokens("server-a"))
    }

    @Test
    fun `corrupted Tink keyset in SharedPreferences resets cleanly and allows new tokens`() = runTest {
        context.getSharedPreferences("runereader_tink_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("runereader_tink_keyset", "not-valid-hex-or-protobuf-keyset")
            .commit()
        File(context.filesDir, "secure_tokens.pb").writeBytes(byteArrayOf(9, 8, 7))

        val storage = TinkTokenStorage(context)

        assertEquals(SecureTokens(), storage.getTokens("server-a"))
        val fresh = SecureTokens(accessToken = "fresh-jwt", refreshToken = "fresh-refresh", apiKey = "fresh-key")
        storage.saveTokens("server-a", fresh)
        assertEquals(fresh, storage.getTokens("server-a"))
    }
}
