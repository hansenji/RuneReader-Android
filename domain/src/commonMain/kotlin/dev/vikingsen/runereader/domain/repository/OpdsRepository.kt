package dev.vikingsen.runereader.domain.repository

import dev.vikingsen.runereader.core.model.LocalComic
import dev.vikingsen.runereader.core.model.OpdsAcquisition
import dev.vikingsen.runereader.core.model.OpdsCatalogProfile
import dev.vikingsen.runereader.core.model.OpdsEntry
import dev.vikingsen.runereader.core.model.OpdsFeed
import dev.vikingsen.runereader.core.model.OpdsSearchLink
import dev.vikingsen.runereader.core.model.OpdsServerType
import kotlinx.coroutines.flow.Flow

interface OpdsRepository {
    fun observeCatalogs(): Flow<List<OpdsCatalogProfile>>

    fun observeActiveCatalogId(): Flow<String?>

    suspend fun setActiveCatalog(catalogId: String)

    suspend fun addOrUpdateCatalog(
        name: String,
        catalogUrl: String,
        username: String? = null,
        password: String? = null,
        editingCatalogId: String? = null,
        serverType: OpdsServerType = OpdsServerType.GENERIC,
        kosyncEnabled: Boolean = false,
        kosyncUrlOverride: String? = null,
    ): Result<OpdsCatalogProfile>

    suspend fun removeCatalog(catalogId: String)

    suspend fun fetchFeed(catalogId: String, url: String): Result<OpdsFeed>

    suspend fun searchFeed(
        catalogId: String,
        searchLink: OpdsSearchLink,
        query: String,
    ): Result<OpdsFeed>

    suspend fun downloadAndImport(
        catalogId: String,
        entry: OpdsEntry,
        acquisition: OpdsAcquisition,
        onProgress: (Float?) -> Unit = {},
    ): Result<LocalComic>
}
