package dev.vikingsen.runereader.core.preferences

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.core.okio.OkioSerializer
import androidx.datastore.core.okio.OkioStorage
import com.google.crypto.tink.Aead
import com.google.crypto.tink.InsecureSecretKeyAccess
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.TinkJsonProtoKeysetFormat
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.PredefinedAeadParameters
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.security.GeneralSecurityException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okio.BufferedSink
import okio.BufferedSource
import okio.FileSystem
import okio.Path

class JvmTinkTokenStorage(
    configDir: Path = JvmPreferencesPaths.defaultConfigDir(),
    fileSystem: FileSystem = FileSystem.SYSTEM,
) : TokenStorage {

    private val dataStore: DataStore<SecureTokenStore> = createDataStore(configDir, fileSystem)

    override val tokensByServerFlow: Flow<Map<String, SecureTokens>> =
        dataStore.data.map { it.normalized() }

    override suspend fun getAllTokens(): Map<String, SecureTokens> =
        dataStore.data.first().normalized()

    override suspend fun getTokens(serverId: String): SecureTokens =
        getAllTokens()[serverId] ?: SecureTokens()

    override suspend fun saveTokens(serverId: String, tokens: SecureTokens) {
        dataStore.updateData { current ->
            val updated = current.normalized().toMutableMap()
            updated[serverId] = tokens
            SecureTokenStore(
                tokensByServer = updated,
                opdsPasswordsByCatalog = current.opdsPasswordsByCatalog,
                kosyncPassword = current.kosyncPassword,
            )
        }
    }

    override suspend fun clearAuthTokens(serverId: String) {
        dataStore.updateData { current ->
            val updated = current.normalized().toMutableMap()
            val existing = updated[serverId] ?: SecureTokens()
            updated[serverId] = existing.copy(
                accessToken = null,
                refreshToken = null,
            )
            SecureTokenStore(
                tokensByServer = updated,
                opdsPasswordsByCatalog = current.opdsPasswordsByCatalog,
                kosyncPassword = current.kosyncPassword,
            )
        }
    }

    override suspend fun removeServerTokens(serverId: String) {
        dataStore.updateData { current ->
            val updated = current.normalized().toMutableMap()
            updated.remove(serverId)
            SecureTokenStore(
                tokensByServer = updated,
                opdsPasswordsByCatalog = current.opdsPasswordsByCatalog,
                kosyncPassword = current.kosyncPassword,
            )
        }
    }

    override suspend fun clearAll() {
        dataStore.updateData { current ->
            SecureTokenStore(
                opdsPasswordsByCatalog = current.opdsPasswordsByCatalog,
                kosyncPassword = current.kosyncPassword,
            )
        }
    }

    override suspend fun getOpdsPassword(catalogId: String): String? =
        dataStore.data.first().opdsPasswordsByCatalog[catalogId]

    override suspend fun saveOpdsPassword(catalogId: String, password: String) {
        dataStore.updateData { current ->
            val updated = current.opdsPasswordsByCatalog.toMutableMap()
            updated[catalogId] = password
            SecureTokenStore(
                tokensByServer = current.normalized(),
                opdsPasswordsByCatalog = updated,
                kosyncPassword = current.kosyncPassword,
            )
        }
    }

    override suspend fun removeOpdsPassword(catalogId: String) {
        dataStore.updateData { current ->
            val updated = current.opdsPasswordsByCatalog.toMutableMap()
            updated.remove(catalogId)
            SecureTokenStore(
                tokensByServer = current.normalized(),
                opdsPasswordsByCatalog = updated,
                kosyncPassword = current.kosyncPassword,
            )
        }
    }

    override suspend fun getKosyncPassword(): String? =
        dataStore.data.first().kosyncPassword

    override suspend fun saveKosyncPassword(password: String) {
        dataStore.updateData { current ->
            SecureTokenStore(
                tokensByServer = current.normalized(),
                opdsPasswordsByCatalog = current.opdsPasswordsByCatalog,
                kosyncPassword = password,
            )
        }
    }

    override suspend fun removeKosyncPassword() {
        dataStore.updateData { current ->
            SecureTokenStore(
                tokensByServer = current.normalized(),
                opdsPasswordsByCatalog = current.opdsPasswordsByCatalog,
                kosyncPassword = null,
            )
        }
    }

    private class EncryptedTokensSerializer(
        private val aead: Aead,
    ) : OkioSerializer<SecureTokenStore> {
        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        override val defaultValue: SecureTokenStore = SecureTokenStore()

        override suspend fun readFrom(source: BufferedSource): SecureTokenStore {
            val ciphertext = source.readByteArray()
            if (ciphertext.isEmpty()) return defaultValue
            return try {
                val plaintext = aead.decrypt(ciphertext, ASSOCIATED_DATA).decodeToString()
                if (plaintext.isBlank()) {
                    defaultValue
                } else {
                    json.decodeFromString(SecureTokenStore.serializer(), plaintext)
                }
            } catch (e: GeneralSecurityException) {
                throw CorruptionException("Cannot decrypt tokens.", e)
            } catch (e: SerializationException) {
                throw CorruptionException("Cannot deserialize decrypted tokens.", e)
            }
        }

        override suspend fun writeTo(t: SecureTokenStore, sink: BufferedSink) {
            val plaintext = json.encodeToString(SecureTokenStore.serializer(), t).encodeToByteArray()
            val ciphertext = aead.encrypt(plaintext, ASSOCIATED_DATA)
            sink.write(ciphertext)
        }
    }

    companion object {
        internal const val KEYSET_FILE_NAME = "runereader_tink_keyset.json"
        internal const val TOKENS_FILE_NAME = "secure_tokens.pb"
        private val ASSOCIATED_DATA = "runereader_auth_tokens".encodeToByteArray()

        private fun createDataStore(
            configDir: Path,
            fileSystem: FileSystem,
        ): DataStore<SecureTokenStore> {
            fileSystem.createDirectories(configDir)
            val aead = loadOrCreateAead(configDir)
            return DataStoreFactory.create(
                storage = OkioStorage(
                    fileSystem = fileSystem,
                    serializer = EncryptedTokensSerializer(aead),
                    producePath = { configDir / TOKENS_FILE_NAME },
                ),
                corruptionHandler = ReplaceFileCorruptionHandler { SecureTokenStore() },
            )
        }

        private fun loadOrCreateAead(configDir: Path): Aead {
            AeadConfig.register()
            val keysetFile = (configDir / KEYSET_FILE_NAME).toFile()
            val tokensFile = (configDir / TOKENS_FILE_NAME).toFile()
            val handle = try {
                if (keysetFile.exists()) {
                    val serialized = keysetFile.readText(Charsets.UTF_8)
                    TinkJsonProtoKeysetFormat.parseKeyset(
                        serialized,
                        RegistryConfiguration.get(),
                        InsecureSecretKeyAccess.get(),
                    )
                } else {
                    generateAndPersistKeyset(keysetFile)
                }
            } catch (_: GeneralSecurityException) {
                keysetFile.delete()
                tokensFile.delete()
                generateAndPersistKeyset(keysetFile)
            } catch (_: IOException) {
                keysetFile.delete()
                tokensFile.delete()
                generateAndPersistKeyset(keysetFile)
            }
            return handle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
        }

        private fun generateAndPersistKeyset(keysetFile: File): KeysetHandle {
            val handle = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, RegistryConfiguration.get())
            val serialized = TinkJsonProtoKeysetFormat.serializeKeyset(
                handle,
                RegistryConfiguration.get(),
                InsecureSecretKeyAccess.get(),
            )
            keysetFile.parentFile?.mkdirs()
            keysetFile.writeText(serialized, Charsets.UTF_8)
            restrictPermissions0600(keysetFile)
            return handle
        }

        private fun restrictPermissions0600(file: File) {
            runCatching {
                Files.setPosixFilePermissions(
                    file.toPath(),
                    PosixFilePermissions.fromString("rw-------"),
                )
            }
        }
    }
}
