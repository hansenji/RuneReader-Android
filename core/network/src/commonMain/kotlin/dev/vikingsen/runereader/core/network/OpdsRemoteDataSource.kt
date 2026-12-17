package dev.vikingsen.runereader.core.network

import dev.vikingsen.runereader.core.model.OpdsFeed
import dev.vikingsen.runereader.core.model.OpdsSearchLink
import dev.vikingsen.runereader.core.opds.OpdsFeedParser
import dev.vikingsen.runereader.core.opds.OpdsUrlResolver
import dev.vikingsen.runereader.core.opds.OpenSearchParser
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.core.preferences.TokenStorage
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.contentLength
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlin.io.encoding.Base64
import kotlinx.coroutines.CancellationException
import okio.BufferedSink

data class OpdsCredentials(
    val username: String,
    val password: String,
)

data class OpdsDownloadResult(
    val bytesWritten: Long,
    val contentType: String?,
)

class OpdsHttpException(
    val statusCode: Int,
    override val message: String,
) : Exception(message)

class OpdsRemoteDataSource(
    private val httpClient: HttpClient,
    private val preferencesManager: PreferencesManager,
    private val tokenStorage: TokenStorage,
) {

    suspend fun fetchFeed(
        url: String,
        catalogId: String? = null,
        credentialsOverride: OpdsCredentials? = null,
    ): Result<OpdsFeed> = runCatchingExceptCancellation {
        val credentials = credentialsOverride ?: resolveCredentials(catalogId)
        val response = httpClient.get(url) {
            header(
                HttpHeaders.Accept,
                "application/atom+xml;profile=opds-catalog, application/opds+json, application/atom+xml, application/xml, application/json, */*;q=0.5",
            )
            applyBasicAuth(credentials)
        }
        if (!response.status.isSuccess()) {
            throw OpdsHttpException(
                statusCode = response.status.value,
                message = "OPDS request failed with HTTP ${response.status.value}",
            )
        }
        val body = response.bodyAsText()
        val contentType = response.contentType()?.withoutParameters()?.toString()
        val finalUrl = response.call.request.url.toString().ifBlank { url }
        OpdsFeedParser.parse(body = body, baseUrl = finalUrl, contentType = contentType).getOrThrow()
    }

    suspend fun resolveSearchUrl(
        searchLink: OpdsSearchLink,
        query: String,
        catalogId: String? = null,
        credentialsOverride: OpdsCredentials? = null,
    ): Result<String> = runCatchingExceptCancellation {
        val template = if (searchLink.isOpenSearchDescription) {
            val credentials = credentialsOverride ?: resolveCredentials(catalogId)
            val response = httpClient.get(searchLink.href) {
                header(HttpHeaders.Accept, "application/opensearchdescription+xml, application/xml, text/xml, */*")
                applyBasicAuth(credentials)
            }
            if (!response.status.isSuccess()) {
                throw OpdsHttpException(
                    statusCode = response.status.value,
                    message = "OpenSearch request failed with HTTP ${response.status.value}",
                )
            }
            val xml = response.bodyAsText()
            val finalUrl = response.call.request.url.toString().ifBlank { searchLink.href }
            OpenSearchParser.parseSearchTemplate(xml, finalUrl)
                ?: throw IllegalStateException("OpenSearch description did not contain a valid search URL template")
        } else {
            searchLink.href
        }
        OpdsUrlResolver.expandSearchTemplate(template, query)
    }

    suspend fun downloadAcquisition(
        url: String,
        sink: BufferedSink,
        catalogId: String? = null,
        credentialsOverride: OpdsCredentials? = null,
        onProgress: (bytesRead: Long, totalBytes: Long?) -> Unit = { _, _ -> },
    ): Result<OpdsDownloadResult> = runCatchingExceptCancellation {
        val credentials = credentialsOverride ?: resolveCredentials(catalogId)
        httpClient.prepareGet(url) {
            applyBasicAuth(credentials)
        }.execute { response ->
            if (!response.status.isSuccess()) {
                throw OpdsHttpException(
                    statusCode = response.status.value,
                    message = "OPDS download failed with HTTP ${response.status.value}",
                )
            }
            val totalBytes = response.contentLength()
            val contentType = response.contentType()?.withoutParameters()?.toString()
            val channel = response.bodyAsChannel()
            val buffer = ByteArray(16 * 1024)
            var bytesWritten = 0L
            while (!channel.isClosedForRead) {
                val read = channel.readAvailable(buffer)
                if (read <= 0) break
                sink.write(buffer, 0, read)
                bytesWritten += read
                onProgress(bytesWritten, totalBytes)
            }
            // A dropped connection can also look like the end of the stream, leaving a truncated file.
            channel.closedCause?.let { throw it }
            sink.flush()
            OpdsDownloadResult(
                bytesWritten = bytesWritten,
                contentType = contentType,
            )
        }
    }.withReadableConnectionError()

    internal suspend fun resolveCredentials(catalogId: String?): OpdsCredentials? {
        if (catalogId.isNullOrBlank()) return null
        val profile = preferencesManager.getOpdsCatalog(catalogId) ?: return null
        val username = profile.username?.takeIf { it.isNotBlank() } ?: return null
        val password = tokenStorage.getOpdsPassword(catalogId) ?: ""
        return OpdsCredentials(username = username, password = password)
    }

    private inline fun <T> runCatchingExceptCancellation(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        Result.failure(t)
    }

    companion object {
        fun encodeBasicAuth(username: String, password: String): String {
            val encoded = Base64.Default.encode("$username:$password".encodeToByteArray())
            return "Basic $encoded"
        }

        internal fun HttpRequestBuilder.applyBasicAuth(credentials: OpdsCredentials?) {
            if (credentials != null) {
                header(HttpHeaders.Authorization, encodeBasicAuth(credentials.username, credentials.password))
            }
        }
    }
}
