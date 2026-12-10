package dev.vikingsen.runereader.core.epub

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.parser.Parser

internal data class ManifestItem(
    val id: String,
    val href: String,
    val mediaType: String,
    val properties: Set<String>,
)

internal data class ParsedOpf(
    val metadata: EpubMetadata,
    val spine: List<EpubSpineItem>,
    val rootDirectory: String,
    val navHref: String?,
    val ncxHref: String?,
    val manifestById: Map<String, ManifestItem>,
)

internal object EpubOpfParser {
    private const val NCX_MEDIA_TYPE = "application/x-dtbncx+xml"

    fun parseContainerXml(xml: String): String {
        val doc = Ksoup.parse(xml, Parser.xmlParser())
        val rootfile = doc.getAllElements().firstOrNull { element ->
            localName(element) == "rootfile" && element.attr("full-path").isNotBlank()
        } ?: throw IllegalStateException("EPUB container.xml is missing <rootfile full-path=\"...\">")

        val fullPath = rootfile.attr("full-path").trim()
        return EpubPathUtils.normalizePath(EpubPathUtils.percentDecode(fullPath))
    }

    fun parseOpf(
        xml: String,
        opfPath: String,
        fallbackTitle: String,
    ): ParsedOpf {
        val doc = Ksoup.parse(xml, Parser.xmlParser())
        val rootDirectory = EpubPathUtils.parentDirectory(opfPath)

        val manifestById = linkedMapOf<String, ManifestItem>()
        val manifestElement = doc.getAllElements().firstOrNull { localName(it) == "manifest" }
        manifestElement?.children()?.forEach { child ->
            if (localName(child) != "item") return@forEach
            val id = child.attr("id").trim()
            val rawHref = child.attr("href").trim()
            if (id.isEmpty() || rawHref.isEmpty()) return@forEach
            val resolvedHref = EpubPathUtils.resolveRelativePath(rootDirectory, rawHref)
            val mediaType = child.attr("media-type").trim()
            val properties = child.attr("properties")
                .trim()
                .split(Regex("\\s+"))
                .filter { it.isNotEmpty() }
                .toSet()
            manifestById[id] = ManifestItem(
                id = id,
                href = resolvedHref,
                mediaType = mediaType,
                properties = properties,
            )
        }

        val metadataElement = doc.getAllElements().firstOrNull { localName(it) == "metadata" }
        val metadata = parseMetadata(metadataElement, manifestById, fallbackTitle)

        val spineElement = doc.getAllElements().firstOrNull { localName(it) == "spine" }
        val spineTocId = spineElement?.attr("toc")?.trim().orEmpty()
        val spineItems = mutableListOf<EpubSpineItem>()
        spineElement?.children()?.forEach { child ->
            if (localName(child) != "itemref") return@forEach
            val idref = child.attr("idref").trim()
            val manifestItem = manifestById[idref] ?: return@forEach
            val linearAttr = child.attr("linear").trim()
            val linear = !linearAttr.equals("no", ignoreCase = true)
            spineItems.add(
                EpubSpineItem(
                    index = spineItems.size,
                    id = idref,
                    href = manifestItem.href,
                    mediaType = manifestItem.mediaType.ifBlank { "application/xhtml+xml" },
                    linear = linear,
                ),
            )
        }

        val navHref = manifestById.values.firstOrNull { "nav" in it.properties }?.href
        val ncxHref = manifestById[spineTocId]?.href
            ?: manifestById.values.firstOrNull { it.mediaType.equals(NCX_MEDIA_TYPE, ignoreCase = true) }?.href

        return ParsedOpf(
            metadata = metadata,
            spine = spineItems,
            rootDirectory = rootDirectory,
            navHref = navHref,
            ncxHref = ncxHref,
            manifestById = manifestById,
        )
    }

    private fun parseMetadata(
        metadataElement: Element?,
        manifestById: Map<String, ManifestItem>,
        fallbackTitle: String,
    ): EpubMetadata {
        if (metadataElement == null) {
            return EpubMetadata(
                title = fallbackTitle,
                coverHref = findCoverHref(metadataElement = null, manifestById = manifestById),
            )
        }

        val children = metadataElement.children()
        val title = children
            .firstOrNull { localName(it) == "title" && it.text().isNotBlank() }
            ?.text()
            ?.trim()
            ?: fallbackTitle

        val authors = children
            .filter { localName(it) == "creator" && it.text().isNotBlank() }
            .map { it.text().trim() }

        val language = children
            .firstOrNull { localName(it) == "language" && it.text().isNotBlank() }
            ?.text()
            ?.trim()

        val description = children
            .firstOrNull { localName(it) == "description" && it.text().isNotBlank() }
            ?.text()
            ?.trim()

        val coverHref = findCoverHref(metadataElement, manifestById)

        return EpubMetadata(
            title = title,
            authors = authors,
            language = language,
            description = description,
            coverHref = coverHref,
        )
    }

    private fun findCoverHref(
        metadataElement: Element?,
        manifestById: Map<String, ManifestItem>,
    ): String? {
        // 1. EPUB 3: manifest item with properties="cover-image"
        manifestById.values
            .firstOrNull { "cover-image" in it.properties }
            ?.let { return it.href }

        // 2. EPUB 2: <meta name="cover" content="itemId" />
        val coverId = metadataElement?.children()
            ?.firstOrNull { child ->
                localName(child) == "meta" &&
                    child.attr("name").trim().equals("cover", ignoreCase = true) &&
                    child.attr("content").isNotBlank()
            }
            ?.attr("content")
            ?.trim()

        if (coverId != null) {
            manifestById[coverId]?.let { return it.href }
            // Some EPUBs put the href directly in content instead of the manifest id
            manifestById.values.firstOrNull {
                it.href.endsWith(coverId, ignoreCase = true) && it.mediaType.startsWith("image/", ignoreCase = true)
            }?.let { return it.href }
        }

        // 3. Fallback: manifest item with id containing "cover" and image media-type
        return manifestById.values
            .firstOrNull { item ->
                item.id.contains("cover", ignoreCase = true) &&
                    item.mediaType.startsWith("image/", ignoreCase = true)
            }
            ?.href
    }

    private fun localName(element: Element): String {
        val tag = element.tagName().lowercase()
        val colon = tag.indexOf(':')
        return if (colon >= 0) tag.substring(colon + 1) else tag
    }
}
