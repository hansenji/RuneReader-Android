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

        assertEquals(SecureTokens(), storage.getTokens())
    }

    @Test
    fun `saveTokens persists encrypted payload and emits via tokensFlow`() = runTest {
        val storage = TinkTokenStorage(context)
        val tokens = SecureTokens(
            accessToken = "synthetic-access-jwt",
            refreshToken = "synthetic-refresh-jwt",
            apiKey = "synthetic-api-key",
        )

        storage.saveTokens(tokens)

        assertEquals(tokens, storage.tokensFlow.first())
        assertEquals(tokens, storage.getTokens())

        val storedBytes = File(context.filesDir, "secure_tokens.pb").readBytes()
        val rawString = storedBytes.decodeToString()
        assertFalse(rawString.contains("synthetic-access-jwt"))
        assertFalse(rawString.contains("synthetic-refresh-jwt"))
        assertFalse(rawString.contains("synthetic-api-key"))
    }

    @Test
    fun `clearAuthTokens removes access and refresh tokens while preserving apiKey`() = runTest {
        val storage = TinkTokenStorage(context)
        storage.saveTokens(
            SecureTokens(
                accessToken = "synthetic-access-jwt",
                refreshToken = "synthetic-refresh-jwt",
                apiKey = "synthetic-api-key",
            ),
        )

        storage.clearAuthTokens()

        val remaining = storage.getTokens()
        assertNull(remaining.accessToken)
        assertNull(remaining.refreshToken)
        assertEquals("synthetic-api-key", remaining.apiKey)
    }

    @Test
    fun `clearAll removes all tokens including apiKey`() = runTest {
        val storage = TinkTokenStorage(context)
        storage.saveTokens(
            SecureTokens(
                accessToken = "synthetic-access-jwt",
                refreshToken = "synthetic-refresh-jwt",
                apiKey = "synthetic-api-key",
            ),
        )

        storage.clearAll()

        assertEquals(SecureTokens(), storage.getTokens())
    }

    @Test
    fun `corrupted encrypted token file recovers to empty tokens`() = runTest {
        File(context.filesDir, "secure_tokens.pb").writeBytes(byteArrayOf(1, 2, 3, 4, 5))
        val storage = TinkTokenStorage(context)

        assertEquals(SecureTokens(), storage.getTokens())
    }
}
