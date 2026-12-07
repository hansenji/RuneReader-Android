package dev.vikingsen.runereader.domain.usecase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NormalizeServerUrlUseCaseTest {

    private val useCase = NormalizeServerUrlUseCase()

    @Test
    fun `trims whitespace and trailing slashes`() {
        assertEquals(
            Result.success("https://kavita.example.com"),
            useCase("  https://kavita.example.com///  "),
        )
    }

    @Test
    fun `preserves explicit http and https schemes`() {
        assertEquals(
            Result.success("http://192.168.1.50:5000"),
            useCase("http://192.168.1.50:5000/"),
        )
        assertEquals(
            Result.success("https://reader.domain.org/kavita"),
            useCase("HTTPS://reader.domain.org/kavita/"),
        )
    }

    @Test
    fun `prepends https when scheme is omitted`() {
        assertEquals(
            Result.success("https://comics.local:8443/subpath"),
            useCase("comics.local:8443/subpath/"),
        )
        assertEquals(
            Result.success("https://[::1]:5000"),
            useCase("[::1]:5000/"),
        )
    }

    @Test
    fun `rejects blank, whitespace, unsupported schemes, and invalid hosts or ports`() {
        assertTrue(useCase("").isFailure)
        assertTrue(useCase("   ").isFailure)
        assertTrue(useCase("https://my server.com").isFailure)
        assertTrue(useCase("ftp://kavita.example.com").isFailure)
        assertTrue(useCase("https://").isFailure)
        assertTrue(useCase("http://:5000").isFailure)
        assertTrue(useCase("https://example.com:99999").isFailure)
        assertTrue(useCase("https://example.com:0").isFailure)
    }
}
