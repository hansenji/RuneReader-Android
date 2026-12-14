package dev.vikingsen.runereader.data.repository

import dev.vikingsen.runereader.core.database.dao.DictionaryDao
import dev.vikingsen.runereader.core.database.entity.InstalledDictionaryEntity
import dev.vikingsen.runereader.core.dictionary.StarDictEngine
import dev.vikingsen.runereader.core.model.DictionaryCatalogEntry
import dev.vikingsen.runereader.core.model.DictionaryDefinition
import dev.vikingsen.runereader.core.model.DictionaryDownloadPhase
import dev.vikingsen.runereader.core.model.DictionaryDownloadProgress
import dev.vikingsen.runereader.core.model.DictionaryLookupResult
import dev.vikingsen.runereader.core.model.DictionaryLookupSource
import dev.vikingsen.runereader.core.model.InstalledDictionary
import dev.vikingsen.runereader.core.network.DictionaryRemoteDataSource
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.data.offline.AppStorageProvider
import dev.vikingsen.runereader.domain.repository.DictionaryRepository
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer

class DictionaryRepositoryImpl(
    private val dictionaryDao: DictionaryDao,
    private val starDictEngine: StarDictEngine,
    private val remoteDataSource: DictionaryRemoteDataSource,
    private val storageProvider: AppStorageProvider,
    private val uriHandler: LocalComicUriHandler,
    private val preferencesManager: PreferencesManager,
) : DictionaryRepository {

    private val _downloadProgress = MutableStateFlow<Map<String, DictionaryDownloadProgress>>(emptyMap())
    private val activeDownloadJobs = mutableMapOf<String, Job>()

    private val dictionariesRootDir: Path
        get() = storageProvider.filesDir / DICTIONARIES_DIR_NAME

    override fun observeInstalledDictionaries(): Flow<List<InstalledDictionary>> {
        return dictionaryDao.observeAll().map { entities -> entities.map { it.toModel() } }
    }

    override fun getCatalogEntries(): List<DictionaryCatalogEntry> = DictionaryCatalog.entries

    override fun observeDownloadProgress(): StateFlow<Map<String, DictionaryDownloadProgress>> =
        _downloadProgress.asStateFlow()

    override suspend fun downloadDictionary(
        entry: DictionaryCatalogEntry,
    ): Result<InstalledDictionary> = withContext(Dispatchers.IO) {
        val job = currentCoroutineContext()[Job]
        if (job != null) {
            activeDownloadJobs[entry.id] = job
        }
        val fs = storageProvider.fileSystem
        val tempDir = storageProvider.cacheDir / "dictionary_downloads"
        fs.createDirectories(tempDir)
        val tempZip = tempDir / "${entry.id}.zip.part"
        val destDir = dictionariesRootDir / sanitizeId(entry.id)

        try {
            updateProgress(
                DictionaryDownloadProgress(
                    catalogId = entry.id,
                    phase = DictionaryDownloadPhase.DOWNLOADING,
                ),
            )

            fs.sink(tempZip).buffer().use { sink ->
                remoteDataSource.downloadArchive(
                    url = entry.downloadUrl,
                    sink = sink,
                    onProgress = { bytesRead, totalBytes ->
                        updateProgress(
                            DictionaryDownloadProgress(
                                catalogId = entry.id,
                                phase = DictionaryDownloadPhase.DOWNLOADING,
                                bytesDownloaded = bytesRead,
                                totalBytes = totalBytes ?: -1L,
                            ),
                        )
                    },
                ).getOrThrow()
            }

            installFromLocalZip(
                dictId = entry.id,
                zipPath = tempZip,
                destDir = destDir,
                languageCode = entry.languageCode,
                targetLanguageCode = entry.targetLanguageCode,
                displayNameOverride = entry.name,
                sourceUrl = entry.downloadUrl,
                progressKey = entry.id,
            )
        } catch (ce: CancellationException) {
            deleteDirectoryQuietly(destDir)
            throw ce
        } catch (t: Throwable) {
            deleteDirectoryQuietly(destDir)
            Result.failure(t)
        } finally {
            runCatching { fs.delete(tempZip) }
            activeDownloadJobs.remove(entry.id)
            clearProgress(entry.id)
        }
    }

    override fun cancelDownload(catalogId: String) {
        activeDownloadJobs.remove(catalogId)?.cancel()
        clearProgress(catalogId)
    }

    override suspend fun importDictionaryArchive(
        sourceUri: String,
        languageCodeHint: String?,
    ): Result<InstalledDictionary> = withContext(Dispatchers.IO) {
        val fs = storageProvider.fileSystem
        val tempDir = storageProvider.cacheDir / "dictionary_imports"
        fs.createDirectories(tempDir)
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val displayName = uriHandler.resolveDisplayName(sourceUri)
        val dictId = "local-${sanitizeId(displayName.substringBeforeLast('.'))}-$nowMs"
        val tempZip = tempDir / "$dictId.zip"
        val destDir = dictionariesRootDir / dictId

        try {
            updateProgress(
                DictionaryDownloadProgress(
                    catalogId = IMPORT_PROGRESS_KEY,
                    phase = DictionaryDownloadPhase.EXTRACTING,
                ),
            )
            uriHandler.copyUriToFile(sourceUri, tempZip)
            val inferredLang = DictionaryCatalog.normalizeLanguageCode(languageCodeHint)
                ?: DictionaryCatalog.inferLanguageFromFilename(displayName)

            installFromLocalZip(
                dictId = dictId,
                zipPath = tempZip,
                destDir = destDir,
                languageCode = inferredLang,
                targetLanguageCode = inferredLang,
                displayNameOverride = null,
                sourceUrl = null,
                progressKey = IMPORT_PROGRESS_KEY,
            )
        } catch (ce: CancellationException) {
            deleteDirectoryQuietly(destDir)
            throw ce
        } catch (t: Throwable) {
            deleteDirectoryQuietly(destDir)
            Result.failure(t)
        } finally {
            runCatching { fs.delete(tempZip) }
            clearProgress(IMPORT_PROGRESS_KEY)
        }
    }

    override suspend fun setDictionaryEnabled(id: String, enabled: Boolean) {
        dictionaryDao.setEnabled(id, enabled)
    }

    override suspend fun deleteDictionary(id: String) = withContext(Dispatchers.IO) {
        val existing = dictionaryDao.getById(id)
        dictionaryDao.deleteById(id)
        if (existing != null) {
            deleteDirectoryQuietly(existing.directoryPath.toPath())
        }
    }

    override suspend fun lookupOffline(
        word: String,
        bookLanguage: String?,
    ): List<DictionaryLookupResult> = withContext(Dispatchers.IO) {
        val enabled = dictionaryDao.getEnabled()
        if (enabled.isEmpty()) return@withContext emptyList()

        val preferredLang = DictionaryCatalog.normalizeLanguageCode(bookLanguage)
            ?: DictionaryCatalog.normalizeLanguageCode(preferencesManager.getPreferences().dictionaryPreferredLanguage)

        val ordered = if (preferredLang != null) {
            enabled.sortedWith(
                compareByDescending<InstalledDictionaryEntity> {
                    DictionaryCatalog.normalizeLanguageCode(it.languageCode) == preferredLang
                }.thenBy { it.priority }.thenBy { it.installedAtEpochMs },
            )
        } else {
            enabled
        }

        val results = mutableListOf<DictionaryLookupResult>()
        for (dict in ordered) {
            val dir = dict.directoryPath.toPath()
            if (!storageProvider.fileSystem.exists(dir)) continue
            val hits = runCatching {
                starDictEngine.lookup(dictionaryDir = dir, rawWord = word, maxResults = 4)
            }.getOrDefault(emptyList())

            for (hit in hits) {
                results.add(
                    DictionaryLookupResult(
                        queryWord = word,
                        matchedHeadword = hit.headword,
                        dictionaryId = dict.id,
                        dictionaryName = dict.name,
                        languageCode = dict.languageCode,
                        definitions = hit.definitions.map {
                            DictionaryDefinition(
                                partOfSpeech = it.partOfSpeech,
                                text = it.text,
                                example = it.example,
                            )
                        },
                        rawText = hit.rawDefinition,
                        source = DictionaryLookupSource.OFFLINE,
                        isSynonymMatch = hit.isSynonymMatch,
                    ),
                )
            }
        }
        results
    }

    override suspend fun lookupWiktionary(
        word: String,
        languageCode: String?,
    ): Result<DictionaryLookupResult?> = withContext(Dispatchers.IO) {
        val lang = DictionaryCatalog.normalizeLanguageCode(languageCode)
            ?: DictionaryCatalog.normalizeLanguageCode(preferencesManager.getPreferences().dictionaryPreferredLanguage)
            ?: "en"
        remoteDataSource.lookupWiktionary(word = word, languageCode = lang)
    }

    private suspend fun installFromLocalZip(
        dictId: String,
        zipPath: Path,
        destDir: Path,
        languageCode: String,
        targetLanguageCode: String,
        displayNameOverride: String?,
        sourceUrl: String?,
        progressKey: String,
    ): Result<InstalledDictionary> {
        deleteDirectoryQuietly(destDir)
        storageProvider.fileSystem.createDirectories(destDir)

        updateProgress(
            DictionaryDownloadProgress(
                catalogId = progressKey,
                phase = DictionaryDownloadPhase.EXTRACTING,
            ),
        )

        val installed = starDictEngine.installFromZip(
            zipPath = zipPath,
            destinationDir = destDir,
            onIndexingProgress = { indexed, totalEstimate ->
                updateProgress(
                    DictionaryDownloadProgress(
                        catalogId = progressKey,
                        phase = DictionaryDownloadPhase.INDEXING,
                        indexedEntries = indexed,
                        totalEntriesEstimate = totalEstimate,
                    ),
                )
            },
        )

        val existingCount = dictionaryDao.getAll().size
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val model = InstalledDictionary(
            id = dictId,
            name = displayNameOverride ?: installed.info.bookName,
            languageCode = languageCode,
            targetLanguageCode = targetLanguageCode,
            wordCount = installed.info.wordCount,
            sizeBytes = installed.totalSizeBytes,
            isEnabled = true,
            priority = existingCount,
            sourceUrl = sourceUrl,
            directoryPath = destDir.toString(),
            installedAtEpochMs = nowMs,
        )
        dictionaryDao.upsert(InstalledDictionaryEntity.fromModel(model))
        return Result.success(model)
    }

    private fun updateProgress(progress: DictionaryDownloadProgress) {
        _downloadProgress.update { it + (progress.catalogId to progress) }
    }

    private fun clearProgress(key: String) {
        _downloadProgress.update { it - key }
    }

    private fun deleteDirectoryQuietly(path: Path) {
        runCatching {
            val fs = storageProvider.fileSystem
            if (fs.exists(path)) {
                fs.deleteRecursively(path)
            }
        }
    }

    private fun sanitizeId(raw: String): String {
        val cleaned = raw.lowercase().replace(Regex("[^a-z0-9_-]"), "-")
            .replace(Regex("-+"), "-")
            .trim('-')
        return cleaned.ifBlank { "dict" }
    }

    companion object {
        const val DICTIONARIES_DIR_NAME = "dictionaries"
        const val IMPORT_PROGRESS_KEY = "__local_import__"
    }
}
