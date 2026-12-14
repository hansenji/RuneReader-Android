package dev.vikingsen.runereader.feature.home.impl.components

import dev.vikingsen.runereader.feature.home.impl.resources.*

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.vikingsen.runereader.core.model.Collection
import dev.vikingsen.runereader.core.model.ContentFormat
import dev.vikingsen.runereader.core.model.DownloadStatus
import dev.vikingsen.runereader.core.model.KavitaImage
import dev.vikingsen.runereader.core.model.LocalComic
import dev.vikingsen.runereader.core.model.ReadingList
import dev.vikingsen.runereader.core.model.Series
import okio.Path.Companion.toPath

private val OfflinePinGreen = Color(0xFF4ADE80)
private val BadgeScrim = Color(0x99000000)
private val FormatBadgeScrim = Color(0xB3000000)
private val ProgressTrackColor = Color(0x66000000)

@Composable
internal fun SeriesComicCard(
    series: Series,
    isDownloaded: Boolean,
    onClick: () -> Unit,
    onQuickLaunch: (() -> Unit)? = null,
    isQuickLaunching: Boolean = false,
    serverLabel: String? = null,
    modifier: Modifier = Modifier,
) {
    val totalPages = series.pages
    val pagesRead = series.pagesRead.coerceIn(0, totalPages.coerceAtLeast(0))
    val isCompleted = totalPages > 0 && pagesRead >= totalPages
    val progressFraction = if (totalPages > 0 && pagesRead > 0 && !isCompleted) {
        (pagesRead.toFloat() / totalPages.toFloat()).coerceIn(0f, 1f)
    } else {
        null
    }
    val unreadBadgeCount = if (totalPages > 0 && !isCompleted) {
        (totalPages - pagesRead).takeIf { it > 0 }
    } else {
        null
    }
    val formatLabel = when (series.format) {
        ContentFormat.EPUB -> stringResource(Res.string.card_format_epub)
        ContentFormat.PDF -> stringResource(Res.string.card_format_pdf)
        else -> null
    }
    val subtitle = when {
        totalPages > 0 && pagesRead > 0 -> pluralStringResource(Res.plurals.card_progress_pages, totalPages, pagesRead, totalPages)
        totalPages > 0 -> pluralStringResource(Res.plurals.card_total_pages, totalPages, totalPages)
        else -> series.libraryName.orEmpty()
    }

    ComicCard(
        title = series.name,
        subtitle = subtitle,
        imageModel = KavitaImage.SeriesCover(series.id, series.serverId),
        isCompleted = isCompleted,
        badgeCount = unreadBadgeCount,
        isDownloaded = isDownloaded || series.downloadStatus == DownloadStatus.DOWNLOADED,
        progressFraction = progressFraction,
        formatBadgeText = formatLabel,
        serverLabel = serverLabel,
        onClick = onClick,
        onQuickLaunch = if (series.format.isComicReadable) onQuickLaunch else null,
        isQuickLaunching = isQuickLaunching,
        modifier = modifier,
    )
}

@Composable
internal fun LocalComicCard(
    comic: LocalComic,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sourceLabel: String? = null,
) {
    val totalPages = comic.pageCount
    val currentPage = comic.currentPage.coerceAtLeast(0)
    val isCompleted = totalPages > 1 && currentPage >= totalPages - 1
    val progressFraction = if (totalPages > 1 && currentPage > 0 && !isCompleted) {
        ((currentPage + 1).toFloat() / totalPages.toFloat()).coerceIn(0f, 1f)
    } else {
        null
    }
    val subtitle = if (currentPage > 0 && totalPages > 0) {
        stringResource(Res.string.card_page_of_total, (currentPage + 1).coerceAtMost(totalPages), totalPages)
    } else {
        pluralStringResource(Res.plurals.card_total_pages, totalPages, totalPages)
    }

    ComicCard(
        title = comic.title,
        subtitle = subtitle,
        imageModel = comic.coverCachePath?.toPath(),
        isCompleted = isCompleted,
        badgeCount = null,
        isDownloaded = true,
        progressFraction = progressFraction,
        formatBadgeText = null,
        serverLabel = sourceLabel,
        onClick = onClick,
        modifier = modifier,
    )
}

@Composable
internal fun CollectionCard(
    collection: Collection,
    onClick: () -> Unit,
    serverLabel: String? = null,
    modifier: Modifier = Modifier,
) {
    ComicCard(
        title = collection.title,
        subtitle = stringResource(Res.string.card_collection_series_count, collection.seriesCount),
        imageModel = KavitaImage.CollectionCover(collection.id, collection.serverId),
        isCompleted = false,
        badgeCount = collection.seriesCount.takeIf { it > 0 },
        isDownloaded = false,
        progressFraction = null,
        formatBadgeText = null,
        serverLabel = serverLabel,
        onClick = onClick,
        modifier = modifier,
    )
}

@Composable
internal fun ReadingListCard(
    readingList: ReadingList,
    onClick: () -> Unit,
    serverLabel: String? = null,
    modifier: Modifier = Modifier,
) {
    ComicCard(
        title = readingList.title,
        subtitle = pluralStringResource(Res.plurals.card_reading_list_item_count, readingList.itemCount, readingList.itemCount),
        imageModel = KavitaImage.ReadingListCover(readingList.id, readingList.serverId),
        isCompleted = false,
        badgeCount = readingList.itemCount.takeIf { it > 0 },
        isDownloaded = false,
        progressFraction = null,
        formatBadgeText = null,
        serverLabel = serverLabel,
        onClick = onClick,
        modifier = modifier,
    )
}

@Composable
internal fun ComicCard(
    title: String,
    subtitle: String,
    imageModel: Any?,
    isCompleted: Boolean,
    badgeCount: Int?,
    isDownloaded: Boolean,
    progressFraction: Float?,
    formatBadgeText: String?,
    onClick: () -> Unit,
    serverLabel: String? = null,
    onQuickLaunch: (() -> Unit)? = null,
    isQuickLaunching: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val cardShape = RoundedCornerShape(16.dp)
    var isImageLoaded by remember(imageModel) { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = modifier.width(136.dp),
        shape = cardShape,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)),
            ) {
            if (!isImageLoaded || imageModel == null) {
                FallbackCoverArt(title = title)
            }

            if (imageModel != null) {
                AsyncImage(
                    model = imageModel,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    onSuccess = { isImageLoaded = true },
                    onError = { isImageLoaded = false },
                    onLoading = { isImageLoaded = false },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (isCompleted) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(BadgeScrim),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = stringResource(Res.string.card_completed_cd),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            } else if (badgeCount != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                ) {
                    Text(
                        text = badgeCount.toString(),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }

            if (isDownloaded) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(BadgeScrim),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.OfflinePin,
                        contentDescription = stringResource(Res.string.card_downloaded_cd),
                        tint = OfflinePinGreen,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (onQuickLaunch != null) {
                val quickLaunchCd = stringResource(Res.string.card_quick_launch_cd, title)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(
                            end = 2.dp,
                            bottom = if (progressFraction != null) 6.dp else 2.dp,
                        )
                        .size(48.dp)
                        .clip(CircleShape)
                        .semantics {
                            contentDescription = quickLaunchCd
                            role = Role.Button
                        }
                        .clickable(
                            enabled = !isQuickLaunching,
                            onClick = onQuickLaunch,
                        ),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        shadowElevation = 4.dp,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isQuickLaunching) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            } else if (formatBadgeText != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = FormatBadgeScrim,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(
                            end = 8.dp,
                            bottom = if (progressFraction != null) 10.dp else 8.dp,
                        ),
                ) {
                    Text(
                        text = formatBadgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }

            if (progressFraction != null) {
                LinearProgressIndicator(
                    progress = { progressFraction },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(4.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = ProgressTrackColor,
                    strokeCap = StrokeCap.Butt,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
            }
        }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!serverLabel.isNullOrBlank()) {
                    Text(
                        text = serverLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun FallbackCoverArt(
    title: String,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val initial = title.trim().firstOrNull()?.uppercaseChar()?.toString().orEmpty()

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val brush = Brush.linearGradient(
                    colors = listOf(primary, secondary),
                    start = Offset.Zero,
                    end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
                )
                onDrawBehind {
                    drawRect(brush)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (initial.isNotEmpty()) {
            Text(
                text = initial,
                fontSize = 42.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
        }
    }
}
