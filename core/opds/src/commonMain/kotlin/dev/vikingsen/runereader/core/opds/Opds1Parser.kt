package dev.vikingsen.runereader.core.opds

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import dev.vikingsen.runereader.core.model.OpdsAcquisition
import dev.vikingsen.runereader.core.model.OpdsEntry
import dev.vikingsen.runereader.core.model.OpdsFacet
import dev.vikingsen.runereader.core.model.OpdsFacetGroup
import dev.vikingsen.runereader.core.model.OpdsFeed
import dev.vikingsen.runereader.core.model.OpdsFeedVersion
import dev.vikingsen.runereader.core.model.OpdsSearchLink

object Opds1Parser {

    fun parse(xml: String, baseUrl: String): OpdsFeed {
        val doc = Ksoup.parseXml(xml)
        val feedElement = doc.children().firstOrNull { it.localTagName() == "feed" }
            ?: throw IllegalArgumentException("Invalid OPDS 1.2 feed: missing <feed> root element")

        val feedBase = feedElement.attrIgnoreNamespace("base")
            ?.takeIf { it.isNotBlank() }
            ?.let { OpdsUrlResolver.resolve(baseUrl, it) }
            ?: baseUrl

        val title = feedElement.directChildText("title").orEmpty().ifBlank { "OPDS Catalog" }
        val subtitle = feedElement.directChildText("subtitle")?.takeIf { it.isNotBlank() }

        val feedLinks = feedElement.directChildren("link")
        var selfUrl: String? = null
        var startUrl: String? = null
        var nextPageUrl: String? = null
        var previousPageUrl: String? = null
        var searchLink: OpdsSearchLink? = null
        val facetsByGroup = linkedMapOf<String, MutableList<OpdsFacet>>()

        for (link in feedLinks) {
            val rawHref = link.attr("href").trim()
            if (rawHref.isEmpty()) continue
            val resolvedHref = OpdsUrlResolver.resolve(feedBase, rawHref)
            val rel = link.attr("rel").trim().lowercase()
            val type = link.attr("type").trim().ifBlank { null }

            when {
                rel == "self" -> selfUrl = resolvedHref
                rel == "start" -> startUrl = resolvedHref
                rel == "next" -> nextPageUrl = resolvedHref
                rel == "previous" || rel == "prev" -> previousPageUrl = resolvedHref
                rel == "search" -> {
                    val isTemplate = rawHref.contains('{') && rawHref.contains('}')
                    val candidate = OpdsSearchLink(
                        href = resolvedHref,
                        type = type,
                        isTemplate = isTemplate,
                    )
                    // Prefer OpenSearch or Atom search over generic HTML search
                    if (searchLink == null ||
                        candidate.isOpenSearchDescription ||
                        type?.contains("atom+xml", ignoreCase = true) == true
                    ) {
                        searchLink = candidate
                    }
                }
                rel == OPDS_FACET_REL -> {
                    val facetTitle = link.attr("title").trim().ifBlank { continue }
                    val groupName = link.attrIgnoreNamespace("facetGroup")?.trim()?.ifBlank { null } ?: "Filter"
                    val isActive = link.attrIgnoreNamespace("activeFacet").equals("true", ignoreCase = true)
                    val count = link.attrIgnoreNamespace("count")?.toIntOrNull()
                    facetsByGroup.getOrPut(groupName) { mutableListOf() }.add(
                        OpdsFacet(
                            title = facetTitle,
                            href = resolvedHref,
                            isActive = isActive,
                            count = count,
                        ),
                    )
                }
            }
        }

        val entries = feedElement.directChildren("entry").mapIndexed { index, entryEl ->
            parseEntry(entryEl, feedBase, index)
        }

        val facetGroups = facetsByGroup.map { (groupTitle, facets) ->
            OpdsFacetGroup(title = groupTitle, facets = facets)
        }

        return OpdsFeed(
            version = OpdsFeedVersion.OPDS_1,
            url = baseUrl,
            title = title,
            subtitle = subtitle,
            selfUrl = selfUrl,
            startUrl = startUrl,
            nextPageUrl = nextPageUrl,
            previousPageUrl = previousPageUrl,
            searchLink = searchLink,
            facets = facetGroups,
            entries = entries,
        )
    }

    private fun parseEntry(entryEl: Element, feedBase: String, index: Int): OpdsEntry {
        val entryBase = entryEl.attrIgnoreNamespace("base")
            ?.takeIf { it.isNotBlank() }
            ?.let { OpdsUrlResolver.resolve(feedBase, it) }
            ?: feedBase

        val id = entryEl.directChildText("id")?.takeIf { it.isNotBlank() } ?: "entry-$index"
        val title = entryEl.directChildText("title")?.takeIf { it.isNotBlank() } ?: "Untitled"
        val authors = entryEl.directChildren("author")
            .mapNotNull { it.directChildText("name")?.takeIf { name -> name.isNotBlank() } }
            .distinct()

        val rawSummary = entryEl.directChildren("summary").firstOrNull()
            ?: entryEl.directChildren("content").firstOrNull()
        val summary = rawSummary?.let { extractPlainText(it) }?.takeIf { it.isNotBlank() }

        val publisher = entryEl.directChildText("publisher")?.takeIf { it.isNotBlank() }
        val language = entryEl.directChildText("language")?.takeIf { it.isNotBlank() }
        val updated = entryEl.directChildText("updated")?.takeIf { it.isNotBlank() }
        val categories = entryEl.directChildren("category")
            .mapNotNull { cat ->
                cat.attr("label").trim().ifBlank { cat.attr("term").trim() }.ifBlank { null }
            }
            .distinct()

        var coverUrl: String? = null
        var thumbnailUrl: String? = null
        var navigationHref: String? = null
        var navigationCount: Int? = null
        val acquisitions = mutableListOf<OpdsAcquisition>()

        for (link in entryEl.directChildren("link")) {
            val rawHref = link.attr("href").trim()
            if (rawHref.isEmpty()) continue
            val resolvedHref = OpdsUrlResolver.resolve(entryBase, rawHref)
            val rel = link.attr("rel").trim().lowercase()
            val type = link.attr("type").trim().ifBlank { null }
            val linkTitle = link.attr("title").trim().ifBlank { null }

            when {
                rel == OPDS_IMAGE_REL || rel == STANZA_COVER_REL -> {
                    if (coverUrl == null) coverUrl = resolvedHref
                }
                rel == OPDS_THUMBNAIL_REL || rel == STANZA_THUMBNAIL_REL -> {
                    if (thumbnailUrl == null) thumbnailUrl = resolvedHref
                }
                rel.startsWith(OPDS_ACQUISITION_PREFIX) -> {
                    // Skip paywall/borrow-only indirect links that aren't direct open/generic acquisitions unless they have a supported MIME
                    val isDirectOrOpen = rel == OPDS_ACQUISITION_PREFIX ||
                        rel == "$OPDS_ACQUISITION_PREFIX/open-access" ||
                        rel == "$OPDS_ACQUISITION_PREFIX/sample"
                    val classified = OpdsFormatClassifier.classify(type, resolvedHref)
                    if (isDirectOrOpen || classified.format != null) {
                        acquisitions.add(
                            OpdsAcquisition(
                                href = resolvedHref,
                                mimeType = type,
                                rel = rel,
                                title = linkTitle,
                                format = classified.format,
                                formatLabel = classified.label,
                                lengthBytes = link.attr("length").toLongOrNull(),
                            ),
                        )
                    }
                }
                isNavigationLink(rel, type) -> {
                    if (navigationHref == null || rel == "subsection") {
                        navigationHref = resolvedHref
                        navigationCount = link.attrIgnoreNamespace("count")?.toIntOrNull()
                    }
                }
            }
        }

        return OpdsEntry(
            id = id,
            title = title,
            authors = authors,
            summary = summary,
            publisher = publisher,
            language = language,
            updated = updated,
            categories = categories,
            coverUrl = coverUrl,
            thumbnailUrl = thumbnailUrl,
            navigationHref = navigationHref,
            navigationCount = navigationCount,
            acquisitions = acquisitions,
        )
    }

    private fun isNavigationLink(rel: String, type: String?): Boolean {
        val typeLower = type?.lowercase().orEmpty()
        if (typeLower.contains("application/atom+xml") || typeLower.contains("application/opds+json")) {
            return rel.isEmpty() ||
                rel == "subsection" ||
                rel == "alternate" ||
                rel == "http://opds-spec.org/sort/new" ||
                rel == "http://opds-spec.org/sort/popular" ||
                rel == "http://opds-spec.org/featured" ||
                rel == "http://opds-spec.org/crawlable" ||
                rel.startsWith("http://opds-spec.org/shelf")
        }
        return rel == "subsection"
    }

    private fun extractPlainText(element: Element): String {
        val type = element.attr("type").lowercase()
        val raw = element.text().trim()
        if (raw.isEmpty()) return ""
        return if (type == "html" || type == "xhtml" || raw.contains('<')) {
            Ksoup.parse(raw).text().trim()
        } else {
            raw
        }
    }

    private fun Element.localTagName(): String =
        tagName().substringAfter(':').lowercase()

    private fun Element.directChildren(localName: String): List<Element> =
        children().filter { it.localTagName() == localName.lowercase() }

    private fun Element.directChildText(localName: String): String? =
        directChildren(localName).firstOrNull()?.text()?.trim()

    private fun Element.attrIgnoreNamespace(localAttrName: String): String? {
        val target = localAttrName.lowercase()
        for (attr in attributes()) {
            val localKey = attr.key.substringAfter(':').lowercase()
            if (localKey == target) return attr.value
        }
        return null
    }

    private const val OPDS_ACQUISITION_PREFIX = "http://opds-spec.org/acquisition"
    private const val OPDS_IMAGE_REL = "http://opds-spec.org/image"
    private const val OPDS_THUMBNAIL_REL = "http://opds-spec.org/image/thumbnail"
    private const val STANZA_COVER_REL = "x-stanza-cover-image"
    private const val STANZA_THUMBNAIL_REL = "x-stanza-cover-image-thumbnail"
    private const val OPDS_FACET_REL = "http://opds-spec.org/facet"
}
