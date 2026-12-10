package dev.vikingsen.runereader.feature.reader.impl.epub

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.vikingsen.runereader.core.epub.EpubBlock
import dev.vikingsen.runereader.core.epub.EpubChapterContent
import dev.vikingsen.runereader.core.epub.EpubInline
import dev.vikingsen.runereader.core.epub.EpubTextStyle
import dev.vikingsen.runereader.core.model.DoublePageMode
import dev.vikingsen.runereader.core.model.EpubFontFamily
import dev.vikingsen.runereader.core.model.EpubTextAlign
import kotlin.math.ceil
import kotlin.math.roundToInt

@Immutable
internal data class EpubStyleConfig(
    val fontFamily: EpubFontFamily,
    val fontSizeSp: Int,
    val lineHeightMultiplier: Float,
    val textAlign: EpubTextAlign,
    val palette: EpubThemePalette,
    val density: Float = 1f,
) {
    fun textStyleFor(sliceStyle: EpubSliceStyle, isIndented: Boolean = false): TextStyle {
        val baseFont = fontFamily.toComposeFontFamily()
        val baseSize = fontSizeSp.toFloat()
        val align = textAlign.toComposeTextAlign()
        val indent = if (isIndented && sliceStyle == EpubSliceStyle.PARAGRAPH) {
            TextIndent(firstLine = (baseSize * 1.4f).sp)
        } else {
            TextIndent.None
        }

        return when (sliceStyle) {
            EpubSliceStyle.HEADING_1 -> TextStyle(
                fontFamily = baseFont,
                fontSize = (baseSize * 1.5f).sp,
                lineHeight = (baseSize * 1.5f * 1.25f).sp,
                fontWeight = FontWeight.Bold,
                color = palette.text,
                textAlign = TextAlign.Start,
            )
            EpubSliceStyle.HEADING_2 -> TextStyle(
                fontFamily = baseFont,
                fontSize = (baseSize * 1.32f).sp,
                lineHeight = (baseSize * 1.32f * 1.28f).sp,
                fontWeight = FontWeight.Bold,
                color = palette.text,
                textAlign = TextAlign.Start,
            )
            EpubSliceStyle.HEADING_3 -> TextStyle(
                fontFamily = baseFont,
                fontSize = (baseSize * 1.18f).sp,
                lineHeight = (baseSize * 1.18f * 1.3f).sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.text,
                textAlign = TextAlign.Start,
            )
            EpubSliceStyle.HEADING_4 -> TextStyle(
                fontFamily = baseFont,
                fontSize = (baseSize * 1.06f).sp,
                lineHeight = (baseSize * 1.06f * 1.35f).sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.text,
                textAlign = TextAlign.Start,
            )
            EpubSliceStyle.PARAGRAPH -> TextStyle(
                fontFamily = baseFont,
                fontSize = baseSize.sp,
                lineHeight = (baseSize * lineHeightMultiplier).sp,
                color = palette.text,
                textAlign = align,
                textIndent = indent,
            )
            EpubSliceStyle.BLOCKQUOTE -> TextStyle(
                fontFamily = baseFont,
                fontSize = (baseSize * 0.95f).sp,
                lineHeight = (baseSize * 0.95f * lineHeightMultiplier).sp,
                fontStyle = FontStyle.Italic,
                color = palette.secondary,
                textAlign = TextAlign.Start,
            )
            EpubSliceStyle.LIST_ITEM -> TextStyle(
                fontFamily = baseFont,
                fontSize = baseSize.sp,
                lineHeight = (baseSize * lineHeightMultiplier).sp,
                color = palette.text,
                textAlign = TextAlign.Start,
            )
            EpubSliceStyle.CODE -> TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = (baseSize * 0.86f).sp,
                lineHeight = (baseSize * 0.86f * 1.4f).sp,
                color = palette.text,
                textAlign = TextAlign.Start,
            )
        }
    }

    fun spacingAfterDp(sliceStyle: EpubSliceStyle): Dp = when (sliceStyle) {
        EpubSliceStyle.HEADING_1 -> 14.dp
        EpubSliceStyle.HEADING_2 -> 12.dp
        EpubSliceStyle.HEADING_3, EpubSliceStyle.HEADING_4 -> 10.dp
        EpubSliceStyle.PARAGRAPH -> 10.dp
        EpubSliceStyle.BLOCKQUOTE -> 10.dp
        EpubSliceStyle.LIST_ITEM -> 6.dp
        EpubSliceStyle.CODE -> 12.dp
    }

    fun horizontalInsetDp(sliceStyle: EpubSliceStyle): Dp = when (sliceStyle) {
        EpubSliceStyle.BLOCKQUOTE -> 16.dp
        EpubSliceStyle.LIST_ITEM -> 14.dp
        EpubSliceStyle.CODE -> 12.dp
        else -> 0.dp
    }
}

internal enum class EpubSliceStyle {
    HEADING_1,
    HEADING_2,
    HEADING_3,
    HEADING_4,
    PARAGRAPH,
    BLOCKQUOTE,
    LIST_ITEM,
    CODE,
}

@Immutable
internal data class EpubLinkSpan(
    val start: Int,
    val end: Int,
    val href: String,
    val isFootnoteRef: Boolean,
)

@Immutable
internal sealed interface EpubPageSlice {
    val blockIndex: Int

    @Immutable
    data class TextSlice(
        override val blockIndex: Int,
        val startCharOffset: Int,
        val endCharOffset: Int,
        val text: AnnotatedString,
        val style: EpubSliceStyle,
        val linkTargets: List<EpubLinkSpan> = emptyList(),
        val isIndented: Boolean = false,
    ) : EpubPageSlice

    @Immutable
    data class ImageSlice(
        override val blockIndex: Int,
        val image: EpubBlock.ImageBlock,
    ) : EpubPageSlice

    @Immutable
    data class HorizontalRuleSlice(
        override val blockIndex: Int,
    ) : EpubPageSlice
}

@Immutable
internal data class EpubPage(
    val pageIndexInChapter: Int,
    val slices: List<EpubPageSlice>,
    val firstBlockIndex: Int,
    val firstCharOffset: Int,
)

@Immutable
internal sealed interface EpubSpread {
    val primaryPage: EpubPage

    @Immutable
    data class Single(
        val page: EpubPage,
    ) : EpubSpread {
        override val primaryPage: EpubPage = page
    }

    @Immutable
    data class Double(
        val leading: EpubPage,
        val trailing: EpubPage?,
    ) : EpubSpread {
        override val primaryPage: EpubPage = leading
    }
}

internal object EpubPaginator {
    internal const val LINK_TAG = "epub_link"

    fun buildAnnotatedText(
        inlines: List<EpubInline>,
        palette: EpubThemePalette,
        baseFontSizeSp: Int,
    ): Pair<AnnotatedString, List<EpubLinkSpan>> {
        val links = mutableListOf<EpubLinkSpan>()
        val annotated = buildAnnotatedString {
            appendInlines(
                inlines = inlines,
                palette = palette,
                baseFontSizeSp = baseFontSizeSp,
                links = links,
            )
        }
        return annotated to links
    }

    private fun AnnotatedString.Builder.appendInlines(
        inlines: List<EpubInline>,
        palette: EpubThemePalette,
        baseFontSizeSp: Int,
        links: MutableList<EpubLinkSpan>,
    ) {
        for (inline in inlines) {
            when (inline) {
                is EpubInline.Text -> append(inline.text)
                EpubInline.LineBreak -> append("\n")
                is EpubInline.InlineImage -> {
                    val alt = inline.alt?.takeIf { it.isNotBlank() }
                    if (alt != null) {
                        append("[$alt]")
                    }
                }
                is EpubInline.Styled -> {
                    val spanStyle = when (inline.style) {
                        EpubTextStyle.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
                        EpubTextStyle.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
                        EpubTextStyle.UNDERLINE -> SpanStyle(textDecoration = TextDecoration.Underline)
                        EpubTextStyle.STRIKETHROUGH -> SpanStyle(textDecoration = TextDecoration.LineThrough)
                        EpubTextStyle.CODE -> SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = palette.surfaceVariant.copy(alpha = 0.7f),
                        )
                        EpubTextStyle.SUPERSCRIPT -> SpanStyle(
                            baselineShift = BaselineShift.Superscript,
                            fontSize = (baseFontSizeSp * 0.72f).sp,
                        )
                        EpubTextStyle.SUBSCRIPT -> SpanStyle(
                            baselineShift = BaselineShift.Subscript,
                            fontSize = (baseFontSizeSp * 0.72f).sp,
                        )
                    }
                    pushStyle(spanStyle)
                    appendInlines(inline.children, palette, baseFontSizeSp, links)
                    pop()
                }
                is EpubInline.Link -> {
                    val start = length
                    val linkStyle = if (inline.isFootnoteRef) {
                        SpanStyle(
                            color = palette.link,
                            textDecoration = TextDecoration.Underline,
                            baselineShift = BaselineShift.Superscript,
                            fontSize = (baseFontSizeSp * 0.75f).sp,
                        )
                    } else {
                        SpanStyle(
                            color = palette.link,
                            textDecoration = TextDecoration.Underline,
                        )
                    }
                    pushStringAnnotation(tag = LINK_TAG, annotation = inline.href)
                    pushStyle(linkStyle)
                    appendInlines(inline.children, palette, baseFontSizeSp, links)
                    pop()
                    pop()
                    val end = length
                    if (end > start) {
                        links += EpubLinkSpan(
                            start = start,
                            end = end,
                            href = inline.href,
                            isFootnoteRef = inline.isFootnoteRef,
                        )
                    }
                }
            }
        }
    }

    fun paginate(
        chapter: EpubChapterContent,
        textMeasurer: TextMeasurer,
        pageWidthPx: Int,
        pageHeightPx: Int,
        styleConfig: EpubStyleConfig,
    ): List<EpubPage> {
        if (pageWidthPx <= 0 || pageHeightPx <= 0 || chapter.blocks.isEmpty()) {
            return listOf(
                EpubPage(
                    pageIndexInChapter = 0,
                    slices = emptyList(),
                    firstBlockIndex = 0,
                    firstCharOffset = 0,
                ),
            )
        }

        val density = styleConfig.density.coerceAtLeast(0.5f)
        val pages = mutableListOf<EpubPage>()
        var currentSlices = mutableListOf<EpubPageSlice>()
        var usedHeightPx = 0

        fun flushPage() {
            if (currentSlices.isEmpty()) return
            val first = currentSlices.first()
            val firstChar = (first as? EpubPageSlice.TextSlice)?.startCharOffset ?: 0
            pages += EpubPage(
                pageIndexInChapter = pages.size,
                slices = currentSlices,
                firstBlockIndex = first.blockIndex,
                firstCharOffset = firstChar,
            )
            currentSlices = mutableListOf()
            usedHeightPx = 0
        }

        fun layoutTextItem(
            blockIndex: Int,
            annotated: AnnotatedString,
            links: List<EpubLinkSpan>,
            sliceStyle: EpubSliceStyle,
            isIndented: Boolean,
        ) {
            if (annotated.text.isEmpty()) return
            val insetPx = (styleConfig.horizontalInsetDp(sliceStyle).value * density).roundToInt()
            val availableWidth = (pageWidthPx - insetPx * 2).coerceAtLeast(1)
            val textStyle = styleConfig.textStyleFor(sliceStyle, isIndented = isIndented)
            val spacingAfterPx = (styleConfig.spacingAfterDp(sliceStyle).value * density).roundToInt()
            val codePaddingPx = if (sliceStyle == EpubSliceStyle.CODE) (16f * density).roundToInt() else 0

            val layoutResult = textMeasurer.measure(
                text = annotated,
                style = textStyle,
                constraints = Constraints(maxWidth = availableWidth),
            )
            val totalLines = layoutResult.lineCount
            if (totalLines <= 0) return

            var lineIdx = 0
            while (lineIdx < totalLines) {
                val sliceTop = layoutResult.getLineTop(lineIdx)
                val remainingHeight = pageHeightPx - usedHeightPx - codePaddingPx

                // Find how many lines fit in the remaining height of the current page
                var endLineIdx = lineIdx
                while (endLineIdx < totalLines) {
                    val lineBottom = layoutResult.getLineBottom(endLineIdx)
                    val sliceHeight = ceil(lineBottom - sliceTop).toInt()
                    if (sliceHeight <= remainingHeight) {
                        endLineIdx++
                    } else {
                        break
                    }
                }

                if (endLineIdx == lineIdx) {
                    if (currentSlices.isNotEmpty()) {
                        // Start a fresh page and retry from this line
                        flushPage()
                        continue
                    } else {
                        // Even a single line is taller than pageHeightPx; emit at least 1 line to make progress
                        endLineIdx = lineIdx + 1
                    }
                }

                val startChar = layoutResult.getLineStart(lineIdx).coerceIn(0, annotated.length)
                val endChar = layoutResult.getLineEnd(endLineIdx - 1, visibleEnd = false)
                    .coerceIn(startChar, annotated.length)

                if (endChar > startChar) {
                    val subText = annotated.subSequence(startChar, endChar)
                    val subLinks = links.mapNotNull { link ->
                        val clampedStart = maxOf(link.start, startChar) - startChar
                        val clampedEnd = minOf(link.end, endChar) - startChar
                        if (clampedEnd > clampedStart) {
                            link.copy(start = clampedStart, end = clampedEnd)
                        } else {
                            null
                        }
                    }
                    val sliceHeightPx = ceil(
                        layoutResult.getLineBottom(endLineIdx - 1) - sliceTop,
                    ).toInt() + codePaddingPx

                    currentSlices += EpubPageSlice.TextSlice(
                        blockIndex = blockIndex,
                        startCharOffset = startChar,
                        endCharOffset = endChar,
                        text = subText,
                        style = sliceStyle,
                        linkTargets = subLinks,
                        isIndented = isIndented && lineIdx == 0,
                    )
                    usedHeightPx += sliceHeightPx
                    if (endLineIdx == totalLines) {
                        usedHeightPx += spacingAfterPx
                    }
                }

                lineIdx = endLineIdx
                if (lineIdx < totalLines) {
                    flushPage()
                }
            }
        }

        fun processBlock(block: EpubBlock, parentBlockIndex: Int = block.blockIndex) {
            when (block) {
                is EpubBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> EpubSliceStyle.HEADING_1
                        2 -> EpubSliceStyle.HEADING_2
                        3 -> EpubSliceStyle.HEADING_3
                        else -> EpubSliceStyle.HEADING_4
                    }
                    val (annotated, links) = buildAnnotatedText(
                        inlines = block.inlines,
                        palette = styleConfig.palette,
                        baseFontSizeSp = styleConfig.fontSizeSp,
                    )
                    layoutTextItem(
                        blockIndex = parentBlockIndex,
                        annotated = annotated,
                        links = links,
                        sliceStyle = style,
                        isIndented = false,
                    )
                }
                is EpubBlock.Paragraph -> {
                    val (annotated, links) = buildAnnotatedText(
                        inlines = block.inlines,
                        palette = styleConfig.palette,
                        baseFontSizeSp = styleConfig.fontSizeSp,
                    )
                    layoutTextItem(
                        blockIndex = parentBlockIndex,
                        annotated = annotated,
                        links = links,
                        sliceStyle = EpubSliceStyle.PARAGRAPH,
                        isIndented = block.isIndented,
                    )
                }
                is EpubBlock.Blockquote -> {
                    for (child in block.blocks) {
                        when (child) {
                            is EpubBlock.Paragraph -> {
                                val (annotated, links) = buildAnnotatedText(
                                    inlines = child.inlines,
                                    palette = styleConfig.palette,
                                    baseFontSizeSp = styleConfig.fontSizeSp,
                                )
                                layoutTextItem(
                                    blockIndex = parentBlockIndex,
                                    annotated = annotated,
                                    links = links,
                                    sliceStyle = EpubSliceStyle.BLOCKQUOTE,
                                    isIndented = false,
                                )
                            }
                            else -> processBlock(child, parentBlockIndex = parentBlockIndex)
                        }
                    }
                }
                is EpubBlock.ListBlock -> {
                    block.items.forEachIndexed { idx, itemInlines ->
                        val prefix = if (block.ordered) "${idx + 1}. " else "• "
                        val prefixedInlines = listOf(EpubInline.Text(prefix)) + itemInlines
                        val (annotated, links) = buildAnnotatedText(
                            inlines = prefixedInlines,
                            palette = styleConfig.palette,
                            baseFontSizeSp = styleConfig.fontSizeSp,
                        )
                        layoutTextItem(
                            blockIndex = parentBlockIndex,
                            annotated = annotated,
                            links = links,
                            sliceStyle = EpubSliceStyle.LIST_ITEM,
                            isIndented = false,
                        )
                    }
                }
                is EpubBlock.CodeBlock -> {
                    layoutTextItem(
                        blockIndex = parentBlockIndex,
                        annotated = AnnotatedString(block.text),
                        links = emptyList(),
                        sliceStyle = EpubSliceStyle.CODE,
                        isIndented = false,
                    )
                }
                is EpubBlock.ImageBlock -> {
                    if (block.isFullPage) {
                        flushPage()
                        pages += EpubPage(
                            pageIndexInChapter = pages.size,
                            slices = listOf(
                                EpubPageSlice.ImageSlice(
                                    blockIndex = parentBlockIndex,
                                    image = block,
                                ),
                            ),
                            firstBlockIndex = parentBlockIndex,
                            firstCharOffset = 0,
                        )
                    } else {
                        val captionHeight = if (block.caption.isNullOrBlank()) 0 else (28f * density).roundToInt()
                        val estimatedImageHeight = minOf(
                            (pageHeightPx * 0.45f).roundToInt(),
                            (280f * density).roundToInt(),
                        ) + captionHeight + (16f * density).roundToInt()
                        if (currentSlices.isNotEmpty() && usedHeightPx + estimatedImageHeight > pageHeightPx) {
                            flushPage()
                        }
                        currentSlices += EpubPageSlice.ImageSlice(
                            blockIndex = parentBlockIndex,
                            image = block,
                        )
                        usedHeightPx += estimatedImageHeight
                    }
                }
                is EpubBlock.HorizontalRule -> {
                    val hrHeightPx = (24f * density).roundToInt()
                    if (currentSlices.isNotEmpty() && usedHeightPx + hrHeightPx > pageHeightPx) {
                        flushPage()
                    }
                    currentSlices += EpubPageSlice.HorizontalRuleSlice(blockIndex = parentBlockIndex)
                    usedHeightPx += hrHeightPx
                }
            }
        }

        for (block in chapter.blocks) {
            processBlock(block)
        }
        flushPage()

        if (pages.isEmpty()) {
            return listOf(
                EpubPage(
                    pageIndexInChapter = 0,
                    slices = emptyList(),
                    firstBlockIndex = 0,
                    firstCharOffset = 0,
                ),
            )
        }
        return pages
    }
}

internal fun buildEpubSpreads(
    pages: List<EpubPage>,
    spreadMode: DoublePageMode,
    isWideScreen: Boolean,
): List<EpubSpread> {
    if (pages.isEmpty()) return emptyList()
    val useDouble = when (spreadMode) {
        DoublePageMode.AUTO -> isWideScreen
        DoublePageMode.ALWAYS -> true
        DoublePageMode.OFF -> false
    }
    if (!useDouble) {
        return pages.map { EpubSpread.Single(it) }
    }
    val spreads = mutableListOf<EpubSpread>()
    var idx = 0
    while (idx < pages.size) {
        val leading = pages[idx]
        val trailing = pages.getOrNull(idx + 1)
        spreads += EpubSpread.Double(leading = leading, trailing = trailing)
        idx += 2
    }
    return spreads
}

internal fun findPageIndexForLocator(
    pages: List<EpubPage>,
    blockIndex: Int,
    charOffset: Int,
): Int {
    if (pages.isEmpty()) return 0
    // First check if any page directly contains a slice covering (blockIndex, charOffset)
    val directMatch = pages.indexOfFirst { page ->
        page.slices.any { slice ->
            if (slice.blockIndex != blockIndex) return@any false
            when (slice) {
                is EpubPageSlice.TextSlice -> charOffset in slice.startCharOffset until slice.endCharOffset
                is EpubPageSlice.ImageSlice,
                is EpubPageSlice.HorizontalRuleSlice,
                -> true
            }
        }
    }
    if (directMatch >= 0) return directMatch

    // Fallback: find the last page whose starting (firstBlockIndex, firstCharOffset) <= (blockIndex, charOffset)
    var bestIndex = 0
    for (i in pages.indices) {
        val page = pages[i]
        val startsBeforeOrAt = page.firstBlockIndex < blockIndex ||
            (page.firstBlockIndex == blockIndex && page.firstCharOffset <= charOffset)
        if (startsBeforeOrAt) {
            bestIndex = i
        } else {
            break
        }
    }
    return bestIndex
}

internal fun findSpreadIndexForPage(
    spreads: List<EpubSpread>,
    pageIndexInChapter: Int,
): Int {
    if (spreads.isEmpty()) return 0
    val idx = spreads.indexOfFirst { spread ->
        when (spread) {
            is EpubSpread.Single -> spread.page.pageIndexInChapter == pageIndexInChapter
            is EpubSpread.Double ->
                spread.leading.pageIndexInChapter == pageIndexInChapter ||
                    spread.trailing?.pageIndexInChapter == pageIndexInChapter
        }
    }
    return idx.coerceAtLeast(0)
}
