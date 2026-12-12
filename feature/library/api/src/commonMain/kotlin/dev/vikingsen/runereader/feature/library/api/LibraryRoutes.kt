package dev.vikingsen.runereader.feature.library.api

import androidx.navigation3.runtime.NavKey
import dev.vikingsen.runereader.core.model.DEFAULT_LEGACY_SERVER_ID
import kotlinx.serialization.Serializable

@Serializable
data class LibraryRoute(val showLocalTab: Boolean = false) : NavKey

@Serializable
data class SeriesDetailRoute(
    val seriesId: Int,
    val serverId: String = DEFAULT_LEGACY_SERVER_ID,
) : NavKey

@Serializable
data class CollectionDetailRoute(
    val collectionId: Int,
    val title: String,
    val serverId: String = DEFAULT_LEGACY_SERVER_ID,
) : NavKey

@Serializable
data class ReadingListDetailRoute(
    val readingListId: Int,
    val title: String,
    val serverId: String = DEFAULT_LEGACY_SERVER_ID,
) : NavKey
