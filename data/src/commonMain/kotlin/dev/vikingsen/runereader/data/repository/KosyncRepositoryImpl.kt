package dev.vikingsen.runereader.data.repository

import dev.vikingsen.runereader.core.database.dao.LocalComicDao
import dev.vikingsen.runereader.core.database.dao.ReadingProgressDao
import dev.vikingsen.runereader.core.database.entity.LocalComicEntity
import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.KosyncConfig
import dev.vikingsen.runereader.core.model.KosyncDocumentMatchMode
import dev.vikingsen.runereader.core.model.KosyncRemoteProgress
import dev.vikingsen.runereader.core.model.KosyncServerType
import dev.vikingsen.runereader.core.model.OpdsCatalogProfile
import dev.vikingsen.runereader.core.model.OpdsServerType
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

    private data class ResolvedKosyncTarget(
        val config: KosyncConfig,
        val password: String?,
        val serverKey: String,
    )

    override suspend fun isSyncEnabled(): Boolean {
        val prefs = preferencesManager.getPreferences()
        if (prefs.kosyncConfig.enabled && prefs.kosyncConfig.isConfigured) return true
        return prefs.opdsCatalogs.any { it.kosyncEnabled && it.resolvedKosyncUrl() != null }
    }

    override suspend fun isSyncEnabledForBook(localComicId: Long): Boolean =
        withContext(Dispatchers.IO) {
            val comic = localComicDao.getById(localComicId) ?: return@withContext false
            resolveTargetForBook(comic) != null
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
            val comic = localComicDao.getById(localComicId) ?: return@withContext Result.success(null)
            val target = resolveTargetForBook(comic) ?: return@withContext Result.success(null)
            val documentKey = resolveDocumentKey(comic, target.config) ?: return@withContext Result.success(null)
            remoteDataSource.getProgress(
                config = target.config,
                password = target.password,
                document = documentKey,
            )
        }

    override suspend fun pushLocalProgress(
        localComicId: Long,
        pageNum: Int,
        totalPages: Int,
        locator: String?,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val comic = localComicDao.getById(localComicId) ?: return@withContext Result.success(Unit)
        val target = resolveTargetForBook(comic) ?: return@withContext Result.success(Unit)
        val documentKey = resolveDocumentKey(comic, target.config) ?: return@withContext Result.success(Unit)
        val percentage = calculatePercentage(pageNum, totalPages)
        val progressString = formatProgressLocator(pageNum, locator)
        remoteDataSource.putProgress(
            config = target.config,
            password = target.password,
            document = documentKey,
            progress = progressString,
            percentage = percentage,
        ).map { Unit }
    }

    override suspend fun flushDirtyLocalProgress(): Result<Int> = withContext(Dispatchers.IO) {
        val dirtyRows = readingProgressDao.getDirtyLocalProgress()
        if (dirtyRows.isEmpty()) return@withContext Result.success(0)

        var flushed = 0
        var firstError: Throwable? = null
        val failedTargets = mutableSetOf<String>()
        for (row in dirtyRows) {
            val localComicId = row.localComicId ?: continue
            val comic = localComicDao.getById(localComicId)
            if (comic == null) {
                readingProgressDao.markClean(row.id)
                continue
            }
            val target = resolveTargetForBook(comic) ?: continue
            if (target.serverKey in failedTargets) continue
            val documentKey = resolveDocumentKey(comic, target.config) ?: continue
            try {
                val result = remoteDataSource.putProgress(
                    config = target.config,
                    password = target.password,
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
                failedTargets.add(target.serverKey)
                if (firstError == null) firstError = t
            }
        }
        if (firstError != null && flushed == 0) {
            Result.failure(firstError)
        } else {
            Result.success(flushed)
        }
    }

    @OptIn(ExperimentalUuidApi::class)
    private suspend fun ensureGlobalDeviceIdentity(prefs: AppPreferences): KosyncConfig {
        val global = prefs.kosyncConfig
        if (global.deviceId.isNotBlank()) return global
        val generated = global.copy(deviceId = Uuid.random().toString())
        preferencesManager.updatePreferences { current -> current.copy(kosyncConfig = generated) }
        return generated
    }

    /**
     * Resolves the KOSync destination for a specific local/OPDS book:
     * 1. If the book was sourced from an OPDS catalog that has KOSync enabled (e.g. Calibre-Web-Automated
     *    or Kavita OPDS), sync directly with that source server using its catalog credentials.
     * 2. Otherwise, fall back to the global KOSync configuration (if enabled and configured).
     */
    private suspend fun resolveTargetForBook(comic: LocalComicEntity): ResolvedKosyncTarget? {
        val prefs = preferencesManager.getPreferences()
        val sourceCatalogId = comic.sourceOpdsCatalogId ?: extractOpdsCatalogIdFromUri(comic.uri)
        if (sourceCatalogId != null) {
            val catalog = prefs.opdsCatalogs.firstOrNull {
                it.id == sourceCatalogId || sanitizePathSegment(it.id) == sourceCatalogId
            }
            if (catalog != null && catalog.kosyncEnabled) {
                val kosyncUrl = catalog.resolvedKosyncUrl()
                if (!kosyncUrl.isNullOrBlank()) {
                    val globalIdentity = ensureGlobalDeviceIdentity(prefs)
                    val config = buildCatalogKosyncConfig(catalog, kosyncUrl, globalIdentity)
                    val password = tokenStorage.getOpdsPassword(catalog.id)
                    return ResolvedKosyncTarget(
                        config = config,
                        password = password,
                        serverKey = "opds:${catalog.id}",
                    )
                }
            }
        }

        val global = prefs.kosyncConfig
        if (!global.enabled || !global.isConfigured) return null
        val readyGlobal = ensureGlobalDeviceIdentity(prefs)
        return ResolvedKosyncTarget(
            config = readyGlobal,
            password = tokenStorage.getKosyncPassword(),
            serverKey = "global",
        )
    }

    private fun buildCatalogKosyncConfig(
        catalog: OpdsCatalogProfile,
        kosyncUrl: String,
        globalIdentity: KosyncConfig,
    ): KosyncConfig {
        val kosyncType = when (catalog.serverType) {
            OpdsServerType.CALIBRE_WEB_AUTOMATED -> KosyncServerType.CALIBRE_WEB_AUTOMATED
            OpdsServerType.KAVITA -> KosyncServerType.KAVITA
            OpdsServerType.GENERIC -> KosyncServerType.STANDARD
        }
        return KosyncConfig(
            enabled = true,
            serverType = kosyncType,
            serverUrl = kosyncUrl,
            username = catalog.username.orEmpty(),
            deviceName = globalIdentity.deviceName.ifBlank { "Rune Reader" },
            deviceId = globalIdentity.deviceId,
            matchMode = globalIdentity.matchMode,
        )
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
        private val OPDS_PATH_SEGMENT_REGEX = Regex("""/local_comics/opds/([^/]+)/""")

        internal fun extractOpdsCatalogIdFromUri(uri: String): String? =
            OPDS_PATH_SEGMENT_REGEX.find(uri)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }

        private fun sanitizePathSegment(raw: String): String =
            raw.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "default" }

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
