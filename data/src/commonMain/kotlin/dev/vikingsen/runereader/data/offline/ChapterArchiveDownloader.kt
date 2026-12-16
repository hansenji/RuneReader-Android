package dev.vikingsen.runereader.data.offline

import dev.vikingsen.runereader.core.archive.ArchivePageExtractor
import dev.vikingsen.runereader.core.archive.PdfPageRenderer
import dev.vikingsen.runereader.core.database.dao.OfflineCacheDao
import dev.vikingsen.runereader.core.epub.EpubDocumentParser
import dev.vikingsen.runereader.core.network.KavitaHttpException
import dev.vikingsen.runereader.core.network.KavitaRemoteDataSource
import dev.vikingsen.runereader.core.network.UnauthenticatedException
import kotlinx.coroutines.CancellationException
import okio.IOException
import kotlin.time.Clock

class EpubDownloadForbiddenException(
    message: String = DEFAULT_MESSAGE,
    cause: Throwable? = null,
) : Exception(message, cause) {
    companion object {
        const val DEFAULT_MESSAGE: String =
            "Download permission is required on your Kavita server to read EPUB books."
    }
}

internal enum class ChapterArchiveDownloadOutcome {
    DOWNLOADED,
    FALLBACK_TO_PAGES,
    STOPPED,
}

/** Errors worth retrying later: network problems, server errors and rate limiting. */
internal fun Throwable.isTransientDownloadError(): Boolean =
    this is IOException || (this is KavitaHttpException && (statusCode in 500..599 || statusCode == 429))

internal class ChapterArchiveDownloader(
    private val offlineCacheDao: OfflineCacheDao,
    private val remoteDataSource: KavitaRemoteDataSource,
    private val archiveExtractor: ArchivePageExtractor,
    private val storageHelper: OfflineStorageHelper,
    private val pdfPageRenderer: PdfPageRenderer? = null,
    private val epubParser: EpubDocumentParser? = null,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    suspend fun downloadChapterCbz(
        serverId: String,
        chapterId: Int,
        seriesId: Int,
        volumeId: Int,
        isPinned: Boolean,
        canContinue: () -> Boolean = { true },
        onProgress: (suspend (downloadedBytes: Long, totalBytes: Long?) -> Unit)? = null,
    ): ChapterArchiveDownloadOutcome {
        return try {
            storageHelper.withChapterLock(serverId, chapterId) {
                val existing = offlineCacheDao.getChapterArchive(serverId, chapterId)
                if (existing != null && storageHelper.exists(existing.filePath)) {
                    if (isPinned && !existing.isPinned) {
                        offlineCacheDao.promoteChapterArchiveToPinned(serverId, chapterId)
                    } else if (!existing.isPinned) {
                        offlineCacheDao.touchChapterArchive(serverId, chapterId, clock())
                    }
                    return@withChapterLock ChapterArchiveDownloadOutcome.DOWNLOADED
                }

                if (!isPinned && !storageHelper.hasSufficientFreeSpace()) {
                    storageHelper.evictUnpinnedToLimit()
                    if (!storageHelper.hasSufficientFreeSpace()) {
                        return@withChapterLock ChapterArchiveDownloadOutcome.STOPPED
                    }
                }

                val headerBytes = ByteArray(2)
                var headerCount = 0
                var bytesSinceSpaceCheck = 0L
                var downloadedBytes = 0L
                var expectedTotalBytes: Long? = null

                val archivePath = storageHelper.writeChapterArchive(serverId, chapterId) { sink ->
                    val chunkHandler: suspend (ByteArray, Int) -> Unit = { chunk, length ->
                        if (!canContinue()) {
                            throw StreamInterruptedException()
                        }
                        if (headerCount < 2) {
                            val toCopy = minOf(2 - headerCount, length)
                            System.arraycopy(chunk, 0, headerBytes, headerCount, toCopy)
                            headerCount += toCopy
                            if (headerCount == 2 && !isZipHeader(headerBytes)) {
                                throw NotCbzArchiveException()
                            }
                        }
                        if (!isPinned) {
                            bytesSinceSpaceCheck += length
                            if (bytesSinceSpaceCheck >= SPACE_CHECK_INTERVAL_BYTES) {
                                bytesSinceSpaceCheck = 0L
                                if (!storageHelper.hasSufficientFreeSpace(length.toLong())) {
                                    throw InsufficientDiskSpaceException()
                                }
                            }
                        }
                        sink.write(chunk, 0, length)
                        downloadedBytes += length
                        if (onProgress != null) {
                            onProgress(downloadedBytes, expectedTotalBytes)
                        }
                    }

                    if (onProgress != null) {
                        remoteDataSource.downloadChapterArchive(
                            serverId = serverId,
                            chapterId = chapterId,
                            onContentLength = { expectedTotalBytes = it },
                            onChunk = chunkHandler,
                        )
                    } else {
                        remoteDataSource.downloadChapterArchive(serverId, chapterId, chunkHandler)
                    }
                }

                if (headerCount < 2 || !isZipHeader(headerBytes)) {
                    storageHelper.deleteFile(archivePath)
                    return@withChapterLock ChapterArchiveDownloadOutcome.FALLBACK_TO_PAGES
                }

                val entries = archiveExtractor.listPages(archivePath.toString()).getOrNull()
                if (entries.isNullOrEmpty()) {
                    storageHelper.deleteFile(archivePath)
                    return@withChapterLock ChapterArchiveDownloadOutcome.FALLBACK_TO_PAGES
                }

                storageHelper.upsertChapterArchiveRecord(
                    serverId = serverId,
                    chapterId = chapterId,
                    seriesId = seriesId,
                    volumeId = volumeId,
                    path = archivePath,
                    pageCount = entries.size,
                    isPinned = isPinned,
                )
                if (!isPinned) {
                    storageHelper.evictUnpinnedToLimit()
                }
                ChapterArchiveDownloadOutcome.DOWNLOADED
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: UnauthenticatedException) {
            throw e
        } catch (_: StreamInterruptedException) {
            ChapterArchiveDownloadOutcome.STOPPED
        } catch (_: NotCbzArchiveException) {
            ChapterArchiveDownloadOutcome.FALLBACK_TO_PAGES
        } catch (_: InsufficientDiskSpaceException) {
            storageHelper.evictUnpinnedToLimit()
            ChapterArchiveDownloadOutcome.STOPPED
        } catch (e: KavitaHttpException) {
            if (e.statusCode in FALLBACK_HTTP_STATUSES) {
                ChapterArchiveDownloadOutcome.FALLBACK_TO_PAGES
            } else if (!isPinned && !storageHelper.hasSufficientFreeSpace()) {
                ChapterArchiveDownloadOutcome.STOPPED
            } else {
                ChapterArchiveDownloadOutcome.FALLBACK_TO_PAGES
            }
        } catch (_: Throwable) {
            if (!isPinned && !storageHelper.hasSufficientFreeSpace()) {
                ChapterArchiveDownloadOutcome.STOPPED
            } else {
                ChapterArchiveDownloadOutcome.FALLBACK_TO_PAGES
            }
        }
    }

    suspend fun downloadChapterPdf(
        serverId: String,
        chapterId: Int,
        seriesId: Int,
        volumeId: Int,
        isPinned: Boolean,
        rethrowTransientErrors: Boolean = false,
        canContinue: () -> Boolean = { true },
        onProgress: (suspend (downloadedBytes: Long, totalBytes: Long?) -> Unit)? = null,
    ): ChapterArchiveDownloadOutcome {
        return try {
            storageHelper.withChapterLock(serverId, chapterId) {
                val existing = offlineCacheDao.getChapterArchive(serverId, chapterId)
                if (existing != null && storageHelper.exists(existing.filePath) &&
                    (pdfPageRenderer?.isPdf(existing.filePath) ?: existing.filePath.endsWith(".pdf", ignoreCase = true))
                ) {
                    if (isPinned && !existing.isPinned) {
                        offlineCacheDao.promoteChapterArchiveToPinned(serverId, chapterId)
                    } else if (!existing.isPinned) {
                        offlineCacheDao.touchChapterArchive(serverId, chapterId, clock())
                    }
                    return@withChapterLock ChapterArchiveDownloadOutcome.DOWNLOADED
                }

                if (!isPinned && !storageHelper.hasSufficientFreeSpace()) {
                    storageHelper.evictUnpinnedToLimit()
                    if (!storageHelper.hasSufficientFreeSpace()) {
                        return@withChapterLock ChapterArchiveDownloadOutcome.STOPPED
                    }
                }

                val headerBytes = ByteArray(5)
                var headerCount = 0
                var bytesSinceSpaceCheck = 0L
                var downloadedBytes = 0L
                var expectedTotalBytes: Long? = null

                val pdfPath = storageHelper.writeChapterPdf(serverId, chapterId) { sink ->
                    val chunkHandler: suspend (ByteArray, Int) -> Unit = { chunk, length ->
                        if (!canContinue()) {
                            throw StreamInterruptedException()
                        }
                        if (headerCount < 5) {
                            val toCopy = minOf(5 - headerCount, length)
                            System.arraycopy(chunk, 0, headerBytes, headerCount, toCopy)
                            headerCount += toCopy
                            if (headerCount == 5 && !PdfPageRenderer.isPdfHeader(headerBytes, headerCount)) {
                                throw NotPdfDocumentException()
                            }
                        }
                        if (!isPinned) {
                            bytesSinceSpaceCheck += length
                            if (bytesSinceSpaceCheck >= SPACE_CHECK_INTERVAL_BYTES) {
                                bytesSinceSpaceCheck = 0L
                                if (!storageHelper.hasSufficientFreeSpace(length.toLong())) {
                                    throw InsufficientDiskSpaceException()
                                }
                            }
                        }
                        sink.write(chunk, 0, length)
                        downloadedBytes += length
                        if (onProgress != null) {
                            onProgress(downloadedBytes, expectedTotalBytes)
                        }
                    }

                    remoteDataSource.downloadChapterPdf(
                        serverId = serverId,
                        chapterId = chapterId,
                        onContentLength = { expectedTotalBytes = it },
                        onChunk = chunkHandler,
                    )
                }

                if (headerCount < 5 || !PdfPageRenderer.isPdfHeader(headerBytes, headerCount)) {
                    storageHelper.deleteFile(pdfPath)
                    return@withChapterLock ChapterArchiveDownloadOutcome.FALLBACK_TO_PAGES
                }

                val pageCount = pdfPageRenderer?.getPageCount(pdfPath.toString())?.getOrNull() ?: 1
                if (pageCount <= 0) {
                    storageHelper.deleteFile(pdfPath)
                    return@withChapterLock ChapterArchiveDownloadOutcome.FALLBACK_TO_PAGES
                }

                storageHelper.upsertChapterArchiveRecord(
                    serverId = serverId,
                    chapterId = chapterId,
                    seriesId = seriesId,
                    volumeId = volumeId,
                    path = pdfPath,
                    pageCount = pageCount,
                    isPinned = isPinned,
                )
                if (!isPinned) {
                    storageHelper.evictUnpinnedToLimit()
                }
                ChapterArchiveDownloadOutcome.DOWNLOADED
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: UnauthenticatedException) {
            throw e
        } catch (_: StreamInterruptedException) {
            ChapterArchiveDownloadOutcome.STOPPED
        } catch (_: NotPdfDocumentException) {
            ChapterArchiveDownloadOutcome.FALLBACK_TO_PAGES
        } catch (_: InsufficientDiskSpaceException) {
            storageHelper.evictUnpinnedToLimit()
            ChapterArchiveDownloadOutcome.STOPPED
        } catch (e: Throwable) {
            if (rethrowTransientErrors && e.isTransientDownloadError()) {
                throw e
            } else if (!isPinned && !storageHelper.hasSufficientFreeSpace()) {
                ChapterArchiveDownloadOutcome.STOPPED
            } else {
                ChapterArchiveDownloadOutcome.FALLBACK_TO_PAGES
            }
        }
    }

    suspend fun downloadChapterEpub(
        serverId: String,
        chapterId: Int,
        seriesId: Int,
        volumeId: Int,
        isPinned: Boolean,
        rethrowTransientErrors: Boolean = false,
        canContinue: () -> Boolean = { true },
        onProgress: (suspend (downloadedBytes: Long, totalBytes: Long?) -> Unit)? = null,
    ): ChapterArchiveDownloadOutcome {
        return try {
            storageHelper.withChapterLock(serverId, chapterId) {
                val existing = offlineCacheDao.getChapterArchive(serverId, chapterId)
                if (existing != null &&
                    storageHelper.exists(existing.filePath) &&
                    existing.filePath.endsWith(".epub", ignoreCase = true)
                ) {
                    if (isPinned && !existing.isPinned) {
                        offlineCacheDao.promoteChapterArchiveToPinned(serverId, chapterId)
                    } else if (!existing.isPinned) {
                        offlineCacheDao.touchChapterArchive(serverId, chapterId, clock())
                    }
                    return@withChapterLock ChapterArchiveDownloadOutcome.DOWNLOADED
                }

                if (!isPinned && !storageHelper.hasSufficientFreeSpace()) {
                    storageHelper.evictUnpinnedToLimit()
                    if (!storageHelper.hasSufficientFreeSpace()) {
                        return@withChapterLock ChapterArchiveDownloadOutcome.STOPPED
                    }
                }

                val headerBytes = ByteArray(2)
                var headerCount = 0
                var bytesSinceSpaceCheck = 0L
                var downloadedBytes = 0L
                var expectedTotalBytes: Long? = null

                val epubPath = storageHelper.writeChapterEpub(serverId, chapterId) { sink ->
                    val chunkHandler: suspend (ByteArray, Int) -> Unit = { chunk, length ->
                        if (!canContinue()) {
                            throw StreamInterruptedException()
                        }
                        if (headerCount < 2) {
                            val toCopy = minOf(2 - headerCount, length)
                            System.arraycopy(chunk, 0, headerBytes, headerCount, toCopy)
                            headerCount += toCopy
                            if (headerCount == 2 && !isZipHeader(headerBytes)) {
                                throw NotEpubDocumentException()
                            }
                        }
                        if (!isPinned) {
                            bytesSinceSpaceCheck += length
                            if (bytesSinceSpaceCheck >= SPACE_CHECK_INTERVAL_BYTES) {
                                bytesSinceSpaceCheck = 0L
                                if (!storageHelper.hasSufficientFreeSpace(length.toLong())) {
                                    throw InsufficientDiskSpaceException()
                                }
                            }
                        }
                        sink.write(chunk, 0, length)
                        downloadedBytes += length
                        if (onProgress != null) {
                            onProgress(downloadedBytes, expectedTotalBytes)
                        }
                    }

                    if (onProgress != null) {
                        remoteDataSource.downloadChapterArchive(
                            serverId = serverId,
                            chapterId = chapterId,
                            onContentLength = { expectedTotalBytes = it },
                            onChunk = chunkHandler,
                        )
                    } else {
                        remoteDataSource.downloadChapterArchive(serverId, chapterId, chunkHandler)
                    }
                }

                if (headerCount < 2 || !isZipHeader(headerBytes)) {
                    storageHelper.deleteFile(epubPath)
                    return@withChapterLock ChapterArchiveDownloadOutcome.FALLBACK_TO_PAGES
                }

                val spineCount = if (epubParser != null) {
                    val book = epubParser.parseBook(epubPath.toString()).getOrNull()
                    if (book == null || book.spine.isEmpty()) {
                        storageHelper.deleteFile(epubPath)
                        return@withChapterLock ChapterArchiveDownloadOutcome.FALLBACK_TO_PAGES
                    }
                    book.spine.size
                } else {
                    1
                }

                storageHelper.upsertChapterArchiveRecord(
                    serverId = serverId,
                    chapterId = chapterId,
                    seriesId = seriesId,
                    volumeId = volumeId,
                    path = epubPath,
                    pageCount = spineCount,
                    isPinned = isPinned,
                )
                if (!isPinned) {
                    storageHelper.evictUnpinnedToLimit()
                }
                ChapterArchiveDownloadOutcome.DOWNLOADED
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: UnauthenticatedException) {
            throw e
        } catch (e: EpubDownloadForbiddenException) {
            throw e
        } catch (e: KavitaHttpException) {
            if (e.statusCode == 403) {
                throw EpubDownloadForbiddenException(cause = e)
            } else if (rethrowTransientErrors && e.isTransientDownloadError()) {
                throw e
            } else if (!isPinned && !storageHelper.hasSufficientFreeSpace()) {
                ChapterArchiveDownloadOutcome.STOPPED
            } else {
                ChapterArchiveDownloadOutcome.FALLBACK_TO_PAGES
            }
        } catch (_: StreamInterruptedException) {
            ChapterArchiveDownloadOutcome.STOPPED
        } catch (_: NotEpubDocumentException) {
            ChapterArchiveDownloadOutcome.FALLBACK_TO_PAGES
        } catch (_: InsufficientDiskSpaceException) {
            storageHelper.evictUnpinnedToLimit()
            ChapterArchiveDownloadOutcome.STOPPED
        } catch (e: Throwable) {
            if (rethrowTransientErrors && e.isTransientDownloadError()) {
                throw e
            } else if (!isPinned && !storageHelper.hasSufficientFreeSpace()) {
                ChapterArchiveDownloadOutcome.STOPPED
            } else {
                ChapterArchiveDownloadOutcome.FALLBACK_TO_PAGES
            }
        }
    }

    private class NotCbzArchiveException : Exception()
    private class NotPdfDocumentException : Exception()
    private class NotEpubDocumentException : Exception()
    private class InsufficientDiskSpaceException : Exception()
    private class StreamInterruptedException : Exception()

    companion object {
        private const val SPACE_CHECK_INTERVAL_BYTES = 1024L * 1024L
        private val FALLBACK_HTTP_STATUSES = setOf(401, 403, 404, 405, 501)

        internal fun isZipHeader(bytes: ByteArray): Boolean =
            bytes.size >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()
    }
}
