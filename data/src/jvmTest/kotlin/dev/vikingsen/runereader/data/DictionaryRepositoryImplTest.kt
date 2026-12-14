package dev.vikingsen.runereader.data

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import dev.vikingsen.runereader.core.database.RuneReaderDatabase
import dev.vikingsen.runereader.core.dictionary.StarDictEngine
import dev.vikingsen.runereader.core.model.AppPreferences
import dev.vikingsen.runereader.core.model.DictionaryCatalogEntry
import dev.vikingsen.runereader.core.model.DictionaryLookupSource
import dev.vikingsen.runereader.core.model.ServerProfile
import dev.vikingsen.runereader.core.network.DictionaryRemoteDataSource
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.data.offline.AppStorageProvider
import dev.vikingsen.runereader.data.repository.DictionaryRepositoryImpl
import dev.vikingsen.runereader.data.repository.JvmLocalComicUriHandler
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DictionaryRepositoryImplTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var database: RuneReaderDatabase
    private lateinit var storageProvider: AppStorageProvider
    private lateinit var preferencesManager: FakePreferencesManager

    @Before
    fun setup() {
        val dbFile = File(tempFolder.root, "dict_repo_test.db")
        database = Room.databaseBuilder<RuneReaderDatabase>(name = dbFile.absolutePath)
            .setDriver(BundledSQLiteDriver())
            .build()
        val filesDir = File(tempFolder.root, "files").apply { mkdirs() }.absolutePath.toPath()
        val cacheDir = File(tempFolder.root, "cache").apply { mkdirs() }.absolutePath.toPath()
        storageProvider = object : AppStorageProvider {
            override val fileSystem: FileSystem = FileSystem.SYSTEM
            override val filesDir: Path = filesDir
            override val cacheDir: Path = cacheDir
            override fun usableSpaceBytes(path: Path): Long = 1024L * 1024L * 1024L
        }
        preferencesManager = FakePreferencesManager()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `download catalog dictionary, lookup offline with language priority, disable, and delete`() = runTest {
        val enZipBytes = buildStarDictZipBytes(
            name = "dict-en-en",
            bookName = "English Dict",
            entries = listOf("gift" to "<p>A present or talent.</p>"),
        )
        val deZipBytes = buildStarDictZipBytes(
            name = "dict-de-de",
            bookName = "German Dict",
            entries = listOf("gift" to "<p>Poison (das Gift).</p>"),
        )

        val mockEngine = MockEngine { request ->
            when {
                request.url.toString().endsWith("dict-en-en.zip") -> respond(
                    content = enZipBytes,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Zip.toString()),
                )
                request.url.toString().endsWith("dict-de-de.zip") -> respond(
                    content = deZipBytes,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Zip.toString()),
                )
                else -> respond("Not Found", HttpStatusCode.NotFound)
            }
        }
        val repo = createRepository(mockEngine)

        val enEntry = DictionaryCatalogEntry(
            id = "reader-dict-en-en",
            name = "English (reader-dict)",
            languageCode = "en",
            downloadUrl = "https://www.reader-dict.com/file/en/dict-en-en.zip",
        )
        val deEntry = DictionaryCatalogEntry(
            id = "reader-dict-de-de",
            name = "German (reader-dict)",
            languageCode = "de",
            downloadUrl = "https://www.reader-dict.com/file/de/dict-de-de.zip",
        )

        val installedEn = repo.downloadDictionary(enEntry).getOrThrow()
        val installedDe = repo.downloadDictionary(deEntry).getOrThrow()
        assertEquals(2, repo.observeInstalledDictionaries().first().size)

        // German book prioritizes German dictionary first
        val deHits = repo.lookupOffline("Gift", bookLanguage = "de-DE")
        assertEquals(2, deHits.size)
        assertEquals("reader-dict-de-de", deHits.first().dictionaryId)
        assertTrue(deHits.first().definitions.first().text.contains("Poison"))

        // English book prioritizes English dictionary first
        val enHits = repo.lookupOffline("gift", bookLanguage = "en-US")
        assertEquals("reader-dict-en-en", enHits.first().dictionaryId)

        // Disabling excludes from lookup
        repo.setDictionaryEnabled(installedDe.id, enabled = false)
        val afterDisable = repo.lookupOffline("gift", bookLanguage = "de")
        assertEquals(1, afterDisable.size)
        assertEquals(installedEn.id, afterDisable.first().dictionaryId)

        // Deleting removes both DB record and disk folder
        val enDir = installedEn.directoryPath.toPath()
        assertTrue(FileSystem.SYSTEM.exists(enDir))
        repo.deleteDictionary(installedEn.id)
        assertFalse(FileSystem.SYSTEM.exists(enDir))
        assertEquals(1, repo.observeInstalledDictionaries().first().size)
    }

    @Test
    fun `import local zip archive and query Wiktionary fallback`() = runTest {
        val localZip = File(tempFolder.root, "dict-fr-fr.zip")
        localZip.writeBytes(
            buildStarDictZipBytes(
                name = "dict-fr-fr",
                bookName = "French Local",
                entries = listOf("bonjour" to "Hello, good day."),
            ),
        )

        val wiktionaryJson = """
            {
              "en": [
                {
                  "partOfSpeech": "Noun",
                  "definitions": [
                    {
                      "definition": "A <b>mysterious</b> symbol or letter.",
                      "examples": ["Ancient <i>runes</i> carved in stone."]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val mockEngine = MockEngine { request ->
            if (request.url.toString().contains("wiktionary.org")) {
                respond(
                    content = wiktionaryJson,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            } else {
                respond("Not found", HttpStatusCode.NotFound)
            }
        }
        val repo = createRepository(mockEngine)

        val imported = repo.importDictionaryArchive(localZip.toURI().toString()).getOrThrow()
        assertEquals("fr", imported.languageCode)
        assertEquals("French Local", imported.name)

        val offlineHits = repo.lookupOffline("Bonjour", bookLanguage = "fr")
        assertEquals(1, offlineHits.size)
        assertEquals("Hello, good day.", offlineHits.first().definitions.first().text)

        val wiktResult = repo.lookupWiktionary("rune", languageCode = "en-US").getOrThrow()
        assertNotNull(wiktResult)
        assertEquals(DictionaryLookupSource.WIKTIONARY, wiktResult!!.source)
        assertEquals("Noun", wiktResult.definitions.first().partOfSpeech)
        assertEquals("A mysterious symbol or letter.", wiktResult.definitions.first().text)
        assertEquals("Ancient runes carved in stone.", wiktResult.definitions.first().example)
    }

    private fun createRepository(mockEngine: MockEngine): DictionaryRepositoryImpl {
        val httpClient = HttpClient(mockEngine)
        val remote = DictionaryRemoteDataSource(httpClient, Json { ignoreUnknownKeys = true })
        return DictionaryRepositoryImpl(
            dictionaryDao = database.dictionaryDao(),
            starDictEngine = StarDictEngine(fileSystem = FileSystem.SYSTEM),
            remoteDataSource = remote,
            storageProvider = storageProvider,
            uriHandler = JvmLocalComicUriHandler(storageProvider),
            preferencesManager = preferencesManager,
        )
    }

    private fun buildStarDictZipBytes(
        name: String,
        bookName: String,
        entries: List<Pair<String, String>>,
    ): ByteArray {
        val dictOut = ByteArrayOutputStream()
        val idxOut = ByteArrayOutputStream()
        for ((word, def) in entries) {
            val offset = dictOut.size()
            val defBytes = def.encodeToByteArray()
            dictOut.write(defBytes)
            idxOut.write(word.encodeToByteArray())
            idxOut.write(0)
            idxOut.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(offset).array())
            idxOut.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(defBytes.size).array())
        }
        val idxBytes = idxOut.toByteArray()
        val dictBytes = dictOut.toByteArray()
        val ifo = """
            StarDict's dict ifo file
            version=2.4.2
            wordcount=${entries.size}
            idxfilesize=${idxBytes.size}
            bookname=$bookName
            sametypesequence=h
        """.trimIndent()

        val zipOut = ByteArrayOutputStream()
        ZipOutputStream(zipOut).use { zos ->
            zos.putNextEntry(ZipEntry("$name.ifo"))
            zos.write(ifo.encodeToByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("$name.idx"))
            zos.write(idxBytes)
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("$name.dict"))
            zos.write(dictBytes)
            zos.closeEntry()
        }
        return zipOut.toByteArray()
    }

    private class FakePreferencesManager : PreferencesManager {
        private val flow = MutableStateFlow(AppPreferences())
        override val preferencesFlow: Flow<AppPreferences> = flow
        override suspend fun getPreferences(): AppPreferences = flow.value
        override suspend fun getServerUrl(): String? = null
        override suspend fun getServerUrl(serverId: String): String? = null
        override suspend fun getServerProfile(serverId: String): ServerProfile? = null
        override suspend fun updatePreferences(transform: (AppPreferences) -> AppPreferences) {
            flow.value = transform(flow.value)
        }
        override suspend fun setSessionMetadata(serverUrl: String, username: String, isLocalOnly: Boolean) = Unit
    }
}
