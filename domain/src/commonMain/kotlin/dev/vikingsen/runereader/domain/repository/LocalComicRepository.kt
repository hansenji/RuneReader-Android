package dev.vikingsen.runereader.domain.repository

import dev.vikingsen.runereader.core.model.LocalComic
import kotlinx.coroutines.flow.Flow

interface LocalComicRepository {
    fun observeLocalComics(): Flow<List<LocalComic>>

    suspend fun importFromUri(
        uri: String,
        isActionView: Boolean = false,
        titleOverride: String? = null,
        sourceOpdsCatalogId: String? = null,
    ): Result<LocalComic>

    suspend fun deleteLocalComic(id: Long)
}
