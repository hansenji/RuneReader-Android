package dev.vikingsen.runereader.core.model

data class LocalComic(
    val id: Long = 0L,
    val uri: String,
    val title: String,
    val pageCount: Int,
    val coverCachePath: String? = null,
    val lastOpenedAtEpochMs: Long,
    val createdAtEpochMs: Long,
    val currentPage: Int = 0,
    val kosyncHash: String? = null,
    val sourceOpdsCatalogId: String? = null,
)
