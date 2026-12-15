package dev.vikingsen.runereader.core.preferences

import android.content.Context
import android.os.Build
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.tink.AeadSerializer
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.config.TinkConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.GeneralSecurityException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

class TinkTokenStorage(context: Context) : TokenStorage {

    private val appContext = context.applicationContext ?: context

    private val dataStore: DataStore<SecureTokenStore> = createDataStore(appContext)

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

    private object SecureTokenStoreSerializer : Serializer<SecureTokenStore> {
        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        override val defaultValue: SecureTokenStore = SecureTokenStore()

        override suspend fun readFrom(input: InputStream): SecureTokenStore {
            val content = input.readBytes().decodeToString()
            if (content.isBlank()) return defaultValue
            return try {
                json.decodeFromString(SecureTokenStore.serializer(), content)
            } catch (e: SerializationException) {
                throw CorruptionException("Cannot read encrypted tokens.", e)
            }
        }

        override suspend fun writeTo(t: SecureTokenStore, output: OutputStream) {
            val encoded = json.encodeToString(SecureTokenStore.serializer(), t)
            output.write(encoded.encodeToByteArray())
        }
    }

    companion object {
        private const val MASTER_KEY_URI = "android-keystore://runereader_datastore_master_key"
        private const val KEYSET_NAME = "runereader_tink_keyset"
        private const val PREF_FILE_NAME = "runereader_tink_prefs"
        private const val KEY_TEMPLATE_NAME = "AES256_GCM"
        private const val TOKENS_FILE_NAME = "secure_tokens.pb"
        private val ASSOCIATED_DATA = "runereader_auth_tokens".encodeToByteArray()

        private fun createDataStore(context: Context): DataStore<SecureTokenStore> {
            val aead = createAead(context)
            val encryptedSerializer = AeadSerializer(
                aead = aead,
                wrappedSerializer = SecureTokenStoreSerializer,
                associatedData = ASSOCIATED_DATA,
            )
            return DataStoreFactory.create(
                serializer = encryptedSerializer,
                corruptionHandler = ReplaceFileCorruptionHandler { SecureTokenStore() },
                produceFile = { File(context.filesDir, TOKENS_FILE_NAME) },
            )
        }

        private fun createAead(context: Context): Aead {
            TinkConfig.register()
            return try {
                buildKeysetManager(context)
                    .keysetHandle
                    .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
            } catch (_: GeneralSecurityException) {
                resetCorruptedKeyset(context)
                buildKeysetManager(context)
                    .keysetHandle
                    .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
            } catch (_: IOException) {
                resetCorruptedKeyset(context)
                buildKeysetManager(context)
                    .keysetHandle
                    .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
            }
        }

        private fun buildKeysetManager(context: Context): AndroidKeysetManager {
            val builder = AndroidKeysetManager.Builder()
                .withSharedPref(context, KEYSET_NAME, PREF_FILE_NAME)
                .withKeyTemplate(KeyTemplates.get(KEY_TEMPLATE_NAME))
            // Robolectric has no Android Keystore: leaving the master key unset keeps the keyset unencrypted there.
            if (!isRobolectricEnvironment()) {
                builder.withMasterKeyUri(MASTER_KEY_URI)
            }
            return builder.build()
        }

        private fun resetCorruptedKeyset(context: Context) {
            context.getSharedPreferences(PREF_FILE_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit()
            File(context.filesDir, TOKENS_FILE_NAME).delete()
        }

        private fun isRobolectricEnvironment(): Boolean =
            Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
    }
}
