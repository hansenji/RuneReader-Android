package dev.vikingsen.runereader.domain.usecase

import dev.vikingsen.runereader.domain.repository.AuthRepository

class LoginUseCase(
    private val normalizeServerUrlUseCase: NormalizeServerUrlUseCase,
    private val authRepository: AuthRepository,
) {
    suspend operator fun invoke(
        serverUrl: String,
        username: String,
        password: String,
        displayName: String? = null,
        kosyncEnabled: Boolean = true,
    ): Result<Unit> {
        val normalizedUrl = normalizeServerUrlUseCase(serverUrl).getOrElse {
            return Result.failure(it)
        }
        val trimmedUsername = username.trim()
        if (trimmedUsername.isEmpty()) {
            return Result.failure(IllegalArgumentException("Username cannot be blank"))
        }
        if (password.isEmpty()) {
            return Result.failure(IllegalArgumentException("Password cannot be blank"))
        }
        return authRepository.login(
            serverUrl = normalizedUrl,
            username = trimmedUsername,
            password = password,
            displayName = displayName?.trim()?.takeIf { it.isNotEmpty() },
            kosyncEnabled = kosyncEnabled,
        )
    }
}
