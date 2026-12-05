package dev.vikingsen.runereader.domain.repository

import dev.vikingsen.runereader.core.model.AppPreferences
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    fun observePreferences(): Flow<AppPreferences>

    suspend fun updatePreferences(transform: (AppPreferences) -> AppPreferences)
}
