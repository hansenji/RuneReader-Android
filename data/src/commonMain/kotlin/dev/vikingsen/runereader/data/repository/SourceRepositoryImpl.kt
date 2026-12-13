package dev.vikingsen.runereader.data.repository

import dev.vikingsen.runereader.core.model.ContentSource
import dev.vikingsen.runereader.core.model.ContentSourceIds
import dev.vikingsen.runereader.core.model.OpdsAcquisition
import dev.vikingsen.runereader.core.model.OpdsEntry
import dev.vikingsen.runereader.core.model.SourceDownloadItem
import dev.vikingsen.runereader.core.model.SourceDownloadKind
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.data.offline.OpdsDownloadManager
import dev.vikingsen.runereader.domain.repository.OfflineRepository
import dev.vikingsen.runereader.domain.repository.SourceRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal class SourceRepositoryImpl(
    private val preferencesManager: PreferencesManager,
    private val offlineRepository: OfflineRepository,
    private val opdsDownloadManager: OpdsDownloadManager,
) : SourceRepository {

    override fun observeSources(): Flow<List<ContentSource>> =
        preferencesManager.preferencesFlow
            .map { prefs ->
                buildList {
                    prefs.serverProfiles.forEach { add(ContentSource.Kavita(it)) }
                    prefs.opdsCatalogs.forEach { add(ContentSource.Opds(it)) }
                    add(ContentSource.Local)
                }
            }
            .distinctUntilChanged()

    override fun observeSource(sourceId: String): Flow<ContentSource?> =
        observeSources()
            .map { sources -> sources.firstOrNull { it.id == sourceId } }
            .distinctUntilChanged()

    override fun observeDownloads(): Flow<List<SourceDownloadItem>> =
        combine(
            offlineRepository.observePinnedChapters(),
            opdsDownloadManager.downloads,
            preferencesManager.preferencesFlow,
        ) { kavitaChapters, opdsTasks, prefs ->
            val kavitaNames = prefs.serverProfiles.associate { it.id to it.name }
            val opdsNames = prefs.opdsCatalogs.associate { it.id to it.name }

            val kavitaItems = kavitaChapters.map { chapter ->
                val progress = if (chapter.totalPages > 0) {
                    (chapter.downloadedPages.toFloat() / chapter.totalPages.toFloat()).coerceIn(0f, 1f)
                } else {
                    null
                }
                SourceDownloadItem(
                    id = "kavita:${chapter.serverId}:${chapter.chapterId}",
                    kind = SourceDownloadKind.KAVITA_CHAPTER,
                    sourceId = ContentSourceIds.kavita(chapter.serverId),
                    sourceName = kavitaNames[chapter.serverId] ?: "Kavita",
                    title = chapter.seriesName.ifBlank { chapter.chapterTitle },
                    subtitle = chapter.chapterTitle,
                    format = null,
                    status = chapter.status,
                    progressFraction = progress,
                    totalBytes = chapter.totalBytes,
                )
            }

            val opdsItems = opdsTasks.map { task ->
                SourceDownloadItem(
                    id = task.id,
                    kind = SourceDownloadKind.OPDS_ACQUISITION,
                    sourceId = ContentSourceIds.opds(task.catalogId),
                    sourceName = opdsNames[task.catalogId] ?: "OPDS",
                    title = task.entry.title,
                    subtitle = task.acquisition.formatLabel,
                    format = task.format,
                    status = task.status,
                    progressFraction = task.progressFraction,
                    localComicId = task.localComicId,
                    acquisitionHref = task.acquisition.href,
                    errorMessage = task.errorMessage,
                    updatedAtEpochMs = task.updatedAtEpochMs,
                )
            }

            opdsItems + kavitaItems
        }

    override suspend fun enqueueOpdsDownload(
        catalogId: String,
        entry: OpdsEntry,
        acquisition: OpdsAcquisition,
    ): Result<String> = opdsDownloadManager.enqueue(
        catalogId = catalogId,
        entry = entry,
        acquisition = acquisition,
    )

    override suspend fun cancelOpdsDownload(taskId: String) {
        opdsDownloadManager.cancel(taskId)
    }

    override suspend fun dismissOpdsDownload(taskId: String) {
        opdsDownloadManager.dismiss(taskId)
    }
}
