package dev.vikingsen.runereader.feature.reader.impl

import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.KavitaImage
import dev.vikingsen.runereader.core.model.PageSource
import dev.vikingsen.runereader.core.model.ReaderChapterInfo
import okio.Path.Companion.toPath

internal fun PageSource.toCoilModel(): Any = when (this) {
    is PageSource.LocalFile -> filePath.toPath()
    is PageSource.KavitaStream -> KavitaImage.ReaderPage(chapterId = chapterId, page = pageNumber, serverId = serverId)
    is PageSource.LocalCbzArchive -> this
    is PageSource.PdfPage -> this
}

internal fun resolveScrubberPreviewModel(
    chapterInfo: ReaderChapterInfo,
    pageIndex: Int,
    resolvedPages: Map<Int, PageSource>,
): Any? = if (chapterInfo.isLocal || chapterInfo.format == ContentFormat.PDF) {
    resolvedPages[pageIndex]?.toCoilModel()
} else {
    KavitaImage.ReaderThumbnail(chapterId = chapterInfo.chapterId, page = pageIndex, serverId = chapterInfo.serverId)
}
