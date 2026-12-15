package dev.vikingsen.runereader.feature.reader.impl.epub

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.vikingsen.runereader.core.epub.EpubBook
import dev.vikingsen.runereader.core.epub.EpubTocEntry
import dev.vikingsen.runereader.feature.reader.impl.resources.Res
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_chapter_fallback
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_toc_empty
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_toc_title
import org.jetbrains.compose.resources.stringResource

private data class FlatTocItem(
    val title: String,
    val spineIndex: Int,
    val fragment: String?,
    val depth: Int,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EpubTocSheet(
    book: EpubBook,
    currentSpineIndex: Int,
    palette: EpubThemePalette,
    onSelectEntry: (spineIndex: Int, anchorId: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val flatItems = remember(book.toc, book.spine) {
        val result = mutableListOf<FlatTocItem>()
        fun flatten(entries: List<EpubTocEntry>, depth: Int) {
            for (entry in entries) {
                val resolvedSpine = entry.spineIndex ?: book.spine.indexOfFirst {
                    it.href.trimStart('/') == entry.href.trimStart('/')
                }.takeIf { it >= 0 }
                if (resolvedSpine != null) {
                    result += FlatTocItem(
                        title = entry.title,
                        spineIndex = resolvedSpine,
                        fragment = entry.fragment,
                        depth = depth,
                    )
                }
                if (entry.children.isNotEmpty()) {
                    flatten(entry.children, depth + 1)
                }
            }
        }
        flatten(book.toc, 0)
        if (result.isEmpty() && book.spine.isNotEmpty()) {
            book.spine.forEachIndexed { index, item ->
                result += FlatTocItem(
                    title = item.title?.takeIf { it.isNotBlank() } ?: "",
                    spineIndex = index,
                    fragment = null,
                    depth = 0,
                )
            }
        }
        result
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.surface,
        contentColor = palette.text,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(modifier = Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .background(
                            color = palette.divider,
                            shape = RoundedCornerShape(50),
                        )
                        .height(4.dp)
                        .fillMaxWidth(0.12f),
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Text(
                text = stringResource(Res.string.epub_toc_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = palette.text,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            HorizontalDivider(color = palette.divider)

            if (flatItems.isEmpty()) {
                Text(
                    text = stringResource(Res.string.epub_toc_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.secondary,
                    modifier = Modifier.padding(20.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(
                        items = flatItems,
                        key = { "${it.spineIndex}_${it.fragment.orEmpty()}_${it.title}_${it.depth}" },
                        contentType = { "toc_entry" },
                    ) { item ->
                        val isSelected = item.spineIndex == currentSpineIndex
                        val label = item.title.ifBlank {
                            stringResource(Res.string.epub_chapter_fallback, item.spineIndex + 1)
                        }
                        val indentDp = (20 + item.depth.coerceAtMost(4) * 16).dp
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 2.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isSelected) palette.link.copy(alpha = 0.14f) else palette.surface,
                                )
                                .clickable { onSelectEntry(item.spineIndex, item.fragment) }
                                .padding(start = indentDp - 12.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isSelected) palette.link else palette.text,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
