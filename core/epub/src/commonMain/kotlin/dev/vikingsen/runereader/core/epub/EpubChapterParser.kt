package dev.vikingsen.runereader.core.epub

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.nodes.Node
import com.fleeksoft.ksoup.nodes.TextNode

internal object EpubChapterParser {
    private val BLOCK_TAGS = setOf(
        "p", "h1", "h2", "h3", "h4", "h5", "h6",
        "div", "section", "article", "main", "header", "footer", "aside", "nav",
        "blockquote", "ul", "ol", "li", "dl", "dt", "dd",
        "pre", "hr", "figure", "table", "thead", "tbody", "tfoot", "tr", "svg",
    )

    private val SKIP_TAGS = setOf("script", "style", "head", "noscript", "template", "meta", "link", "title")

    fun parseChapter(
        html: String,
        spineItem: EpubSpineItem,
    ): EpubChapterContent {
        val doc = Ksoup.parse(html)
        val chapterDir = EpubPathUtils.parentDirectory(spineItem.href)
        val body = doc.body()

        val state = ParseState(chapterDir = chapterDir)
        walkContainer(body, state, pendingWrapperIds = emptyList())

        val finalBlocks = if (state.blocks.size == 1 && state.blocks[0] is EpubBlock.ImageBlock) {
            val single = state.blocks[0] as EpubBlock.ImageBlock
            if (single.isFullPage) state.blocks else listOf(single.copy(isFullPage = true))
        } else {
            state.blocks
        }

        val docTitle = doc.title().trim().takeIf { it.isNotEmpty() }
        val firstHeadingTitle = finalBlocks
            .filterIsInstance<EpubBlock.Heading>()
            .firstOrNull()
            ?.let { extractPlainText(it.inlines).trim() }
            ?.takeIf { it.isNotEmpty() }

        val resolvedTitle = spineItem.title?.takeIf { it.isNotBlank() }
            ?: firstHeadingTitle
            ?: docTitle

        return EpubChapterContent(
            spineIndex = spineItem.index,
            href = spineItem.href,
            title = resolvedTitle,
            blocks = finalBlocks,
            footnotes = state.footnotes,
            anchorToBlockIndex = state.anchorToBlockIndex,
        )
    }

    private class ParseState(
        val chapterDir: String,
        val blocks: MutableList<EpubBlock> = mutableListOf(),
        val footnotes: MutableMap<String, List<EpubBlock>> = linkedMapOf(),
        val anchorToBlockIndex: MutableMap<String, Int> = linkedMapOf(),
        val tagCounters: MutableMap<String, Int> = hashMapOf(),
    ) {
        fun nextBlockIndex(): Int = blocks.size

        fun nextXpath(tag: String): String {
            val count = (tagCounters[tag] ?: 0) + 1
            tagCounters[tag] = count
            return "//body/$tag[$count]"
        }

        fun registerAnchors(element: Element?, blockIndex: Int, extraIds: List<String>) {
            for (id in extraIds) {
                if (id.isNotBlank()) {
                    anchorToBlockIndex.putIfAbsent(id, blockIndex)
                }
            }
            if (element != null) {
                val selfId = element.id().trim()
                if (selfId.isNotEmpty()) {
                    anchorToBlockIndex.putIfAbsent(selfId, blockIndex)
                }
                for (descendant in element.getAllElements()) {
                    val descId = descendant.id().trim()
                    if (descId.isNotEmpty()) {
                        anchorToBlockIndex.putIfAbsent(descId, blockIndex)
                    }
                }
            }
        }
    }

    private fun walkContainer(
        container: Element,
        state: ParseState,
        pendingWrapperIds: List<String>,
    ) {
        val inlineBuffer = mutableListOf<Node>()
        var currentWrapperIds = pendingWrapperIds

        fun flushInlineBuffer() {
            if (inlineBuffer.isEmpty()) return
            val inlines = parseInlines(inlineBuffer, state.chapterDir, inSup = false)
            inlineBuffer.clear()
            if (hasMeaningfulContent(inlines)) {
                val blockIndex = state.nextBlockIndex()
                val xpath = state.nextXpath("p")
                state.blocks.add(
                    EpubBlock.Paragraph(
                        blockIndex = blockIndex,
                        inlines = inlines,
                        elementId = currentWrapperIds.firstOrNull(),
                        xpathHint = xpath,
                    ),
                )
                state.registerAnchors(element = null, blockIndex = blockIndex, extraIds = currentWrapperIds)
                currentWrapperIds = emptyList()
            }
        }

        for (node in container.childNodes()) {
            when (node) {
                is TextNode -> {
                    if (node.text().isNotBlank() || inlineBuffer.isNotEmpty()) {
                        inlineBuffer.add(node)
                    }
                }
                is Element -> {
                    val tag = node.tagName().lowercase()
                    if (tag in SKIP_TAGS) continue

                    // Check for footnote/endnote elements first (even if hidden/aside)
                    val footnoteId = node.id().trim()
                    if (footnoteId.isNotEmpty() && isFootnoteElement(node)) {
                        val footnoteBlocks = parseElementAsBlocks(node, state.chapterDir)
                        if (footnoteBlocks.isNotEmpty()) {
                            state.footnotes[footnoteId] = footnoteBlocks
                        }
                        if (tag == "aside" || isHidden(node)) {
                            continue
                        }
                    } else if (isHidden(node)) {
                        continue
                    }

                    if (tag in BLOCK_TAGS || tag == "img") {
                        flushInlineBuffer()
                        val consumed = handleBlockElement(node, tag, state, currentWrapperIds)
                        if (consumed) {
                            currentWrapperIds = emptyList()
                        }
                    } else {
                        inlineBuffer.add(node)
                    }
                }
            }
        }
        flushInlineBuffer()
    }

    private fun handleBlockElement(
        element: Element,
        tag: String,
        state: ParseState,
        wrapperIds: List<String>,
    ): Boolean {
        val selfId = element.id().trim().takeIf { it.isNotEmpty() }
        val effectiveId = selfId ?: wrapperIds.firstOrNull()

        when (tag) {
            "h1", "h2", "h3", "h4", "h5", "h6" -> {
                val level = tag[1] - '0'
                val inlines = parseInlines(element.childNodes(), state.chapterDir, inSup = false)
                if (!hasMeaningfulContent(inlines)) return false
                val blockIndex = state.nextBlockIndex()
                val xpath = state.nextXpath(tag)
                state.blocks.add(
                    EpubBlock.Heading(
                        blockIndex = blockIndex,
                        level = level,
                        inlines = inlines,
                        elementId = effectiveId,
                        xpathHint = xpath,
                    ),
                )
                state.registerAnchors(element, blockIndex, wrapperIds)
                return true
            }

            "p" -> {
                val singleImage = extractSingleImageIfOnlyContent(element, state.chapterDir)
                if (singleImage != null) {
                    val blockIndex = state.nextBlockIndex()
                    val xpath = state.nextXpath("img")
                    state.blocks.add(
                        EpubBlock.ImageBlock(
                            blockIndex = blockIndex,
                            href = singleImage.href,
                            alt = singleImage.alt,
                            caption = null,
                            isFullPage = singleImage.isSvg,
                            elementId = effectiveId,
                            xpathHint = xpath,
                        ),
                    )
                    state.registerAnchors(element, blockIndex, wrapperIds)
                    return true
                }
                val inlines = parseInlines(element.childNodes(), state.chapterDir, inSup = false)
                if (!hasMeaningfulContent(inlines)) return false
                val blockIndex = state.nextBlockIndex()
                val xpath = state.nextXpath("p")
                state.blocks.add(
                    EpubBlock.Paragraph(
                        blockIndex = blockIndex,
                        inlines = inlines,
                        isIndented = isIndentedParagraph(element),
                        elementId = effectiveId,
                        xpathHint = xpath,
                    ),
                )
                state.registerAnchors(element, blockIndex, wrapperIds)
                return true
            }

            "blockquote" -> {
                val innerBlocks = parseElementAsBlocks(element, state.chapterDir)
                if (innerBlocks.isEmpty()) return false
                val blockIndex = state.nextBlockIndex()
                val xpath = state.nextXpath("blockquote")
                state.blocks.add(
                    EpubBlock.Blockquote(
                        blockIndex = blockIndex,
                        blocks = innerBlocks,
                        elementId = effectiveId,
                        xpathHint = xpath,
                    ),
                )
                state.registerAnchors(element, blockIndex, wrapperIds)
                return true
            }

            "ul", "ol" -> {
                val items = mutableListOf<List<EpubInline>>()
                for (li in element.children()) {
                    if (!li.tagName().equals("li", ignoreCase = true)) continue
                    val liId = li.id().trim()
                    if (liId.isNotEmpty() && (isFootnoteElement(li) || isFootnoteElement(element))) {
                        val fnBlocks = parseElementAsBlocks(li, state.chapterDir)
                        if (fnBlocks.isNotEmpty()) {
                            state.footnotes[liId] = fnBlocks
                        }
                    }
                    val itemInlines = parseInlines(li.childNodes(), state.chapterDir, inSup = false)
                    if (hasMeaningfulContent(itemInlines)) {
                        items.add(itemInlines)
                    }
                }
                if (items.isEmpty()) return false
                val blockIndex = state.nextBlockIndex()
                val xpath = state.nextXpath(tag)
                state.blocks.add(
                    EpubBlock.ListBlock(
                        blockIndex = blockIndex,
                        ordered = tag == "ol",
                        items = items,
                        elementId = effectiveId,
                        xpathHint = xpath,
                    ),
                )
                state.registerAnchors(element, blockIndex, wrapperIds)
                return true
            }

            "pre" -> {
                val rawText = element.wholeText().trimEnd('\n', '\r')
                if (rawText.isBlank()) return false
                val blockIndex = state.nextBlockIndex()
                val xpath = state.nextXpath("pre")
                state.blocks.add(
                    EpubBlock.CodeBlock(
                        blockIndex = blockIndex,
                        text = rawText,
                        elementId = effectiveId,
                        xpathHint = xpath,
                    ),
                )
                state.registerAnchors(element, blockIndex, wrapperIds)
                return true
            }

            "hr" -> {
                val blockIndex = state.nextBlockIndex()
                val xpath = state.nextXpath("hr")
                state.blocks.add(
                    EpubBlock.HorizontalRule(
                        blockIndex = blockIndex,
                        elementId = effectiveId,
                        xpathHint = xpath,
                    ),
                )
                state.registerAnchors(element, blockIndex, wrapperIds)
                return true
            }

            "figure" -> {
                val imgInfo = findImageInElement(element, state.chapterDir) ?: return false
                val caption = element.selectFirst("figcaption")?.text()?.trim()?.takeIf { it.isNotEmpty() }
                val blockIndex = state.nextBlockIndex()
                val xpath = state.nextXpath("figure")
                state.blocks.add(
                    EpubBlock.ImageBlock(
                        blockIndex = blockIndex,
                        href = imgInfo.href,
                        alt = imgInfo.alt,
                        caption = caption,
                        isFullPage = imgInfo.isSvg,
                        elementId = effectiveId,
                        xpathHint = xpath,
                    ),
                )
                state.registerAnchors(element, blockIndex, wrapperIds)
                return true
            }

            "img" -> {
                val src = element.attr("src").trim()
                if (src.isEmpty()) return false
                val resolved = resolveResourceHref(state.chapterDir, src)
                val alt = element.attr("alt").trim().takeIf { it.isNotEmpty() }
                val blockIndex = state.nextBlockIndex()
                val xpath = state.nextXpath("img")
                state.blocks.add(
                    EpubBlock.ImageBlock(
                        blockIndex = blockIndex,
                        href = resolved,
                        alt = alt,
                        caption = null,
                        isFullPage = false,
                        elementId = effectiveId,
                        xpathHint = xpath,
                    ),
                )
                state.registerAnchors(element, blockIndex, wrapperIds)
                return true
            }

            "svg" -> {
                val imgInfo = findSvgImage(element, state.chapterDir) ?: return false
                val blockIndex = state.nextBlockIndex()
                val xpath = state.nextXpath("svg")
                state.blocks.add(
                    EpubBlock.ImageBlock(
                        blockIndex = blockIndex,
                        href = imgInfo.href,
                        alt = imgInfo.alt,
                        caption = null,
                        isFullPage = true,
                        elementId = effectiveId,
                        xpathHint = xpath,
                    ),
                )
                state.registerAnchors(element, blockIndex, wrapperIds)
                return true
            }

            else -> {
                // Container elements: div, section, article, main, aside, header, footer, table, etc.
                val hasBlockChild = element.children().any { child ->
                    val childTag = child.tagName().lowercase()
                    childTag in BLOCK_TAGS || childTag == "img"
                }
                val combinedIds = buildList {
                    addAll(wrapperIds)
                    if (selfId != null) add(selfId)
                }

                if (hasBlockChild) {
                    val beforeCount = state.blocks.size
                    walkContainer(element, state, pendingWrapperIds = combinedIds)
                    return state.blocks.size > beforeCount
                } else {
                    val singleImage = extractSingleImageIfOnlyContent(element, state.chapterDir)
                    if (singleImage != null) {
                        val blockIndex = state.nextBlockIndex()
                        val xpath = state.nextXpath("img")
                        state.blocks.add(
                            EpubBlock.ImageBlock(
                                blockIndex = blockIndex,
                                href = singleImage.href,
                                alt = singleImage.alt,
                                caption = null,
                                isFullPage = singleImage.isSvg,
                                elementId = effectiveId,
                                xpathHint = xpath,
                            ),
                        )
                        state.registerAnchors(element, blockIndex, wrapperIds)
                        return true
                    }
                    val inlines = parseInlines(element.childNodes(), state.chapterDir, inSup = false)
                    if (!hasMeaningfulContent(inlines)) return false
                    val blockIndex = state.nextBlockIndex()
                    val xpath = state.nextXpath(if (tag == "div") "div" else "p")
                    state.blocks.add(
                        EpubBlock.Paragraph(
                            blockIndex = blockIndex,
                            inlines = inlines,
                            isIndented = isIndentedParagraph(element),
                            elementId = effectiveId,
                            xpathHint = xpath,
                        ),
                    )
                    state.registerAnchors(element, blockIndex, wrapperIds)
                    return true
                }
            }
        }
    }

    private fun parseElementAsBlocks(element: Element, chapterDir: String): List<EpubBlock> {
        val innerState = ParseState(chapterDir = chapterDir)
        walkContainer(element, innerState, pendingWrapperIds = emptyList())
        return innerState.blocks
    }

    private fun parseInlines(
        nodes: List<Node>,
        chapterDir: String,
        inSup: Boolean,
    ): List<EpubInline> {
        val raw = mutableListOf<EpubInline>()
        for (node in nodes) {
            when (node) {
                is TextNode -> {
                    val normalized = normalizeInlineWhitespace(node.getWholeText())
                    if (normalized.isNotEmpty()) {
                        raw.add(EpubInline.Text(normalized))
                    }
                }
                is Element -> {
                    val tag = node.tagName().lowercase()
                    if (tag in SKIP_TAGS || isHidden(node)) continue
                    when (tag) {
                        "br" -> raw.add(EpubInline.LineBreak)
                        "b", "strong" -> addStyled(raw, EpubTextStyle.BOLD, parseInlines(node.childNodes(), chapterDir, inSup))
                        "i", "em", "cite", "dfn", "var" -> addStyled(raw, EpubTextStyle.ITALIC, parseInlines(node.childNodes(), chapterDir, inSup))
                        "u", "ins" -> addStyled(raw, EpubTextStyle.UNDERLINE, parseInlines(node.childNodes(), chapterDir, inSup))
                        "s", "del", "strike" -> addStyled(raw, EpubTextStyle.STRIKETHROUGH, parseInlines(node.childNodes(), chapterDir, inSup))
                        "code", "kbd", "samp", "tt" -> addStyled(raw, EpubTextStyle.CODE, parseInlines(node.childNodes(), chapterDir, inSup))
                        "sup" -> addStyled(raw, EpubTextStyle.SUPERSCRIPT, parseInlines(node.childNodes(), chapterDir, inSup = true))
                        "sub" -> addStyled(raw, EpubTextStyle.SUBSCRIPT, parseInlines(node.childNodes(), chapterDir, inSup))
                        "a" -> {
                            val children = parseInlines(node.childNodes(), chapterDir, inSup)
                            val rawHref = node.attr("href").trim()
                            if (rawHref.isNotEmpty() && children.isNotEmpty()) {
                                val resolvedHref = EpubPathUtils.resolveRelativeHrefWithFragment(chapterDir, rawHref)
                                val isFootnote = isFootnoteRefLink(node, rawHref, inSup)
                                raw.add(
                                    EpubInline.Link(
                                        href = resolvedHref,
                                        isFootnoteRef = isFootnote,
                                        children = children,
                                    ),
                                )
                            } else {
                                raw.addAll(children)
                            }
                        }
                        "img" -> {
                            val src = node.attr("src").trim()
                            if (src.isNotEmpty()) {
                                raw.add(
                                    EpubInline.InlineImage(
                                        href = resolveResourceHref(chapterDir, src),
                                        alt = node.attr("alt").trim().takeIf { it.isNotEmpty() },
                                    ),
                                )
                            }
                        }
                        else -> {
                            raw.addAll(parseInlines(node.childNodes(), chapterDir, inSup))
                        }
                    }
                }
            }
        }
        return trimAndMergeInlines(raw)
    }

    private fun addStyled(target: MutableList<EpubInline>, style: EpubTextStyle, children: List<EpubInline>) {
        if (children.isNotEmpty()) {
            target.add(EpubInline.Styled(style = style, children = children))
        }
    }

    private fun trimAndMergeInlines(inlines: List<EpubInline>): List<EpubInline> {
        if (inlines.isEmpty()) return emptyList()
        // Merge adjacent Text nodes and collapse double spaces
        val merged = mutableListOf<EpubInline>()
        for (inline in inlines) {
            val prev = merged.lastOrNull()
            if (prev is EpubInline.Text && inline is EpubInline.Text) {
                val combined = normalizeInlineWhitespace(prev.text + inline.text)
                merged[merged.lastIndex] = EpubInline.Text(combined)
            } else {
                merged.add(inline)
            }
        }
        // Trim leading whitespace on first Text node
        while (merged.isNotEmpty()) {
            val first = merged.first()
            if (first is EpubInline.Text) {
                val trimmed = first.text.trimStart()
                if (trimmed.isEmpty()) {
                    merged.removeAt(0)
                } else {
                    merged[0] = EpubInline.Text(trimmed)
                    break
                }
            } else {
                break
            }
        }
        // Trim trailing whitespace on last Text node
        while (merged.isNotEmpty()) {
            val last = merged.last()
            if (last is EpubInline.Text) {
                val trimmed = last.text.trimEnd()
                if (trimmed.isEmpty()) {
                    merged.removeAt(merged.lastIndex)
                } else {
                    merged[merged.lastIndex] = EpubInline.Text(trimmed)
                    break
                }
            } else {
                break
            }
        }
        return merged
    }

    private fun normalizeInlineWhitespace(text: String): String {
        if (text.isEmpty()) return ""
        val sb = StringBuilder(text.length)
        var lastWasSpace = false
        for (ch in text) {
            if (ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r') {
                if (!lastWasSpace) {
                    sb.append(' ')
                    lastWasSpace = true
                }
            } else {
                sb.append(ch)
                lastWasSpace = false
            }
        }
        return sb.toString()
    }

    private fun hasMeaningfulContent(inlines: List<EpubInline>): Boolean =
        inlines.any { inline ->
            when (inline) {
                is EpubInline.Text -> inline.text.isNotBlank()
                is EpubInline.Styled -> hasMeaningfulContent(inline.children)
                is EpubInline.Link -> hasMeaningfulContent(inline.children)
                is EpubInline.InlineImage -> true
                is EpubInline.LineBreak -> false
            }
        }

    private fun extractPlainText(inlines: List<EpubInline>): String = buildString {
        for (inline in inlines) {
            when (inline) {
                is EpubInline.Text -> append(inline.text)
                is EpubInline.Styled -> append(extractPlainText(inline.children))
                is EpubInline.Link -> append(extractPlainText(inline.children))
                is EpubInline.LineBreak -> append('\n')
                is EpubInline.InlineImage -> inline.alt?.let { append(it) }
            }
        }
    }

    private fun isFootnoteRefLink(element: Element, rawHref: String, inSup: Boolean): Boolean {
        val epubType = element.attr("epub:type").lowercase()
        if (epubType.contains("noteref")) return true
        val role = element.attr("role").trim().lowercase()
        if (role == "doc-noteref") return true
        val classes = element.className().lowercase()
        if (classes.contains("noteref") || classes.contains("footnote")) return true
        val wrapsSup = element.selectFirst("sup") != null
        val isFragmentLink = rawHref.startsWith("#") || rawHref.contains('#')
        return (inSup || wrapsSup) && isFragmentLink
    }

    private fun isFootnoteElement(element: Element): Boolean {
        if (element.tagName().equals("a", ignoreCase = true)) return false
        val epubTypeTokens = element.attr("epub:type").lowercase().split(Regex("\\s+"))
        if (epubTypeTokens.any { it == "footnote" || it == "endnote" || it == "rearnote" }) {
            return true
        }
        val role = element.attr("role").trim().lowercase()
        if (role == "doc-footnote" || role == "doc-endnote" || role == "doc-rearnote") {
            return true
        }
        val classes = element.className().lowercase()
        return classes.contains("footnote") || classes.contains("endnote")
    }

    private fun isHidden(element: Element): Boolean {
        if (element.hasAttr("hidden")) return true
        val style = element.attr("style").lowercase().replace(" ", "")
        return style.contains("display:none")
    }

    private fun isIndentedParagraph(element: Element): Boolean {
        val classes = element.className().lowercase()
        if (classes.contains("indent") && !classes.contains("noindent") && !classes.contains("no-indent")) {
            return true
        }
        val style = element.attr("style").lowercase()
        return style.contains("text-indent") && !style.contains("text-indent: 0") && !style.contains("text-indent:0")
    }

    private data class ImageInfo(
        val href: String,
        val alt: String?,
        val isSvg: Boolean,
    )

    private fun extractSingleImageIfOnlyContent(element: Element, chapterDir: String): ImageInfo? {
        if (element.text().isNotBlank()) return null
        val svg = element.selectFirst("svg")
        if (svg != null) {
            return findSvgImage(svg, chapterDir)
        }
        val imgs = element.select("img")
        if (imgs.size != 1) return null
        val img = imgs[0]
        val src = img.attr("src").trim()
        if (src.isEmpty()) return null
        return ImageInfo(
            href = resolveResourceHref(chapterDir, src),
            alt = img.attr("alt").trim().takeIf { it.isNotEmpty() },
            isSvg = false,
        )
    }

    private fun findImageInElement(element: Element, chapterDir: String): ImageInfo? {
        val svg = element.selectFirst("svg")
        if (svg != null) {
            findSvgImage(svg, chapterDir)?.let { return it }
        }
        val img = element.selectFirst("img") ?: return null
        val src = img.attr("src").trim()
        if (src.isEmpty()) return null
        return ImageInfo(
            href = resolveResourceHref(chapterDir, src),
            alt = img.attr("alt").trim().takeIf { it.isNotEmpty() },
            isSvg = false,
        )
    }

    private fun findSvgImage(svg: Element, chapterDir: String): ImageInfo? {
        val imageEl = svg.getAllElements().firstOrNull { el ->
            el.tagName().equals("image", ignoreCase = true)
        } ?: return null
        val rawHref = imageEl.attr("xlink:href").trim()
            .ifEmpty { imageEl.attr("href").trim() }
        if (rawHref.isEmpty()) return null
        val alt = svg.attr("aria-label").trim().takeIf { it.isNotEmpty() }
            ?: svg.selectFirst("title")?.text()?.trim()?.takeIf { it.isNotEmpty() }
        return ImageInfo(
            href = resolveResourceHref(chapterDir, rawHref),
            alt = alt,
            isSvg = true,
        )
    }

    private fun resolveResourceHref(chapterDir: String, rawHref: String): String {
        if (EpubPathUtils.isExternalHref(rawHref)) return rawHref.trim()
        return EpubPathUtils.resolveRelativePath(chapterDir, rawHref)
    }
}
