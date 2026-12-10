package dev.vikingsen.runereader.core.epub

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.parser.Parser

internal object EpubTocParser {
    fun parseNav(html: String, navHref: String): List<EpubTocEntry> {
        val doc = Ksoup.parse(html)
        val navDir = EpubPathUtils.parentDirectory(navHref)

        val navElements = doc.select("nav")
        val tocNav = navElements.firstOrNull { nav ->
            val epubType = nav.attr("epub:type").lowercase().split(Regex("\\s+"))
            val role = nav.attr("role").trim().lowercase()
            "toc" in epubType || role == "doc-toc"
        } ?: navElements.firstOrNull { it.selectFirst("ol") != null }
            ?: return emptyList()

        val rootOl = tocNav.children().firstOrNull { it.tagName().equals("ol", ignoreCase = true) }
            ?: tocNav.selectFirst("ol")
            ?: return emptyList()

        return parseNavList(rootOl, navDir)
    }

    private fun parseNavList(ol: Element, navDir: String): List<EpubTocEntry> {
        val entries = mutableListOf<EpubTocEntry>()
        for (child in ol.children()) {
            if (!child.tagName().equals("li", ignoreCase = true)) continue
            val link = child.children().firstOrNull { it.tagName().equals("a", ignoreCase = true) }
            val labelElement = link
                ?: child.children().firstOrNull { it.tagName().equals("span", ignoreCase = true) }
            val nestedOl = child.children().firstOrNull { it.tagName().equals("ol", ignoreCase = true) }
            val nestedEntries = if (nestedOl != null) parseNavList(nestedOl, navDir) else emptyList()

            val title = labelElement?.text()?.trim().orEmpty()
            val rawHref = link?.attr("href")?.trim().orEmpty()
            if (title.isEmpty() && nestedEntries.isEmpty()) continue

            if (rawHref.isNotEmpty()) {
                val (pathPart, fragment) = EpubPathUtils.splitHrefAndFragment(rawHref)
                val resolvedHref = if (pathPart.isEmpty()) {
                    EpubPathUtils.normalizePath(navDir)
                } else {
                    EpubPathUtils.resolveRelativePath(navDir, pathPart)
                }
                entries.add(
                    EpubTocEntry(
                        title = title.ifEmpty { resolvedHref.substringAfterLast('/') },
                        href = resolvedHref,
                        fragment = fragment,
                        children = nestedEntries,
                    ),
                )
            } else if (title.isNotEmpty()) {
                val fallbackHref = nestedEntries.firstOrNull()?.href.orEmpty()
                entries.add(
                    EpubTocEntry(
                        title = title,
                        href = fallbackHref,
                        fragment = null,
                        children = nestedEntries,
                    ),
                )
            } else {
                entries.addAll(nestedEntries)
            }
        }
        return entries
    }

    fun parseNcx(xml: String, ncxHref: String): List<EpubTocEntry> {
        val doc = Ksoup.parse(xml, Parser.xmlParser())
        val ncxDir = EpubPathUtils.parentDirectory(ncxHref)

        val navMap = doc.getAllElements().firstOrNull { localName(it) == "navmap" }
            ?: return emptyList()

        return parseNavPoints(navMap, ncxDir)
    }

    private fun parseNavPoints(container: Element, ncxDir: String): List<EpubTocEntry> {
        val entries = mutableListOf<EpubTocEntry>()
        for (child in container.children()) {
            if (localName(child) != "navpoint") continue
            val navLabel = child.children().firstOrNull { localName(it) == "navlabel" }
            val title = navLabel?.children()
                ?.firstOrNull { localName(it) == "text" }
                ?.text()
                ?.trim()
                .orEmpty()
            val content = child.children().firstOrNull { localName(it) == "content" }
            val rawSrc = content?.attr("src")?.trim().orEmpty()
            val nested = parseNavPoints(child, ncxDir)

            if (rawSrc.isEmpty() && title.isEmpty() && nested.isEmpty()) continue

            val (pathPart, fragment) = EpubPathUtils.splitHrefAndFragment(rawSrc)
            val resolvedHref = if (pathPart.isNotEmpty()) {
                EpubPathUtils.resolveRelativePath(ncxDir, pathPart)
            } else {
                nested.firstOrNull()?.href.orEmpty()
            }

            entries.add(
                EpubTocEntry(
                    title = title.ifEmpty { resolvedHref.substringAfterLast('/') },
                    href = resolvedHref,
                    fragment = fragment,
                    children = nested,
                ),
            )
        }
        return entries
    }

    fun resolveTocAndSpineTitles(
        rawToc: List<EpubTocEntry>,
        spine: List<EpubSpineItem>,
    ): Pair<List<EpubTocEntry>, List<EpubSpineItem>> {
        val exactIndexByHref = HashMap<String, Int>(spine.size)
        val lowerIndexByHref = HashMap<String, Int>(spine.size)
        for (item in spine) {
            exactIndexByHref.putIfAbsent(item.href, item.index)
            lowerIndexByHref.putIfAbsent(item.href.lowercase(), item.index)
        }

        val titleBySpineIndex = HashMap<Int, String>()

        fun resolveEntries(entries: List<EpubTocEntry>): List<EpubTocEntry> =
            entries.map { entry ->
                val directSpineIndex = exactIndexByHref[entry.href]
                    ?: lowerIndexByHref[entry.href.lowercase()]
                if (directSpineIndex != null && entry.title.isNotBlank()) {
                    titleBySpineIndex.putIfAbsent(directSpineIndex, entry.title)
                }
                val resolvedChildren = resolveEntries(entry.children)
                val spineIndex = directSpineIndex
                    ?: resolvedChildren.firstOrNull { it.spineIndex != null }?.spineIndex
                if (directSpineIndex == null && spineIndex != null && entry.title.isNotBlank()) {
                    titleBySpineIndex.putIfAbsent(spineIndex, entry.title)
                }
                entry.copy(
                    spineIndex = spineIndex,
                    children = resolvedChildren,
                )
            }

        val resolvedToc = if (rawToc.isNotEmpty()) {
            resolveEntries(rawToc)
        } else {
            spine.map { item ->
                EpubTocEntry(
                    title = item.title ?: "Chapter ${item.index + 1}",
                    href = item.href,
                    fragment = null,
                    spineIndex = item.index,
                )
            }
        }

        val updatedSpine = spine.map { item ->
            if (item.title.isNullOrBlank()) {
                val tocTitle = titleBySpineIndex[item.index]
                if (tocTitle != null) item.copy(title = tocTitle) else item
            } else {
                item
            }
        }

        return resolvedToc to updatedSpine
    }

    private fun localName(element: Element): String {
        val tag = element.tagName().lowercase()
        val colon = tag.indexOf(':')
        return if (colon >= 0) tag.substring(colon + 1) else tag
    }
}
