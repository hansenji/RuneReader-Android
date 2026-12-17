package dev.vikingsen.runereader.core.network

import dev.vikingsen.runereader.core.model.DictionaryDefinition
import dev.vikingsen.runereader.core.model.DictionaryLookupResult
import dev.vikingsen.runereader.core.model.DictionaryLookupSource
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.contentLength
import io.ktor.http.encodeURLPathPart
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okio.BufferedSink

class DictionaryHttpException(
    val statusCode: Int,
    override val message: String,
) : Exception(message)

class DictionaryRemoteDataSource(
    private val httpClient: HttpClient,
    private val json: Json,
) {
    suspend fun downloadArchive(
        url: String,
        sink: BufferedSink,
        onProgress: (bytesRead: Long, totalBytes: Long?) -> Unit = { _, _ -> },
    ): Result<Long> = runCatchingExceptCancellation {
        httpClient.prepareGet(url) {
            header(HttpHeaders.UserAgent, USER_AGENT)
        }.execute { response ->
            if (!response.status.isSuccess()) {
                throw DictionaryHttpException(
                    statusCode = response.status.value,
                    message = "Dictionary download failed with HTTP ${response.status.value}",
                )
            }
            val totalBytes = response.contentLength()
            val channel = response.bodyAsChannel()
            val buffer = ByteArray(16 * 1024)
            var totalWritten = 0L
            while (true) {
                val read = channel.readAvailable(buffer, 0, buffer.size)
                if (read == -1) break
                if (read > 0) {
                    sink.write(buffer, 0, read)
                    totalWritten += read
                    onProgress(totalWritten, totalBytes)
                }
            }
            // A dropped connection can also look like the end of the stream, leaving a truncated file.
            channel.closedCause?.let { throw it }
            sink.flush()
            totalWritten
        }
    }.withReadableConnectionError()

    /**
     * Queries the Wikimedia REST API for Wiktionary definitions:
     * `GET https://{lang}.wiktionary.org/api/rest_v1/page/definition/{word}`
     */
    suspend fun lookupWiktionary(
        word: String,
        languageCode: String,
    ): Result<DictionaryLookupResult?> = runCatchingExceptCancellation {
        val lang = languageCode.substringBefore('-').substringBefore('_').lowercase()
            .takeIf { it.length in 2..3 && it.all { ch -> ch.isLetter() } }
            ?: "en"
        val encodedWord = word.trim().encodeURLPathPart()
        val url = "https://$lang.wiktionary.org/api/rest_v1/page/definition/$encodedWord"

        val response = httpClient.get(url) {
            header(HttpHeaders.Accept, "application/json")
            header(HttpHeaders.UserAgent, USER_AGENT)
        }
        if (response.status.value == 404) {
            return@runCatchingExceptCancellation null
        }
        if (!response.status.isSuccess()) {
            throw DictionaryHttpException(
                statusCode = response.status.value,
                message = "Wiktionary lookup failed with HTTP ${response.status.value}",
            )
        }
        val body = response.bodyAsText()
        parseWiktionaryResponse(
            queryWord = word,
            languageCode = lang,
            jsonBody = body,
        )
    }

    internal fun parseWiktionaryResponse(
        queryWord: String,
        languageCode: String,
        jsonBody: String,
    ): DictionaryLookupResult? {
        val root = json.parseToJsonElement(jsonBody) as? JsonObject ?: return null
        val langArray = (root[languageCode] as? JsonArray)
            ?: root.values.firstOrNull { it is JsonArray } as? JsonArray
            ?: return null

        val definitions = mutableListOf<DictionaryDefinition>()
        for (entryEl in langArray) {
            val entryObj = entryEl as? JsonObject ?: continue
            val partOfSpeech = entryObj["partOfSpeech"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            val defsArray = entryObj["definitions"] as? JsonArray ?: continue
            for (defEl in defsArray) {
                val defObj = defEl as? JsonObject ?: continue
                val rawDef = defObj["definition"]?.jsonPrimitive?.contentOrNull ?: continue
                val cleanedDef = stripHtmlTags(rawDef)
                if (cleanedDef.isBlank()) continue
                val example = (defObj["examples"] as? JsonArray)
                    ?.firstOrNull()
                    ?.jsonPrimitive
                    ?.contentOrNull
                    ?.let(::stripHtmlTags)
                    ?.takeIf { it.isNotBlank() }
                definitions.add(
                    DictionaryDefinition(
                        partOfSpeech = partOfSpeech,
                        text = cleanedDef,
                        example = example,
                    ),
                )
            }
        }
        if (definitions.isEmpty()) return null

        val rawText = definitions.joinToString("\n") { def ->
            if (def.partOfSpeech != null) "(${def.partOfSpeech}) ${def.text}" else def.text
        }
        return DictionaryLookupResult(
            queryWord = queryWord,
            matchedHeadword = queryWord,
            dictionaryId = "wiktionary-$languageCode",
            dictionaryName = "Wiktionary (${languageCode.uppercase()})",
            languageCode = languageCode,
            definitions = definitions,
            rawText = rawText,
            source = DictionaryLookupSource.WIKTIONARY,
        )
    }

    private fun stripHtmlTags(html: String): String {
        return html
            .replace(HTML_TAG_REGEX, "")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }

    private inline fun <T> runCatchingExceptCancellation(block: () -> T): Result<T> {
        return try {
            Result.success(block())
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private companion object {
        const val USER_AGENT = "RuneReader/1.0 (https://github.com/hansenji/RuneReader-Android)"
        val HTML_TAG_REGEX = Regex("<[^>]+>")
        val MULTI_SPACE_REGEX = Regex("\\s+")
    }
}
