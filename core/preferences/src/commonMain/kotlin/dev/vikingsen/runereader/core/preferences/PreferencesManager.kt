package dev.vikingsen.runereader.core.preferences

import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.OpdsCatalogProfile
import dev.vikingsen.runereader.core.model.ServerProfile
import kotlinx.coroutines.flow.Flow

interface PreferencesManager {
    val preferencesFlow: Flow<AppPreferences>
    suspend fun getPreferences(): AppPreferences
    suspend fun getServerUrl(): String?
    suspend fun getServerUrl(serverId: String): String?
    suspend fun getServerProfile(serverId: String): ServerProfile?
    suspend fun getOpdsCatalog(catalogId: String): OpdsCatalogProfile? =
        getPreferences().opdsCatalogs.firstOrNull { it.id == catalogId }
    suspend fun updatePreferences(transform: (AppPreferences) -> AppPreferences)
    suspend fun setSessionMetadata(serverUrl: String, username: String, isLocalOnly: Boolean)
}
