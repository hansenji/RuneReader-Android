package dev.vikingsen.runereader.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import dev.vikingsen.runereader.core.model.InstalledDictionary

@Entity(
    tableName = "installed_dictionaries",
    indices = [
        Index(value = ["languageCode"]),
        Index(value = ["isEnabled", "priority"]),
    ],
)
data class InstalledDictionaryEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    val languageCode: String,
    val targetLanguageCode: String,
    val wordCount: Int,
    val sizeBytes: Long,
    val isEnabled: Boolean,
    val priority: Int,
    val sourceUrl: String?,
    val directoryPath: String,
    val installedAtEpochMs: Long,
) {
    fun toModel(): InstalledDictionary = InstalledDictionary(
        id = id,
        name = name,
        languageCode = languageCode,
        targetLanguageCode = targetLanguageCode,
        wordCount = wordCount,
        sizeBytes = sizeBytes,
        isEnabled = isEnabled,
        priority = priority,
        sourceUrl = sourceUrl,
        directoryPath = directoryPath,
        installedAtEpochMs = installedAtEpochMs,
    )

    companion object {
        fun fromModel(model: InstalledDictionary): InstalledDictionaryEntity = InstalledDictionaryEntity(
            id = model.id,
            name = model.name,
            languageCode = model.languageCode,
            targetLanguageCode = model.targetLanguageCode,
            wordCount = model.wordCount,
            sizeBytes = model.sizeBytes,
            isEnabled = model.isEnabled,
            priority = model.priority,
            sourceUrl = model.sourceUrl,
            directoryPath = model.directoryPath,
            installedAtEpochMs = model.installedAtEpochMs,
        )
    }
}
