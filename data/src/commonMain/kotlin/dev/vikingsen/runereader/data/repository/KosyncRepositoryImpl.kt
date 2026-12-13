package dev.vikingsen.runereader.data.repository

import dev.vikingsen.runereader.core.database.dao.LocalComicDao
import dev.vikingsen.runereader.core.database.dao.ReadingProgressDao
import dev.vikingsen.runereader.core.database.entity.LocalComicEntity
import dev.vikingsen.runereader.core.model.KosyncConfig
import dev.vikingsen.runereader.core.model.KosyncDocumentMatchMode
import dev.vikingsen.runereader.core.model.KosyncRemoteProgress
import dev.vikingsen.runereader.core.network.KosyncHasher
import dev.vikingsen.runereader.core.network.KosyncRemoteDataSource
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.core.preferences.TokenStorage
import dev.vikingsen.runereader.domain.repository.KosyncRepository
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class KosyncRepositoryImpl(
    private val remoteDataSource: KosyncRemoteDataSource,
    private val preferencesManager: PreferencesManager,
    private val tokenStorage: TokenStorage,
    private val localComicDao: LocalComicDao,
    private val readingProgressDao: ReadingProgressDao,
    private val uriHandler: LocalComicUriHandler,
) : KosyncRepository {

    override suspend fun isSyncEnabled(): Boolean {
        val config = preferencesManager.getPreferences().kosyncConfig
        return config.enabled && config.isConfigured
    }

    override suspend fun hasStoredPassword(): Boolean =
        !tokenStorage.getKosyncPassword().isNullOrEmpty()

    @OptIn(ExperimentalUuidApi::class)
    override suspend fun saveConfig(
        config: KosyncConfig,
        password: String?,
        clearPassword: Boolean,
    ) {
        val normalizedUrl = KosyncRemoteDataSource.normalizeBaseUrl(config.serverUrl, config.serverType)
        val existing = preferencesManager.getPreferences().kosyncConfig
        val resolvedDeviceId = config.deviceId.ifBlank {
            existing.deviceId.ifBlank { Uuid.random().toString() }
        }
        val normalizedConfig = config.copy(
            serverUrl = normalizedUrl,
            username = config.username.trim(),
            deviceName = config.deviceName.trim().ifBlank { "Rune Reader" },
            deviceId = resolvedDeviceId,
        )
        preferencesManager.updatePreferences { prefs ->
            prefs.copy(kosyncConfig = normalizedConfig)
        }
        when {
            clearPassword -> tokenStorage.removeKosyncPassword()
            !password.isNullOrEmpty() -> tokenStorage.saveKosyncPassword(password)
        }
    }

    override suspend fun testConnection(
        config: KosyncConfig,
        passwordOverride: String?,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val password = passwordOverride?.takeIf { it.isNotEmpty() } ?: tokenStorage.getKosyncPassword()
        remoteDataSource.authorize(config, password)
    }

    override suspend fun registerAccount(
        config: KosyncConfig,
        password: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        remoteDataSource.register(config, password)
    }

    override suspend fun fetchRemoteProgress(localComicId: Long): Result<KosyncRemoteProgress?> =
        withContext(Dispatchers.IO) {
            val config = loadActiveConfig() ?: return@withContext Result.success(null)
            val comic = localComicDao.getById(localComicId) ?: return@withContext Result.success(null)
            val documentKey = resolveDocumentKey(comic, config) ?: return@withContext Result.success(null)
            val password = tokenStorage.getKosyncPassword()
            remoteDataSource.getProgress(
                config = config,
                password = password,
                document = documentKey,
            )
        }

    override suspend fun pushLocalProgress(
        localComicId: Long,
        pageNum: Int,
        totalPages: Int,
        locator: String?,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val config = loadActiveConfig() ?: return@withContext Result.success(Unit)
        val comic = localComicDao.getById(localComicId) ?: return@withContext Result.success(Unit)
        val documentKey = resolveDocumentKey(comic, config) ?: return@withContext Result.success(Unit)
        val password = tokenStorage.getKosyncPassword()
        val percentage = calculatePercentage(pageNum, totalPages)
        val progressString = formatProgressLocator(pageNum, locator)
        remoteDataSource.putProgress(
            config = config,
            password = password,
            document = documentKey,
            progress = progressString,
            percentage = percentage,
        ).map { Unit }
    }

    override suspend fun flushDirtyLocalProgress(): Result<Int> = withContext(Dispatchers.IO) {
        val config = loadActiveConfig() ?: return@withContext Result.success(0)
        val dirtyRows = readingProgressDao.getDirtyLocalProgress()
        if (dirtyRows.isEmpty()) return@withContext Result.success(0)
        val password = tokenStorage.getKosyncPassword()

        var flushed = 0
        var firstError: Throwable? = null
        for (row in dirtyRows) {
            val localComicId = row.localComicId ?: continue
            val comic = localComicDao.getById(localComicId)
            if (comic == null) {
                readingProgressDao.markClean(row.id)
                continue
            }
            val documentKey = resolveDocumentKey(comic, config) ?: continue
            try {
                val result = remoteDataSource.putProgress(
                    config = config,
                    password = password,
                    document = documentKey,
                    progress = formatProgressLocator(row.pageNum, row.locator),
                    percentage = calculatePercentage(row.pageNum, row.totalPages),
                )
                result.getOrThrow()
                val current = readingProgressDao.getById(row.id)
                if (current != null && current.updatedAtEpochMs == row.updatedAtEpochMs) {
                    readingProgressDao.markClean(row.id)
                }
                flushed++
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (firstError == null) firstError = t
                break
            }
        }
        if (firstError != null && flushed == 0) {
            Result.failure(firstError)
        } else {
            Result.success(flushed)
        }
    }

    @OptIn(ExperimentalUuidApi::class)
    private suspend fun loadActiveConfig(): KosyncConfig? {
        val config = preferencesManager.getPreferences().kosyncConfig
        if (!config.enabled || !config.isConfigured) return null
        if (config.deviceId.isNotBlank()) return config
        val generated = config.copy(deviceId = Uuid.random().toString())
        preferencesManager.updatePreferences { prefs -> prefs.copy(kosyncConfig = generated) }
        return generated
    }

    private suspend fun resolveDocumentKey(
        comic: LocalComicEntity,
        config: KosyncConfig,
    ): String? = when (config.matchMode) {
        KosyncDocumentMatchMode.FILENAME -> {
            val name = uriHandler.resolveDisplayName(comic.uri).takeIf { it.isNotBlank() } ?: return null
            KosyncHasher.md5Hex(name)
        }
        KosyncDocumentMatchMode.PARTIAL_MD5 -> {
            val existing = comic.kosyncHash?.takeIf { it.isNotBlank() }
            if (existing != null) {
                existing
            } else {
                val computed = uriHandler.computePartialMd5(comic.uri)?.takeIf { it.isNotBlank() }
                if (computed != null) {
                    localComicDao.updateKosyncHash(comic.id, computed)
                }
                computed
            }
        }
    }

    companion object {
        internal fun calculatePercentage(pageNum: Int, totalPages: Int): Double {
            if (totalPages <= 1) {
                return if (pageNum > 0) 1.0 else 0.0
            }
            return (pageNum.toDouble() / (totalPages - 1).toDouble()).coerceIn(0.0, 1.0)
        }

        internal fun formatProgressLocator(pageNum: Int, locator: String?): String =
            locator?.trim()?.takeIf { it.isNotEmpty() } ?: "${(pageNum + 1).coerceAtLeast(1)}"
    }
}
