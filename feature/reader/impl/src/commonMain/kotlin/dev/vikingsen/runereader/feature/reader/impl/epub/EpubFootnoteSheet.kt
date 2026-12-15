package dev.vikingsen.runereader.feature.reader.impl.epub

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.vikingsen.runereader.core.epub.EpubBlock
import dev.vikingsen.runereader.feature.reader.impl.EpubFootnoteState
import dev.vikingsen.runereader.feature.reader.impl.resources.Res
import dev.vikingsen.runereader.feature.reader.impl.resources.epub_footnote_title
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EpubFootnoteSheet(
    footnote: EpubFootnoteState,
    styleConfig: EpubStyleConfig,
    onLinkClick: (href: String, isFootnoteRef: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val palette = styleConfig.palette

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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(Res.string.epub_footnote_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = palette.text,
            )
            HorizontalDivider(color = palette.divider)

            footnote.blocks.forEach { block ->
                FootnoteBlockItem(
                    block = block,
                    styleConfig = styleConfig,
                    onLinkClick = onLinkClick,
                )
            }
        }
    }
}

@Composable
private fun FootnoteBlockItem(
    block: EpubBlock,
    styleConfig: EpubStyleConfig,
    onLinkClick: (href: String, isFootnoteRef: Boolean) -> Unit,
) {
    when (block) {
        is EpubBlock.Paragraph -> {
            val baseFontSizeSp = (styleConfig.fontSizeSp - 2).coerceAtLeast(12)
            val (annotated, links) = remember(block.inlines, styleConfig.palette, baseFontSizeSp) {
                EpubPaginator.buildAnnotatedText(
                    inlines = block.inlines,
                    palette = styleConfig.palette,
                    baseFontSizeSp = baseFontSizeSp,
                )
            }
            EpubInteractiveText(
                text = annotated,
                style = styleConfig.textStyleFor(EpubSliceStyle.PARAGRAPH),
                linkTargets = links,
                onLinkClick = onLinkClick,
            )
        }
        is EpubBlock.Heading -> {
            val (annotated, links) = remember(block.inlines, styleConfig.palette, styleConfig.fontSizeSp) {
                EpubPaginator.buildAnnotatedText(
                    inlines = block.inlines,
                    palette = styleConfig.palette,
                    baseFontSizeSp = styleConfig.fontSizeSp,
                )
            }
            EpubInteractiveText(
                text = annotated,
                style = styleConfig.textStyleFor(EpubSliceStyle.HEADING_4),
                linkTargets = links,
                onLinkClick = onLinkClick,
            )
        }
        is EpubBlock.Blockquote -> {
            block.blocks.forEach { child ->
                FootnoteBlockItem(
                    block = child,
                    styleConfig = styleConfig,
                    onLinkClick = onLinkClick,
                )
            }
        }
        is EpubBlock.ListBlock -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                block.items.forEachIndexed { idx, itemInlines ->
                    val prefix = if (block.ordered) "${idx + 1}. " else "• "
                    val baseFontSizeSp = (styleConfig.fontSizeSp - 2).coerceAtLeast(12)
                    val (annotated, links) = remember(itemInlines, prefix, styleConfig.palette, baseFontSizeSp) {
                        EpubPaginator.buildAnnotatedText(
                            inlines = listOf(dev.vikingsen.runereader.core.epub.EpubInline.Text(prefix)) + itemInlines,
                            palette = styleConfig.palette,
                            baseFontSizeSp = baseFontSizeSp,
                        )
                    }
                    EpubInteractiveText(
                        text = annotated,
                        style = styleConfig.textStyleFor(EpubSliceStyle.LIST_ITEM),
                        linkTargets = links,
                        onLinkClick = onLinkClick,
                    )
                }
            }
        }
        is EpubBlock.CodeBlock -> {
            Text(
                text = block.text,
                style = styleConfig.textStyleFor(EpubSliceStyle.CODE),
            )
        }
        is EpubBlock.HorizontalRule -> {
            HorizontalDivider(color = styleConfig.palette.divider)
        }
        is EpubBlock.ImageBlock -> {
            val label = block.caption ?: block.alt
            if (!label.isNullOrBlank()) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = styleConfig.palette.secondary,
                )
            }
        }
    }
}
