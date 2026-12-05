package dev.vikingsen.runereader.core.preferences

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JwtClaimParserTest {

    private fun buildJwt(payloadJson: String): String {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        val header = encoder.encodeToString("""{"alg":"HS256","typ":"JWT"}""".encodeToByteArray())
        val payload = encoder.encodeToString(payloadJson.encodeToByteArray())
        val signature = encoder.encodeToString("synthetic-sig".encodeToByteArray())
        return "$header.$payload.$signature"
    }

    @Test
    fun `shouldRefresh returns false at 94 percent of token lifetime`() {
        val iat = 1_000L
        val exp = 2_000L // 1000s lifetime; 95% threshold = 1950L
        val token = buildJwt("""{"iat":$iat,"exp":$exp,"sub":"reader"}""")

        val claims = JwtClaimParser.parseClaims(token)
        assertEquals(JwtClaims(expEpochSeconds = exp, iatEpochSeconds = iat), claims)
        assertFalse(JwtClaimParser.shouldRefresh(token, nowEpochSeconds = 1_940L))
        assertFalse(JwtClaimParser.shouldRefresh(token, nowEpochSeconds = 1_949L))
    }

    @Test
    fun `shouldRefresh returns true at 95 percent threshold and beyond`() {
        val iat = 1_000L
        val exp = 2_000L // threshold = 1950L
        val token = buildJwt("""{"iat":$iat,"exp":$exp}""")

        assertTrue(JwtClaimParser.shouldRefresh(token, nowEpochSeconds = 1_950L))
        assertTrue(JwtClaimParser.shouldRefresh(token, nowEpochSeconds = 1_999L))
    }

    @Test
    fun `shouldRefresh uses 60 second fallback when iat is absent`() {
        val exp = 5_000L // fallback threshold = 4940L
        val token = buildJwt("""{"exp":$exp}""")

        val claims = JwtClaimParser.parseClaims(token)
        assertEquals(JwtClaims(expEpochSeconds = exp, iatEpochSeconds = null), claims)
        assertFalse(JwtClaimParser.shouldRefresh(token, nowEpochSeconds = 4_939L))
        assertTrue(JwtClaimParser.shouldRefresh(token, nowEpochSeconds = 4_940L))
    }

    @Test
    fun `shouldRefresh returns true for expired token`() {
        val token = buildJwt("""{"iat":1000,"exp":2000}""")
        assertTrue(JwtClaimParser.shouldRefresh(token, nowEpochSeconds = 2_500L))
    }

    @Test
    fun `parseClaims and shouldRefresh handle missing exp and malformed or blank tokens`() {
        assertNull(JwtClaimParser.parseClaims(null))
        assertNull(JwtClaimParser.parseClaims(""))
        assertNull(JwtClaimParser.parseClaims("   "))
        assertNull(JwtClaimParser.parseClaims("not-a-jwt"))
        assertNull(JwtClaimParser.parseClaims("header.only"))
        assertNull(JwtClaimParser.parseClaims("a.!!!invalid-base64!!!.c"))
        assertNull(JwtClaimParser.parseClaims(buildJwt("not json")))

        assertTrue(JwtClaimParser.shouldRefresh(null, nowEpochSeconds = 1_000L))
        assertTrue(JwtClaimParser.shouldRefresh("", nowEpochSeconds = 1_000L))
        assertTrue(JwtClaimParser.shouldRefresh("malformed.token", nowEpochSeconds = 1_000L))

        val noExpToken = buildJwt("""{"iat":1000,"sub":"reader"}""")
        assertEquals(JwtClaims(expEpochSeconds = null, iatEpochSeconds = 1_000L), JwtClaimParser.parseClaims(noExpToken))
        assertTrue(JwtClaimParser.shouldRefresh(noExpToken, nowEpochSeconds = 1_000L))
    }

    @Test
    fun `parseClaims handles url-safe base64 characters without padding`() {
        // Contains special characters likely to produce '-' or '_' in base64url
        val token = buildJwt("""{"iat":1000,"exp":2000,"note":"?>?>?>??"}""")
        val claims = JwtClaimParser.parseClaims(token)
        assertEquals(2000L, claims?.expEpochSeconds)
        assertEquals(1000L, claims?.iatEpochSeconds)
    }
}
