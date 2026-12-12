package dev.vikingsen.runereader.core.opds

import com.fleeksoft.ksoup.Ksoup

object OpenSearchParser {

    /**
     * Extracts the best OPDS search URL template from an OpenSearch Description XML document.
     */
    fun parseSearchTemplate(xml: String, baseUrl: String): String? {
        val doc = Ksoup.parseXml(xml)
        val urls = doc.select("Url")
        if (urls.isEmpty()) return null

        val preferred = urls.firstOrNull { element ->
            val type = element.attr("type").lowercase()
            type.contains("application/atom+xml") && element.attr("template").isNotBlank()
        } ?: urls.firstOrNull { element ->
            val type = element.attr("type").lowercase()
            type.contains("application/opds+json") && element.attr("template").isNotBlank()
        } ?: urls.firstOrNull { element ->
            element.attr("template").isNotBlank()
        } ?: return null

        val rawTemplate = preferred.attr("template").trim()
        return OpdsUrlResolver.resolve(baseUrl, rawTemplate)
    }
}
