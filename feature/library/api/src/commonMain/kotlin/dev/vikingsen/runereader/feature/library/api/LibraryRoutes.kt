package dev.vikingsen.runereader.feature.library.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data class LibraryRoute(val showLocalTab: Boolean = false) : NavKey

@Serializable
data class SeriesDetailRoute(val seriesId: Int) : NavKey

@Serializable
data class CollectionDetailRoute(val collectionId: Int, val title: String) : NavKey

@Serializable
data class ReadingListDetailRoute(val readingListId: Int, val title: String) : NavKey
