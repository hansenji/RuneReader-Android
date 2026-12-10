package dev.vikingsen.runereader.core.epub

data class EpubMetadata(
    val title: String,
    val authors: List<String> = emptyList(),
    val language: String? = null,
    val description: String? = null,
    val coverHref: String? = null,
)

data class EpubSpineItem(
    val index: Int,
    val id: String,
    val href: String,
    val mediaType: String = "application/xhtml+xml",
    val linear: Boolean = true,
    val title: String? = null,
)

data class EpubTocEntry(
    val title: String,
    val href: String,
    val fragment: String? = null,
    val spineIndex: Int? = null,
    val children: List<EpubTocEntry> = emptyList(),
)

data class EpubBook(
    val uri: String,
    val metadata: EpubMetadata,
    val spine: List<EpubSpineItem>,
    val toc: List<EpubTocEntry>,
    val rootDirectory: String,
)

enum class EpubTextStyle {
    BOLD,
    ITALIC,
    UNDERLINE,
    STRIKETHROUGH,
    CODE,
    SUPERSCRIPT,
    SUBSCRIPT,
}

sealed interface EpubInline {
    data class Text(val text: String) : EpubInline

    data class Styled(
        val style: EpubTextStyle,
        val children: List<EpubInline>,
    ) : EpubInline

    data class Link(
        val href: String,
        val isFootnoteRef: Boolean = false,
        val children: List<EpubInline>,
    ) : EpubInline

    data object LineBreak : EpubInline

    data class InlineImage(
        val href: String,
        val alt: String? = null,
    ) : EpubInline
}

sealed interface EpubBlock {
    val blockIndex: Int
    val elementId: String?
    val xpathHint: String?

    data class Heading(
        override val blockIndex: Int,
        val level: Int,
        val inlines: List<EpubInline>,
        override val elementId: String? = null,
        override val xpathHint: String? = null,
    ) : EpubBlock

    data class Paragraph(
        override val blockIndex: Int,
        val inlines: List<EpubInline>,
        val isIndented: Boolean = false,
        override val elementId: String? = null,
        override val xpathHint: String? = null,
    ) : EpubBlock

    data class Blockquote(
        override val blockIndex: Int,
        val blocks: List<EpubBlock>,
        override val elementId: String? = null,
        override val xpathHint: String? = null,
    ) : EpubBlock

    data class ListBlock(
        override val blockIndex: Int,
        val ordered: Boolean,
        val items: List<List<EpubInline>>,
        override val elementId: String? = null,
        override val xpathHint: String? = null,
    ) : EpubBlock

    data class CodeBlock(
        override val blockIndex: Int,
        val text: String,
        override val elementId: String? = null,
        override val xpathHint: String? = null,
    ) : EpubBlock

    data class ImageBlock(
        override val blockIndex: Int,
        val href: String,
        val alt: String? = null,
        val caption: String? = null,
        val isFullPage: Boolean = false,
        override val elementId: String? = null,
        override val xpathHint: String? = null,
    ) : EpubBlock

    data class HorizontalRule(
        override val blockIndex: Int,
        override val elementId: String? = null,
        override val xpathHint: String? = null,
    ) : EpubBlock
}

data class EpubChapterContent(
    val spineIndex: Int,
    val href: String,
    val title: String?,
    val blocks: List<EpubBlock>,
    val footnotes: Map<String, List<EpubBlock>> = emptyMap(),
    val anchorToBlockIndex: Map<String, Int> = emptyMap(),
)

data class EpubLocator(
    val spineIndex: Int,
    val blockIndex: Int = 0,
    val charOffset: Int = 0,
)
