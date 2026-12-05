package dev.vikingsen.runereader.domain.usecase

import dev.vikingsen.runereader.domain.repository.AuthRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginUseCaseTest {

    private val authRepository = mockk<AuthRepository>()
    private val useCase = LoginUseCase(
        normalizeServerUrlUseCase = NormalizeServerUrlUseCase(),
        authRepository = authRepository,
    )

    @Test
    fun `normalizes URL and trims username before calling AuthRepository`() = runTest {
        coEvery {
            authRepository.login("https://kavita.example.com", "alice", "secret")
        } returns Result.success(Unit)

        val result = useCase("  kavita.example.com/  ", "  alice ", "secret")

        assertTrue(result.isSuccess)
        coVerify(exactly = 1) {
            authRepository.login("https://kavita.example.com", "alice", "secret")
        }
    }

    @Test
    fun `rejects invalid URL or blank credentials without calling AuthRepository`() = runTest {
        assertTrue(useCase("", "alice", "secret").isFailure)
        assertTrue(useCase("https://kavita.example.com", "   ", "secret").isFailure)
        assertTrue(useCase("https://kavita.example.com", "alice", "").isFailure)
        coVerify(exactly = 0) { authRepository.login(any(), any(), any()) }
    }
}
