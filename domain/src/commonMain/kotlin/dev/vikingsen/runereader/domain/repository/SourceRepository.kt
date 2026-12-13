package dev.vikingsen.runereader.domain.repository

import dev.vikingsen.runereader.core.model.ContentSource
import dev.vikingsen.runereader.core.model.OpdsAcquisition
import dev.vikingsen.runereader.core.model.OpdsEntry
import dev.vikingsen.runereader.core.model.SourceDownloadItem
import kotlinx.coroutines.flow.Flow

/**
 * Unified facade over all configured content sources (Kavita servers, OPDS catalogs, and Local)
 * and their active/pinned downloads.
 */
interface SourceRepository {
    /**
     * Observes all available content sources in deterministic order:
     * Kavita servers, OPDS catalogs, and [ContentSource.Local].
     */
    fun observeSources(): Flow<List<ContentSource>>

    /**
     * Observes a single [ContentSource] by its stable [ContentSource.id].
     */
    fun observeSource(sourceId: String): Flow<ContentSource?>

    /**
     * Observes downloads across all sources (Kavita pinned chapters and OPDS acquisitions).
     */
    fun observeDownloads(): Flow<List<SourceDownloadItem>>

    /**
     * Enqueues an OPDS acquisition into the unified background download pipeline.
     * Returns the stable task id (which matches [SourceDownloadItem.id]).
     */
    suspend fun enqueueOpdsDownload(
        catalogId: String,
        entry: OpdsEntry,
        acquisition: OpdsAcquisition,
    ): Result<String>

    /**
     * Cancels an in-flight or queued OPDS download by task id.
     */
    suspend fun cancelOpdsDownload(taskId: String)

    /**
     * Dismisses a completed or failed OPDS download record from the active downloads list.
     */
    suspend fun dismissOpdsDownload(taskId: String)
}
