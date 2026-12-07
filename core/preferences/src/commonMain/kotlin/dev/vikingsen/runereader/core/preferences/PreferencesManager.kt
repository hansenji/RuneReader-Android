package dev.vikingsen.runereader.core.preferences

import dev.vikingsen.runereader.core.model.AppPreferences
import kotlinx.coroutines.flow.Flow

interface PreferencesManager {
    val preferencesFlow: Flow<AppPreferences>
    suspend fun getPreferences(): AppPreferences
    suspend fun getServerUrl(): String?
    suspend fun updatePreferences(transform: (AppPreferences) -> AppPreferences)
    suspend fun setSessionMetadata(serverUrl: String, username: String, isLocalOnly: Boolean)
}
