package dev.vikingsen.runereader.data.repository

import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow

class SettingsRepositoryImpl(
    private val preferencesManager: PreferencesManager,
) : SettingsRepository {

    override fun observePreferences(): Flow<AppPreferences> = preferencesManager.preferencesFlow

    override suspend fun updatePreferences(transform: (AppPreferences) -> AppPreferences) {
        preferencesManager.updatePreferences(transform)
    }
}
