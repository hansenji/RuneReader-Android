package dev.vikingsen.runereader.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import dev.vikingsen.runereader.core.database.entity.InstalledDictionaryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DictionaryDao {
    @Query("SELECT * FROM installed_dictionaries ORDER BY priority ASC, installedAtEpochMs ASC")
    fun observeAll(): Flow<List<InstalledDictionaryEntity>>

    @Query("SELECT * FROM installed_dictionaries ORDER BY priority ASC, installedAtEpochMs ASC")
    suspend fun getAll(): List<InstalledDictionaryEntity>

    @Query("SELECT * FROM installed_dictionaries WHERE isEnabled = 1 ORDER BY priority ASC, installedAtEpochMs ASC")
    suspend fun getEnabled(): List<InstalledDictionaryEntity>

    @Query("SELECT * FROM installed_dictionaries WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): InstalledDictionaryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: InstalledDictionaryEntity)

    @Query("UPDATE installed_dictionaries SET isEnabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("DELETE FROM installed_dictionaries WHERE id = :id")
    suspend fun deleteById(id: String)
}
