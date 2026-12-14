package dev.vikingsen.runereader.domain.repository

import dev.vikingsen.runereader.core.model.DictionaryCatalogEntry
import dev.vikingsen.runereader.core.model.DictionaryDownloadProgress
import dev.vikingsen.runereader.core.model.DictionaryLookupResult
import dev.vikingsen.runereader.core.model.InstalledDictionary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface DictionaryRepository {
    fun observeInstalledDictionaries(): Flow<List<InstalledDictionary>>

    fun getCatalogEntries(): List<DictionaryCatalogEntry>

    fun observeDownloadProgress(): StateFlow<Map<String, DictionaryDownloadProgress>>

    suspend fun downloadDictionary(entry: DictionaryCatalogEntry): Result<InstalledDictionary>

    fun cancelDownload(catalogId: String)

    suspend fun importDictionaryArchive(
        sourceUri: String,
        languageCodeHint: String? = null,
    ): Result<InstalledDictionary>

    suspend fun setDictionaryEnabled(id: String, enabled: Boolean)

    suspend fun deleteDictionary(id: String)

    suspend fun lookupOffline(
        word: String,
        bookLanguage: String? = null,
    ): List<DictionaryLookupResult>

    suspend fun lookupWiktionary(
        word: String,
        languageCode: String? = null,
    ): Result<DictionaryLookupResult?>
}
