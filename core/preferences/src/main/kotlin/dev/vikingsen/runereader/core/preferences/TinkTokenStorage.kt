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
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

class TinkTokenStorage(context: Context) : TokenStorage {

    private val appContext = context.applicationContext ?: context

    private val dataStore: DataStore<SecureTokens> = createDataStore(appContext)

    override val tokensFlow: Flow<SecureTokens>
        get() = dataStore.data

    override suspend fun getTokens(): SecureTokens = dataStore.data.first()

    override suspend fun saveTokens(tokens: SecureTokens) {
        dataStore.updateData { tokens }
    }

    override suspend fun clearAuthTokens() {
        dataStore.updateData { current ->
            current.copy(
                accessToken = null,
                refreshToken = null,
            )
        }
    }

    override suspend fun clearAll() {
        dataStore.updateData { SecureTokens() }
    }

    private object SecureTokensSerializer : Serializer<SecureTokens> {
        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        override val defaultValue: SecureTokens = SecureTokens()

        override suspend fun readFrom(input: InputStream): SecureTokens {
            val content = input.readBytes().decodeToString()
            if (content.isBlank()) return defaultValue
            return try {
                json.decodeFromString(SecureTokens.serializer(), content)
            } catch (e: SerializationException) {
                throw CorruptionException("Cannot read encrypted tokens.", e)
            }
        }

        override suspend fun writeTo(t: SecureTokens, output: OutputStream) {
            val encoded = json.encodeToString(SecureTokens.serializer(), t)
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

        private fun createDataStore(context: Context): DataStore<SecureTokens> {
            val aead = createAead(context)
            val encryptedSerializer = AeadSerializer(
                aead = aead,
                wrappedSerializer = SecureTokensSerializer,
                associatedData = ASSOCIATED_DATA,
            )
            return DataStoreFactory.create(
                serializer = encryptedSerializer,
                corruptionHandler = ReplaceFileCorruptionHandler { SecureTokens() },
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
            if (isRobolectricEnvironment()) {
                builder.doNotUseKeystore()
            } else {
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
