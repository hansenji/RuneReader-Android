package dev.vikingsen.runereader.core.model

enum class OpdsServerType {
    /** Standard OPDS 1.2/2.0 catalog without a built-in KOSync endpoint. */
    GENERIC,

    /** Calibre-Web-Automated: supports KOSync at <origin>/kosync using HTTP Basic Auth. */
    CALIBRE_WEB_AUTOMATED,

    /** Kavita: supports KOReader Sync at <origin>/api/koreader/<AuthKey>. */
    KAVITA,
}

data class OpdsCatalogProfile(
    val id: String,
    val name: String,
    val catalogUrl: String,
    val username: String? = null,
    val createdAtEpochMs: Long = 0L,
    val serverType: OpdsServerType = OpdsServerType.GENERIC,
    val kosyncEnabled: Boolean = false,
    val kosyncUrlOverride: String? = null,
) {
    val requiresAuth: Boolean
        get() = !username.isNullOrBlank()

    val supportsBuiltInKosync: Boolean
        get() = serverType == OpdsServerType.CALIBRE_WEB_AUTOMATED || serverType == OpdsServerType.KAVITA

    fun resolvedKosyncUrl(): String? {
        val override = kosyncUrlOverride?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() }
        if (override != null) return override
        val cleanCatalog = catalogUrl.trim().trimEnd('/')
        if (cleanCatalog.isBlank()) return null
        return when (serverType) {
            OpdsServerType.CALIBRE_WEB_AUTOMATED -> {
                val base = cleanCatalog.replace(Regex("/opds(/.*)?$", RegexOption.IGNORE_CASE), "")
                "$base/kosync"
            }
            OpdsServerType.KAVITA -> {
                if (cleanCatalog.contains("/api/opds/", ignoreCase = true)) {
                    cleanCatalog.replace(Regex("/api/opds/", RegexOption.IGNORE_CASE), "/api/koreader/")
                } else {
                    null
                }
            }
            OpdsServerType.GENERIC -> null
        }
    }
}

data class OpdsImage(
    val catalogId: String,
    val url: String,
)

enum class OpdsFeedVersion {
    OPDS_1,
    OPDS_2,
}

data class OpdsSearchLink(
    val href: String,
    val type: String? = null,
    val isTemplate: Boolean = false,
) {
    val isOpenSearchDescription: Boolean
        get() = type?.contains("opensearchdescription", ignoreCase = true) == true
}

data class OpdsAcquisition(
    val href: String,
    val mimeType: String? = null,
    val rel: String = "http://opds-spec.org/acquisition",
    val title: String? = null,
    val format: ContentFormat? = null,
    val formatLabel: String = "FILE",
    val lengthBytes: Long? = null,
) {
    val isSupported: Boolean
        get() = format != null && format != ContentFormat.UNKNOWN
}

data class OpdsEntry(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val authors: List<String> = emptyList(),
    val summary: String? = null,
    val publisher: String? = null,
    val language: String? = null,
    val updated: String? = null,
    val categories: List<String> = emptyList(),
    val coverUrl: String? = null,
    val thumbnailUrl: String? = null,
    val navigationHref: String? = null,
    val navigationCount: Int? = null,
    val acquisitions: List<OpdsAcquisition> = emptyList(),
) {
    val isNavigation: Boolean
        get() = acquisitions.isEmpty() && !navigationHref.isNullOrBlank()

    val isPublication: Boolean
        get() = acquisitions.isNotEmpty()

    val supportedAcquisitions: List<OpdsAcquisition>
        get() = acquisitions.filter { it.isSupported }

    val preferredImageUrl: String?
        get() = thumbnailUrl ?: coverUrl
}

data class OpdsFacet(
    val title: String,
    val href: String,
    val isActive: Boolean = false,
    val count: Int? = null,
)

data class OpdsFacetGroup(
    val title: String,
    val facets: List<OpdsFacet>,
)

data class OpdsFeed(
    val version: OpdsFeedVersion,
    val url: String,
    val title: String,
    val subtitle: String? = null,
    val selfUrl: String? = null,
    val startUrl: String? = null,
    val nextPageUrl: String? = null,
    val previousPageUrl: String? = null,
    val searchLink: OpdsSearchLink? = null,
    val facets: List<OpdsFacetGroup> = emptyList(),
    val entries: List<OpdsEntry> = emptyList(),
) {
    val hasMorePages: Boolean
        get() = !nextPageUrl.isNullOrBlank()

    val supportsSearch: Boolean
        get() = searchLink != null
}
