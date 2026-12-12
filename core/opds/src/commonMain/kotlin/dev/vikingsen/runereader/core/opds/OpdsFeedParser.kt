package dev.vikingsen.runereader.core.opds

import dev.vikingsen.runereader.core.model.OpdsFeed

object OpdsFeedParser {

    /**
     * Auto-detects OPDS 2.0 (JSON) vs OPDS 1.2 (Atom XML) and parses into an [OpdsFeed].
     */
    fun parse(
        body: String,
        baseUrl: String,
        contentType: String? = null,
    ): Result<OpdsFeed> = runCatching {
        val trimmed = body.trimStart()
        require(trimmed.isNotEmpty()) { "OPDS feed response is empty" }

        val typeLower = contentType?.lowercase().orEmpty()
        val isJson = typeLower.contains("json") || trimmed.startsWith("{")
        if (isJson) {
            Opds2Parser.parse(trimmed, baseUrl)
        } else {
            Opds1Parser.parse(trimmed, baseUrl)
        }
    }
}
