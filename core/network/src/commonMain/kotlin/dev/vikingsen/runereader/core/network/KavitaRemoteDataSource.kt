package dev.vikingsen.runereader.core.network

import dev.vikingsen.runereader.core.network.dto.AppUserCollectionDto
import dev.vikingsen.runereader.core.network.dto.ChapterDto
import dev.vikingsen.runereader.core.network.dto.ChapterInfoDto
import dev.vikingsen.runereader.core.network.dto.FilterV2Dto
import dev.vikingsen.runereader.core.network.dto.LibraryDto
import dev.vikingsen.runereader.core.network.dto.LoginRequest
import dev.vikingsen.runereader.core.network.dto.MarkMultipleDto
import dev.vikingsen.runereader.core.network.dto.MarkReadDto
import dev.vikingsen.runereader.core.network.dto.PagedSeriesResponse
import dev.vikingsen.runereader.core.network.dto.PaginationHeader
import dev.vikingsen.runereader.core.network.dto.ProgressDto
import dev.vikingsen.runereader.core.network.dto.ReadingListDto
import dev.vikingsen.runereader.core.network.dto.ReadingListItemDto
import dev.vikingsen.runereader.core.network.dto.ReadingProfileDto
import dev.vikingsen.runereader.core.network.dto.RecentlyUpdatedSeriesDto
import dev.vikingsen.runereader.core.network.dto.RefreshTokenRequest
import dev.vikingsen.runereader.core.network.dto.SeriesDetailDto
import dev.vikingsen.runereader.core.network.dto.SeriesDto
import dev.vikingsen.runereader.core.network.dto.SeriesMetadataDto
import dev.vikingsen.runereader.core.network.dto.ServerInfoSlimDto
import dev.vikingsen.runereader.core.network.dto.TokenRefreshResponse
import dev.vikingsen.runereader.core.network.dto.UserDto
import dev.vikingsen.runereader.core.network.dto.VolumeDto
import dev.vikingsen.runereader.core.network.dto.WantToReadRequest
import dev.vikingsen.runereader.core.preferences.PreferencesManager
import dev.vikingsen.runereader.core.preferences.TokenStorage
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.contentLength
import io.ktor.http.contentType
import io.ktor.http.encodedPath
import io.ktor.http.hostWithPortIfSpecified
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json

class KavitaRemoteDataSource(
    private val httpClient: HttpClient,
    private val json: Json,
    private val preferencesManager: PreferencesManager,
    private val tokenStorage: TokenStorage,
) {
    suspend fun checkServerConnectivity(baseUrl: String): ServerInfoSlimDto {
        val cleanBase = baseUrl.trimEnd('/')
        val response = httpClient.get("$cleanBase/api/Server/server-info-slim")
        ensureSuccess(response)
        val bodyText = response.bodyAsText()
        return if (bodyText.isBlank()) {
            ServerInfoSlimDto()
        } else {
            json.decodeFromString<ServerInfoSlimDto>(bodyText)
        }
    }

    suspend fun login(
        baseUrl: String,
        username: String,
        password: String,
    ): UserDto {
        var currentBaseUrl = baseUrl.trimEnd('/')
        var currentUrl = "$currentBaseUrl/api/Account/login"
        var lastResponse: HttpResponse? = null

        for (hop in 0 until MAX_LOGIN_REDIRECTS) {
            val response = httpClient.post(currentUrl) {
                contentType(ContentType.Application.Json)
                setBody(LoginRequest(username = username, password = password, apiKey = ""))
            }
            lastResponse = response

            if (response.status.value in REDIRECT_STATUS_CODES) {
                val location = response.headers[HttpHeaders.Location]
                if (location.isNullOrBlank()) {
                    return requireSuccessBody<UserDto>(response).copy(resolvedBaseUrl = currentBaseUrl)
                }
                val (nextBaseUrl, nextUrl) = resolveLoginRedirect(currentUrl, location)
                currentBaseUrl = nextBaseUrl
                currentUrl = nextUrl
                continue
            }

            return requireSuccessBody<UserDto>(response).copy(resolvedBaseUrl = currentBaseUrl)
        }

        val finalResponse = lastResponse ?: throw KavitaHttpException(310, "Login redirect failed")
        return requireSuccessBody<UserDto>(finalResponse).copy(resolvedBaseUrl = currentBaseUrl)
    }

    private fun resolveLoginRedirect(currentUrl: String, location: String): Pair<String, String> {
        val base = Url(currentUrl)
        val resolved = when {
            location.startsWith("http://", ignoreCase = true) ||
                location.startsWith("https://", ignoreCase = true) -> Url(location)
            location.startsWith("//") -> Url("${base.protocol.name}:$location")
            location.startsWith("/") -> URLBuilder(base).apply {
                encodedPath = location.substringBefore('?').substringBefore('#')
            }.build()
            else -> {
                val parentDir = base.encodedPath.substringBeforeLast('/', "")
                URLBuilder(base).apply {
                    encodedPath = "$parentDir/${location.substringBefore('?').substringBefore('#')}"
                }.build()
            }
        }
        val rawPath = resolved.encodedPath
        val loginSuffix = "/api/account/login"
        val schemePrefix = "${resolved.protocol.name}://${resolved.hostWithPortIfSpecified}"
        return if (rawPath.lowercase().endsWith(loginSuffix)) {
            val basePath = rawPath.substring(0, rawPath.length - loginSuffix.length).trimEnd('/')
            val canonicalBase = "$schemePrefix$basePath"
            canonicalBase to resolved.toString()
        } else {
            val basePath = rawPath.trimEnd('/')
            val canonicalBase = "$schemePrefix$basePath"
            canonicalBase to "$canonicalBase/api/Account/login"
        }
    }

    suspend fun refreshToken(
        baseUrl: String,
        token: String,
        refreshToken: String,
    ): TokenRefreshResponse {
        val cleanBase = baseUrl.trimEnd('/')
        val response = httpClient.post("$cleanBase/api/Account/refresh-token") {
            contentType(ContentType.Application.Json)
            setBody(RefreshTokenRequest(token = token, refreshToken = refreshToken))
        }
        return requireSuccessBody(response)
    }

    suspend fun getLibraries(): List<LibraryDto> {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.get("$base/api/Library/libraries")
        return requireSuccessBody(response)
    }

    suspend fun getSeriesAllV2(
        pageNumber: Int = 1,
        pageSize: Int = 20,
        context: Int? = null,
        filter: FilterV2Dto = FilterV2Dto(),
    ): PagedSeriesResponse {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.post("$base/api/Series/all-v2") {
            parameter("pageNumber", pageNumber)
            parameter("pageSize", pageSize)
            if (context != null) {
                parameter("context", context)
            }
            contentType(ContentType.Application.Json)
            setBody(filter)
        }
        val items: List<SeriesDto> = requireSuccessBody(response)
        val paginationHeader = response.headers["Pagination"]
        val pagination = if (!paginationHeader.isNullOrBlank()) {
            runCatching { json.decodeFromString<PaginationHeader>(paginationHeader) }
                .getOrElse { defaultPagination(pageNumber, pageSize, items.size) }
        } else {
            defaultPagination(pageNumber, pageSize, items.size)
        }
        return PagedSeriesResponse(items = items, pagination = pagination)
    }

    suspend fun getOnDeck(
        libraryId: Int = 0,
        pageNumber: Int = 1,
        pageSize: Int = 20,
    ): List<SeriesDto> {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.post("$base/api/Series/on-deck") {
            parameter("libraryId", libraryId)
            parameter("pageNumber", pageNumber)
            parameter("pageSize", pageSize)
        }
        return requireSuccessBody(response)
    }

    suspend fun getRecentlyUpdatedSeries(
        pageNumber: Int = 1,
        pageSize: Int = 20,
    ): List<SeriesDto> {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.post("$base/api/Series/recently-updated-series") {
            parameter("pageNumber", pageNumber)
            parameter("pageSize", pageSize)
        }
        val items: List<RecentlyUpdatedSeriesDto> = requireSuccessBody(response)
        return items.map { item ->
            SeriesDto(
                id = item.seriesId,
                libraryId = item.libraryId,
                name = item.seriesName,
                localizedName = item.localizedSeriesName,
                format = item.format,
                created = item.created,
            )
        }
    }

    suspend fun getRecentlyAddedSeries(
        libraryId: Int = 0,
        pageNumber: Int = 1,
        pageSize: Int = 20,
        filter: FilterV2Dto = FilterV2Dto(),
    ): List<SeriesDto> {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.post("$base/api/Series/recently-added-v2") {
            parameter("libraryId", libraryId)
            parameter("pageNumber", pageNumber)
            parameter("pageSize", pageSize)
            contentType(ContentType.Application.Json)
            setBody(filter)
        }
        return requireSuccessBody(response)
    }

    suspend fun getWantToRead(
        pageNumber: Int = 1,
        pageSize: Int = 20,
        filter: FilterV2Dto = FilterV2Dto(),
    ): List<SeriesDto> {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.post("$base/api/want-to-read/v2") {
            parameter("pageNumber", pageNumber)
            parameter("pageSize", pageSize)
            contentType(ContentType.Application.Json)
            setBody(filter)
        }
        return requireSuccessBody(response)
    }

    suspend fun addWantToRead(seriesIds: List<Int>) {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.post("$base/api/want-to-read/add-series") {
            contentType(ContentType.Application.Json)
            setBody(WantToReadRequest(seriesIds = seriesIds))
        }
        ensureSuccess(response)
    }

    suspend fun removeWantToRead(seriesIds: List<Int>) {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.post("$base/api/want-to-read/remove-series") {
            contentType(ContentType.Application.Json)
            setBody(WantToReadRequest(seriesIds = seriesIds))
        }
        ensureSuccess(response)
    }

    suspend fun getSeries(seriesId: Int): SeriesDto {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.get("$base/api/Series/$seriesId")
        return requireSuccessBody(response)
    }

    suspend fun getVolumes(seriesId: Int): List<VolumeDto> {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.get("$base/api/Series/volumes") {
            parameter("seriesId", seriesId)
        }
        return requireSuccessBody(response)
    }

    suspend fun getSeriesDetail(seriesId: Int): SeriesDetailDto {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.get("$base/api/Series/series-detail") {
            parameter("seriesId", seriesId)
        }
        return requireSuccessBody(response)
    }

    suspend fun getSeriesMetadata(seriesId: Int): SeriesMetadataDto {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.get("$base/api/Series/metadata") {
            parameter("seriesId", seriesId)
        }
        return requireSuccessBody(response)
    }

    suspend fun getCollections(ownedOnly: Boolean = false): List<AppUserCollectionDto> {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.get("$base/api/Collection") {
            parameter("ownedOnly", ownedOnly)
        }
        return requireSuccessBody(response)
    }

    suspend fun getCollectionsForSeries(
        seriesId: Int,
        ownedOnly: Boolean = false,
    ): List<AppUserCollectionDto> {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.get("$base/api/Collection/all-series") {
            parameter("seriesId", seriesId)
            parameter("ownedOnly", ownedOnly)
        }
        return requireSuccessBody(response)
    }

    suspend fun getReadingLists(
        includePromoted: Boolean = true,
        sortByOverall: Boolean = false,
    ): List<ReadingListDto> {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.post("$base/api/ReadingList/lists") {
            parameter("includePromoted", includePromoted)
            parameter("sortByOverall", sortByOverall)
            contentType(ContentType.Application.Json)
            setBody(FilterV2Dto())
        }
        return requireSuccessBody(response)
    }

    suspend fun getReadingListItems(readingListId: Int): List<ReadingListItemDto> {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.get("$base/api/ReadingList/items") {
            parameter("readingListId", readingListId)
        }
        return requireSuccessBody(response)
    }

    suspend fun getChapterInfo(
        chapterId: Int,
        includeDimensions: Boolean = true,
    ): ChapterInfoDto {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.get("$base/api/Reader/chapter-info") {
            parameter("chapterId", chapterId)
            parameter("includeDimensions", includeDimensions)
        }
        return requireSuccessBody(response)
    }

    suspend fun getContinuePoint(seriesId: Int): ChapterDto {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.get("$base/api/Reader/continue-point") {
            parameter("seriesId", seriesId)
        }
        return requireSuccessBody(response)
    }

    suspend fun getReadingProfile(
        libraryId: Int,
        seriesId: Int,
    ): ReadingProfileDto? {
        if (libraryId <= 0 || seriesId <= 0) return null
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.get("$base/api/reading-profile/$libraryId/$seriesId")
        if (response.status == HttpStatusCode.NotFound || response.status == HttpStatusCode.NoContent) {
            return null
        }
        ensureSuccess(response)
        val bodyText = response.bodyAsText()
        if (bodyText.isBlank()) return null
        return json.decodeFromString<ReadingProfileDto>(bodyText)
    }

    suspend fun getReaderImage(
        chapterId: Int,
        page: Int,
    ): ByteArray {
        val (base, apiKey) = requireAuthenticatedBaseUrlAndApiKey()
        val response = httpClient.get("$base/api/Reader/image") {
            parameter("chapterId", chapterId)
            parameter("page", page)
            if (!apiKey.isNullOrBlank()) {
                parameter("apiKey", apiKey)
            }
            parameter("extractPdf", false)
        }
        ensureSuccess(response)
        return response.readRawBytes()
    }

    suspend fun getReaderThumbnail(
        chapterId: Int,
        page: Int,
    ): ByteArray {
        val (base, apiKey) = requireAuthenticatedBaseUrlAndApiKey()
        val response = httpClient.get("$base/api/Reader/thumbnail") {
            parameter("chapterId", chapterId)
            parameter("page", page)
            if (!apiKey.isNullOrBlank()) {
                parameter("apiKey", apiKey)
            }
            parameter("extractPdf", false)
        }
        ensureSuccess(response)
        return response.readRawBytes()
    }

    suspend fun downloadChapterArchive(
        chapterId: Int,
        onChunk: suspend (bytes: ByteArray, length: Int) -> Unit,
    ): Long = downloadChapterArchive(
        chapterId = chapterId,
        onContentLength = {},
        onChunk = onChunk,
    )

    suspend fun downloadChapterArchive(
        chapterId: Int,
        onContentLength: (Long?) -> Unit,
        onChunk: suspend (bytes: ByteArray, length: Int) -> Unit,
    ): Long {
        val base = requireAuthenticatedBaseUrl()
        var totalBytes = 0L
        httpClient.prepareGet("$base/api/Download/chapter") {
            parameter("chapterId", chapterId)
            headers.remove(HttpHeaders.Accept)
            header(HttpHeaders.Accept, "*/*")
            timeout {
                requestTimeoutMillis = ARCHIVE_DOWNLOAD_REQUEST_TIMEOUT_MS
                socketTimeoutMillis = ARCHIVE_DOWNLOAD_SOCKET_TIMEOUT_MS
            }
        }.execute { response ->
            ensureSuccess(response)
            onContentLength(response.contentLength()?.takeIf { it > 0L })
            val channel = response.bodyAsChannel()
            val buffer = ByteArray(ARCHIVE_STREAM_BUFFER_BYTES)
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = channel.readAvailable(buffer, 0, buffer.size)
                if (read < 0) break
                if (read > 0) {
                    onChunk(buffer, read)
                    totalBytes += read
                }
            }
        }
        return totalBytes
    }

    suspend fun downloadChapterPdf(
        chapterId: Int,
        onContentLength: (Long?) -> Unit = {},
        onChunk: suspend (bytes: ByteArray, length: Int) -> Unit,
    ): Long {
        val (base, apiKey) = requireAuthenticatedBaseUrlAndApiKey()
        var totalBytes = 0L
        httpClient.prepareGet("$base/api/Reader/pdf") {
            parameter("chapterId", chapterId)
            if (!apiKey.isNullOrBlank()) {
                parameter("apiKey", apiKey)
            }
            headers.remove(HttpHeaders.Accept)
            header(HttpHeaders.Accept, "application/pdf, */*")
            timeout {
                requestTimeoutMillis = ARCHIVE_DOWNLOAD_REQUEST_TIMEOUT_MS
                socketTimeoutMillis = ARCHIVE_DOWNLOAD_SOCKET_TIMEOUT_MS
            }
        }.execute { response ->
            ensureSuccess(response)
            onContentLength(response.contentLength()?.takeIf { it > 0L })
            val channel = response.bodyAsChannel()
            val buffer = ByteArray(ARCHIVE_STREAM_BUFFER_BYTES)
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = channel.readAvailable(buffer, 0, buffer.size)
                if (read < 0) break
                if (read > 0) {
                    onChunk(buffer, read)
                    totalBytes += read
                }
            }
        }
        return totalBytes
    }

    suspend fun getNextChapter(
        seriesId: Int,
        volumeId: Int,
        currentChapterId: Int,
    ): Int {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.get("$base/api/Reader/next-chapter") {
            parameter("seriesId", seriesId)
            parameter("volumeId", volumeId)
            parameter("currentChapterId", currentChapterId)
        }
        ensureSuccess(response)
        return response.bodyAsText().trim().toIntOrNull() ?: -1
    }

    suspend fun getPrevChapter(
        seriesId: Int,
        volumeId: Int,
        currentChapterId: Int,
    ): Int {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.get("$base/api/Reader/prev-chapter") {
            parameter("seriesId", seriesId)
            parameter("volumeId", volumeId)
            parameter("currentChapterId", currentChapterId)
        }
        ensureSuccess(response)
        return response.bodyAsText().trim().toIntOrNull() ?: -1
    }

    suspend fun getProgress(chapterId: Int): ProgressDto {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.get("$base/api/Reader/get-progress") {
            parameter("chapterId", chapterId)
        }
        if (response.status == HttpStatusCode.NoContent) {
            return ProgressDto(chapterId = chapterId, pageNum = 0)
        }
        ensureSuccess(response)
        val bodyText = response.bodyAsText()
        return if (bodyText.isBlank()) {
            ProgressDto(chapterId = chapterId, pageNum = 0)
        } else {
            json.decodeFromString<ProgressDto>(bodyText)
        }
    }

    suspend fun saveProgress(progress: ProgressDto) {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.post("$base/api/Reader/progress") {
            contentType(ContentType.Application.Json)
            setBody(progress)
        }
        ensureSuccess(response)
    }

    suspend fun markSeriesRead(seriesId: Int) {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.post("$base/api/Reader/mark-read") {
            contentType(ContentType.Application.Json)
            setBody(MarkReadDto(seriesId = seriesId))
        }
        ensureSuccess(response)
    }

    suspend fun markSeriesUnread(seriesId: Int) {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.post("$base/api/Reader/mark-unread") {
            contentType(ContentType.Application.Json)
            setBody(MarkReadDto(seriesId = seriesId))
        }
        ensureSuccess(response)
    }

    suspend fun markMultipleRead(request: MarkMultipleDto) {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.post("$base/api/Reader/mark-multiple-read") {
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        ensureSuccess(response)
    }

    suspend fun markMultipleUnread(request: MarkMultipleDto) {
        val base = requireAuthenticatedBaseUrl()
        val response = httpClient.post("$base/api/Reader/mark-multiple-unread") {
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        ensureSuccess(response)
    }

    private suspend fun requireAuthenticatedBaseUrl(): String =
        requireAuthenticatedBaseUrlAndApiKey().first

    private suspend fun requireAuthenticatedBaseUrlAndApiKey(): Pair<String, String?> {
        val baseUrl = preferencesManager.getServerUrl()?.trimEnd('/')
        if (baseUrl.isNullOrBlank()) {
            throw MissingServerUrlException()
        }
        val tokens = tokenStorage.getTokens()
        if (tokens.accessToken.isNullOrBlank()) {
            throw UnauthenticatedException()
        }
        return baseUrl to tokens.apiKey
    }

    private suspend inline fun <reified T> requireSuccessBody(response: HttpResponse): T {
        ensureSuccess(response)
        return response.body()
    }

    private suspend fun ensureSuccess(response: HttpResponse) {
        if (!response.status.isSuccess()) {
            val detail = runCatching { response.bodyAsText() }.getOrNull().orEmpty()
            val message = if (detail.isNotBlank()) {
                "HTTP ${response.status.value}: $detail"
            } else {
                "HTTP ${response.status.value}: ${response.status.description}"
            }
            throw KavitaHttpException(statusCode = response.status.value, message = message)
        }
    }

    private fun defaultPagination(
        pageNumber: Int,
        pageSize: Int,
        itemCount: Int,
    ): PaginationHeader = PaginationHeader(
        currentPage = pageNumber,
        itemsPerPage = pageSize,
        totalItems = itemCount,
        totalPages = if (itemCount == 0) 0 else 1,
    )

    companion object {
        private const val MAX_LOGIN_REDIRECTS = 5
        private val REDIRECT_STATUS_CODES = setOf(301, 302, 303, 307, 308)
        private const val ARCHIVE_STREAM_BUFFER_BYTES = 32 * 1024
        private const val ARCHIVE_DOWNLOAD_REQUEST_TIMEOUT_MS = 300_000L
        private const val ARCHIVE_DOWNLOAD_SOCKET_TIMEOUT_MS = 60_000L
    }
}
