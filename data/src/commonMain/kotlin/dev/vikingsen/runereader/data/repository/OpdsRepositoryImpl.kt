package dev.vikingsen.runereader.data.repository

import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.LocalComic
import dev.vikingsen.runereader.core.model.OpdsAcquisition
import dev.vikingsen.runereader.core.model.OpdsCatalogProfile
import dev.vikingsen.runereader.core.model.OpdsEntry
import dev.vikingsen.runereader.core.model.OpdsFeed
import dev.vikingsen.runereader.core.model.OpdsSearchLink
import dev.vikingsen.runereader.core.model.OpdsServerType
import dev.vikingsen.runereader.core.model.defaultServerProfileName
import dev.vikingsen.runereader.core.network.OpdsCredentials
import dev.vikingsen.runereader.core.network.OpdsRemoteDataSource
import dev.vikingsen.runereader.core.opds.OpdsFormatClassifier
import dev.vikingsen.runereader.core.opds.OpdsUrlResolver
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.core.preferences.TokenStorage
import dev.vikingsen.runereader.data.offline.AppStorageProvider
import dev.vikingsen.runereader.domain.repository.LocalComicRepository
import dev.vikingsen.runereader.domain.repository.OpdsRepository
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.encodeUtf8
import okio.Path
import okio.buffer

internal class OpdsRepositoryImpl(
    private val remoteDataSource: OpdsRemoteDataSource,
    private val preferencesManager: PreferencesManager,
    private val tokenStorage: TokenStorage,
    private val localComicRepository: LocalComicRepository,
    private val storageProvider: AppStorageProvider,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val idGenerator: () -> String = { generateUuid() },
) : OpdsRepository {

    override fun observeCatalogs(): Flow<List<OpdsCatalogProfile>> =
        preferencesManager.preferencesFlow
            .map { it.opdsCatalogs }
            .distinctUntilChanged()

    override fun observeActiveCatalogId(): Flow<String?> =
        preferencesManager.preferencesFlow
            .map { it.activeOpdsCatalog?.id }
            .distinctUntilChanged()

    override suspend fun setActiveCatalog(catalogId: String) {
        preferencesManager.updatePreferences { prefs ->
            if (prefs.opdsCatalogs.any { it.id == catalogId }) {
                prefs.copy(activeOpdsCatalogId = catalogId)
            } else {
                prefs
            }
        }
    }

    override suspend fun addOrUpdateCatalog(
        name: String,
        catalogUrl: String,
        username: String?,
        password: String?,
        editingCatalogId: String?,
        serverType: OpdsServerType,
        kosyncEnabled: Boolean,
        kosyncUrlOverride: String?,
    ): Result<OpdsCatalogProfile> = withContext(Dispatchers.IO) {
        try {
            val normalizedUrl = OpdsUrlResolver.normalizeCatalogUrl(catalogUrl)
            require(normalizedUrl.isNotBlank()) { "Catalog URL cannot be blank" }

            val cleanUser = username?.trim()?.ifBlank { null }
            val existingById = editingCatalogId?.let { id ->
                preferencesManager.getOpdsCatalog(id)
            }
            val effectivePassword = when {
                cleanUser == null -> null
                !password.isNullOrEmpty() -> password
                existingById != null -> tokenStorage.getOpdsPassword(existingById.id)
                else -> ""
            }
            val credentials = cleanUser?.let { OpdsCredentials(it, effectivePassword.orEmpty()) }

            // Validate reachability, credentials, and feed parseability before saving
            val rootFeed = remoteDataSource.fetchFeed(
                url = normalizedUrl,
                credentialsOverride = credentials,
            ).getOrThrow()

            val resolvedName = name.trim().ifBlank {
                rootFeed.title.takeIf { it.isNotBlank() && it != "OPDS Catalog" }
                    ?: defaultServerProfileName(normalizedUrl)
            }

            val prefs = preferencesManager.getPreferences()
            val matchingExisting = existingById ?: prefs.opdsCatalogs.firstOrNull {
                it.catalogUrl.equals(normalizedUrl, ignoreCase = true) &&
                    it.username.orEmpty().equals(cleanUser.orEmpty(), ignoreCase = true)
            }

            val catalogId = matchingExisting?.id ?: idGenerator()
            val savedProfile = OpdsCatalogProfile(
                id = catalogId,
                name = resolvedName,
                catalogUrl = normalizedUrl,
                username = cleanUser,
                createdAtEpochMs = matchingExisting?.createdAtEpochMs ?: clock(),
                serverType = serverType,
                kosyncEnabled = kosyncEnabled,
                kosyncUrlOverride = kosyncUrlOverride?.trim()?.ifBlank { null },
            )

            if (cleanUser != null && effectivePassword != null) {
                tokenStorage.saveOpdsPassword(catalogId, effectivePassword)
            } else {
                tokenStorage.removeOpdsPassword(catalogId)
            }

            preferencesManager.updatePreferences { current ->
                val updatedList = current.opdsCatalogs
                    .filterNot { it.id == catalogId } + savedProfile
                current.copy(
                    opdsCatalogs = updatedList.sortedBy { it.createdAtEpochMs },
                    activeOpdsCatalogId = catalogId,
                )
            }

            Result.success(savedProfile)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override suspend fun removeCatalog(catalogId: String) {
        tokenStorage.removeOpdsPassword(catalogId)
        preferencesManager.updatePreferences { current ->
            val remaining = current.opdsCatalogs.filterNot { it.id == catalogId }
            val nextActive = if (current.activeOpdsCatalogId == catalogId) {
                remaining.firstOrNull()?.id
            } else {
                current.activeOpdsCatalogId
            }
            current.copy(
                opdsCatalogs = remaining,
                activeOpdsCatalogId = nextActive,
            )
        }
    }

    override suspend fun fetchFeed(catalogId: String, url: String): Result<OpdsFeed> =
        withContext(Dispatchers.IO) {
            remoteDataSource.fetchFeed(url = url, catalogId = catalogId)
        }

    override suspend fun searchFeed(
        catalogId: String,
        searchLink: OpdsSearchLink,
        query: String,
    ): Result<OpdsFeed> = withContext(Dispatchers.IO) {
        remoteDataSource.resolveSearchUrl(
            searchLink = searchLink,
            query = query,
            catalogId = catalogId,
        ).mapCatching { searchUrl ->
            remoteDataSource.fetchFeed(url = searchUrl, catalogId = catalogId).getOrThrow()
        }
    }

    override suspend fun downloadAndImport(
        catalogId: String,
        entry: OpdsEntry,
        acquisition: OpdsAcquisition,
        onProgress: (Float?) -> Unit,
    ): Result<LocalComic> = withContext(Dispatchers.IO) {
        val fileSystem = storageProvider.fileSystem
        val targetDir = storageProvider.filesDir / "local_comics" / "opds" / sanitizePathSegment(catalogId)
        val ext = when (acquisition.format) {
            ContentFormat.EPUB -> "epub"
            ContentFormat.PDF -> "pdf"
            ContentFormat.ARCHIVE -> "cbz"
            else -> OpdsFormatClassifier.classify(acquisition.mimeType, acquisition.href).fileExtension
        }
        val hash = "$catalogId|${acquisition.href}".encodeUtf8().sha256().hex().take(24)
        val targetPath = targetDir / "$hash.$ext"
        val tmpPath = targetDir / "$hash.$ext.tmp"
        val existedBefore = fileSystem.exists(targetPath)

        try {
            require(acquisition.isSupported) {
                "Unsupported format: ${acquisition.formatLabel}"
            }
            fileSystem.createDirectories(targetDir)
            onProgress(null)

            val downloadResult = fileSystem.sink(tmpPath).buffer().use { sink ->
                remoteDataSource.downloadAcquisition(
                    url = acquisition.href,
                    sink = sink,
                    catalogId = catalogId,
                    onProgress = { read, total ->
                        val fraction = if (total != null && total > 0L) {
                            (read.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        } else {
                            null
                        }
                        onProgress(fraction)
                    },
                )
            }.getOrThrow()

            require(downloadResult.bytesWritten > 0L) { "Downloaded file is empty" }
            moveAtomicallyOrCopy(tmpPath, targetPath)

            val fileUri = "file://$targetPath"
            localComicRepository.importFromUri(
                uri = fileUri,
                isActionView = false,
                titleOverride = entry.title,
                sourceOpdsCatalogId = catalogId,
            ).getOrThrow().let { Result.success(it) }
        } catch (e: CancellationException) {
            runCatching { fileSystem.delete(tmpPath) }
            if (!existedBefore) runCatching { fileSystem.delete(targetPath) }
            throw e
        } catch (t: Throwable) {
            runCatching { fileSystem.delete(tmpPath) }
            if (!existedBefore) runCatching { fileSystem.delete(targetPath) }
            Result.failure(t)
        }
    }

    private fun moveAtomicallyOrCopy(source: Path, target: Path) {
        val fs = storageProvider.fileSystem
        try {
            fs.atomicMove(source, target)
        } catch (_: Throwable) {
            try {
                if (fs.exists(target)) fs.delete(target)
                fs.copy(source, target)
            } finally {
                runCatching { fs.delete(source) }
            }
        }
    }

    private fun sanitizePathSegment(raw: String): String =
        raw.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "default" }

    companion object {
        @OptIn(ExperimentalUuidApi::class)
        private fun generateUuid(): String = Uuid.random().toString()
    }
}
