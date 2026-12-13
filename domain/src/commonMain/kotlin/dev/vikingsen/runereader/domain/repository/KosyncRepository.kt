package dev.vikingsen.runereader.domain.repository

import dev.vikingsen.runereader.core.model.KosyncConfig
import dev.vikingsen.runereader.core.model.KosyncRemoteProgress

interface KosyncRepository {
    suspend fun isSyncEnabled(): Boolean

    suspend fun isSyncEnabledForBook(localComicId: Long): Boolean = isSyncEnabled()

    suspend fun hasStoredPassword(): Boolean

    suspend fun saveConfig(
        config: KosyncConfig,
        password: String?,
        clearPassword: Boolean = false,
    )

    suspend fun testConnection(
        config: KosyncConfig,
        passwordOverride: String? = null,
    ): Result<Unit>

    suspend fun registerAccount(
        config: KosyncConfig,
        password: String,
    ): Result<Unit>

    suspend fun fetchRemoteProgress(localComicId: Long): Result<KosyncRemoteProgress?>

    suspend fun pushLocalProgress(
        localComicId: Long,
        pageNum: Int,
        totalPages: Int,
        locator: String? = null,
    ): Result<Unit>

    suspend fun flushDirtyLocalProgress(): Result<Int>
}
