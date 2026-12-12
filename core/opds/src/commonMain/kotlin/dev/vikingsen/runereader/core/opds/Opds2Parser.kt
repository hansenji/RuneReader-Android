package dev.vikingsen.runereader.core.opds

import dev.vikingsen.runereader.core.model.OpdsAcquisition
import dev.vikingsen.runereader.core.model.OpdsEntry
import dev.vikingsen.runereader.core.model.OpdsFacet
import dev.vikingsen.runereader.core.model.OpdsFacetGroup
import dev.vikingsen.runereader.core.model.OpdsFeed
import dev.vikingsen.runereader.core.model.OpdsFeedVersion
import dev.vikingsen.runereader.core.model.OpdsSearchLink
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

object Opds2Parser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parse(body: String, baseUrl: String): OpdsFeed {
        val root = json.parseToJsonElement(body).jsonObject
        val metadata = root["metadata"] as? JsonObject
        val title = metadata.extractLocalizedString("title")?.ifBlank { null } ?: "OPDS Catalog"
        val subtitle = metadata.extractLocalizedString("subtitle")?.ifBlank { null }

        val links = root["links"].asJsonObjects()
        var selfUrl: String? = null
        var startUrl: String? = null
        var nextPageUrl: String? = null
        var previousPageUrl: String? = null
        var searchLink: OpdsSearchLink? = null

        for (link in links) {
            val rawHref = link.string("href")?.takeIf { it.isNotBlank() } ?: continue
            val resolvedHref = OpdsUrlResolver.resolve(baseUrl, rawHref)
            val rels = link.rels()
            val type = link.string("type")
            val templated = (link["templated"] as? JsonPrimitive)?.booleanOrNull == true ||
                (rawHref.contains('{') && rawHref.contains('}'))

            when {
                "self" in rels -> selfUrl = resolvedHref
                "start" in rels -> startUrl = resolvedHref
                "next" in rels -> nextPageUrl = resolvedHref
                "previous" in rels || "prev" in rels -> previousPageUrl = resolvedHref
                "search" in rels -> {
                    searchLink = OpdsSearchLink(
                        href = resolvedHref,
                        type = type,
                        isTemplate = templated,
                    )
                }
            }
        }

        val entries = mutableListOf<OpdsEntry>()

        // 1. Navigation items
        root["navigation"].asJsonObjects().forEachIndexed { idx, nav ->
            val href = nav.string("href")?.takeIf { it.isNotBlank() } ?: return@forEachIndexed
            val navTitle = nav.string("title")?.ifBlank { null } ?: "Section ${idx + 1}"
            val props = nav["properties"] as? JsonObject
            entries.add(
                OpdsEntry(
                    id = "nav-$idx-$href",
                    title = navTitle,
                    navigationHref = OpdsUrlResolver.resolve(baseUrl, href),
                    navigationCount = props?.int("numberOfItems"),
                ),
            )
        }

        // 2. Top-level publications
        root["publications"].asJsonObjects().forEachIndexed { idx, pub ->
            entries.add(parsePublication(pub, baseUrl, "pub-$idx"))
        }

        // 3. Groups (each group may have a self link, navigation items, and/or publications)
        root["groups"].asJsonObjects().forEachIndexed { groupIdx, group ->
            val groupMeta = group["metadata"] as? JsonObject
            val groupTitle = groupMeta.extractLocalizedString("title")?.ifBlank { null }
            val groupSelfHref = group["links"].asJsonObjects()
                .firstOrNull { "self" in it.rels() || it.string("href") != null }
                ?.string("href")
                ?.let { OpdsUrlResolver.resolve(baseUrl, it) }

            val groupNavs = group["navigation"].asJsonObjects()
            val groupPubs = group["publications"].asJsonObjects()

            if (groupNavs.isEmpty() && groupPubs.isEmpty() && groupTitle != null && groupSelfHref != null) {
                entries.add(
                    OpdsEntry(
                        id = "group-$groupIdx-$groupSelfHref",
                        title = groupTitle,
                        navigationHref = groupSelfHref,
                        navigationCount = groupMeta?.int("numberOfItems"),
                    ),
                )
            } else {
                if (groupTitle != null && groupSelfHref != null) {
                    entries.add(
                        OpdsEntry(
                            id = "group-more-$groupIdx",
                            title = groupTitle,
                            subtitle = "View all",
                            navigationHref = groupSelfHref,
                            navigationCount = groupMeta?.int("numberOfItems"),
                        ),
                    )
                }
                groupNavs.forEachIndexed { navIdx, nav ->
                    val href = nav.string("href")?.takeIf { it.isNotBlank() } ?: return@forEachIndexed
                    entries.add(
                        OpdsEntry(
                            id = "group-$groupIdx-nav-$navIdx",
                            title = nav.string("title")?.ifBlank { null } ?: "Section",
                            subtitle = groupTitle,
                            navigationHref = OpdsUrlResolver.resolve(baseUrl, href),
                            navigationCount = (nav["properties"] as? JsonObject)?.int("numberOfItems"),
                        ),
                    )
                }
                groupPubs.forEachIndexed { pubIdx, pub ->
                    entries.add(parsePublication(pub, baseUrl, "group-$groupIdx-pub-$pubIdx"))
                }
            }
        }

        // 4. Facets
        val facets = root["facets"].asJsonObjects().mapNotNull { facetGroup ->
            val groupTitle = (facetGroup["metadata"] as? JsonObject)
                .extractLocalizedString("title")
                ?.ifBlank { null }
                ?: "Filter"
            val facetLinks = facetGroup["links"].asJsonObjects().mapNotNull { link ->
                val href = link.string("href")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val facetTitle = link.string("title")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val props = link["properties"] as? JsonObject
                OpdsFacet(
                    title = facetTitle,
                    href = OpdsUrlResolver.resolve(baseUrl, href),
                    isActive = "self" in link.rels(),
                    count = props?.int("numberOfItems"),
                )
            }
            if (facetLinks.isEmpty()) null else OpdsFacetGroup(title = groupTitle, facets = facetLinks)
        }

        return OpdsFeed(
            version = OpdsFeedVersion.OPDS_2,
            url = baseUrl,
            title = title,
            subtitle = subtitle,
            selfUrl = selfUrl,
            startUrl = startUrl,
            nextPageUrl = nextPageUrl,
            previousPageUrl = previousPageUrl,
            searchLink = searchLink,
            facets = facets,
            entries = entries,
        )
    }

    private fun parsePublication(pub: JsonObject, baseUrl: String, fallbackId: String): OpdsEntry {
        val meta = pub["metadata"] as? JsonObject
        val id = meta?.string("identifier")?.ifBlank { null } ?: fallbackId
        val title = meta.extractLocalizedString("title")?.ifBlank { null } ?: "Untitled"
        val subtitle = meta.extractLocalizedString("subtitle")?.ifBlank { null }
        val authors = meta?.get("author").extractNames()
        val summary = meta?.string("description")?.ifBlank { null }
        val publisher = meta?.get("publisher").extractNames().firstOrNull()
        val language = meta?.get("language").extractStrings().firstOrNull()
        val updated = meta?.string("modified") ?: meta?.string("published")
        val categories = meta?.get("subject").extractNames()

        val images = pub["images"].asJsonObjects()
        var coverUrl: String? = null
        var thumbnailUrl: String? = null
        for (img in images) {
            val href = img.string("href")?.takeIf { it.isNotBlank() } ?: continue
            val resolved = OpdsUrlResolver.resolve(baseUrl, href)
            val width = img.int("width")
            if (coverUrl == null) {
                coverUrl = resolved
            }
            if (thumbnailUrl == null || (width != null && width <= 400)) {
                thumbnailUrl = resolved
            }
        }

        val acquisitions = mutableListOf<OpdsAcquisition>()
        var navigationHref: String? = null
        for (link in pub["links"].asJsonObjects()) {
            val href = link.string("href")?.takeIf { it.isNotBlank() } ?: continue
            val resolved = OpdsUrlResolver.resolve(baseUrl, href)
            val rels = link.rels()
            val type = link.string("type")
            val linkTitle = link.string("title")

            val acqRel = rels.firstOrNull { it.startsWith("http://opds-spec.org/acquisition") }
            if (acqRel != null) {
                val classified = OpdsFormatClassifier.classify(type, resolved)
                acquisitions.add(
                    OpdsAcquisition(
                        href = resolved,
                        mimeType = type,
                        rel = acqRel,
                        title = linkTitle,
                        format = classified.format,
                        formatLabel = classified.label,
                        lengthBytes = (link["properties"] as? JsonObject)?.long("length"),
                    ),
                )
            } else if ("self" in rels && type?.contains("opds+json", ignoreCase = true) == true) {
                if (navigationHref == null) navigationHref = resolved
            }
        }

        return OpdsEntry(
            id = id,
            title = title,
            subtitle = subtitle,
            authors = authors,
            summary = summary,
            publisher = publisher,
            language = language,
            updated = updated,
            categories = categories,
            coverUrl = coverUrl,
            thumbnailUrl = thumbnailUrl,
            navigationHref = if (acquisitions.isEmpty()) navigationHref else null,
            acquisitions = acquisitions,
        )
    }

    private fun JsonElement?.asJsonObjects(): List<JsonObject> = when (this) {
        is JsonArray -> mapNotNull { it as? JsonObject }
        is JsonObject -> listOf(this)
        else -> emptyList()
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim()

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.long(key: String): Long? =
        (this[key] as? JsonPrimitive)?.longOrNull

    private fun JsonObject?.extractLocalizedString(key: String): String? {
        val elem = this?.get(key) ?: return null
        return when (elem) {
            is JsonPrimitive -> elem.contentOrNull?.trim()
            is JsonObject -> {
                (elem["en"] as? JsonPrimitive)?.contentOrNull?.trim()
                    ?: elem.values.firstNotNullOfOrNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
            }
            else -> null
        }
    }

    private fun JsonElement?.extractStrings(): List<String> = when (this) {
        is JsonPrimitive -> listOfNotNull(contentOrNull?.trim()?.ifBlank { null })
        is JsonArray -> mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.ifBlank { null } }
        else -> emptyList()
    }

    private fun JsonElement?.extractNames(): List<String> = when (this) {
        is JsonPrimitive -> listOfNotNull(contentOrNull?.trim()?.ifBlank { null })
        is JsonObject -> listOfNotNull(extractLocalizedString("name")?.ifBlank { null })
        is JsonArray -> flatMap { it.extractNames() }
        else -> emptyList()
    }

    private fun JsonObject.rels(): Set<String> = when (val elem = this["rel"]) {
        is JsonPrimitive -> elem.contentOrNull?.trim()?.lowercase()?.let { setOf(it) } ?: emptySet()
        is JsonArray -> elem.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase() }.toSet()
        else -> emptySet()
    }
}
