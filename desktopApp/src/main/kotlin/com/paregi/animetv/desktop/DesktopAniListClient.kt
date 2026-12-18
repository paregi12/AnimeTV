package com.paregi.animetv.desktop

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.util.concurrent.CompletionException
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal class AniListHttpException(
    val statusCode: Int,
    detail: String,
    val retryAfterMs: Long? = null
) : IOException(if (statusCode > 0) "HTTP $statusCode: $detail" else detail)

internal class DesktopAniListClient(
    private val endpoint: String = ANILIST_ENDPOINT,
    private val maxCacheEntries: Int = DEFAULT_MAX_CACHE_ENTRIES,
    private val maxResponseBytes: Long = DEFAULT_MAX_RESPONSE_BYTES
) {
    private val httpClient: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build()

    private val endpointUri = URI.create(endpoint)
    private val cacheLock = Any()
    private val cache = object : LinkedHashMap<String, CacheEntry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean =
            size > maxCacheEntries
    }

    suspend fun postGraphQl(
        query: String,
        variables: Map<String, Any?>? = null,
        cacheTtlMs: Long = 0L
    ): JsonObject = withContext(Dispatchers.IO) {
        val body = DesktopAniListJson.encodeGraphQlRequest(query, variables)
        if (cacheTtlMs > 0L) {
            getCached(body)?.let { return@withContext it }
        }
        val request = HttpRequest.newBuilder(endpointUri)
            .timeout(Duration.ofSeconds(15))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .header("Referer", ANILIST_REFERER)
            .header("Origin", ANILIST_ORIGIN)
            .header("User-Agent", USER_AGENT)
            .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
            .build()

        for (attempt in 0..MAX_RETRIES) {
            try {
                val json = executeOnce(request)
                val data = json.optObject("data")
                if (data == null && json.containsKey("errors")) {
                    val firstError = json.optArray("errors")?.optObject(0)
                    val errStatus = firstError?.optInt("status") ?: 0
                    val errMessage = firstError?.optNonBlank("message") ?: "AniList GraphQL error"
                    if ((errStatus == 429 || errStatus in 500..599) && attempt < MAX_RETRIES) {
                        delay(retryDelayMs(errStatus, attempt, retryAfterMs = null))
                        continue
                    }
                    throw AniListHttpException(errStatus, errMessage)
                }
                if (cacheTtlMs > 0L && data != null) {
                    putCached(body, json, cacheTtlMs)
                }
                return@withContext json
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: AniListHttpException) {
                val retryable = error.statusCode == 429 || error.statusCode in 500..599
                if (!retryable || attempt == MAX_RETRIES) throw error
                delay(retryDelayMs(error.statusCode, attempt, error.retryAfterMs))
            }
        }
        throw IOException("AniList request failed")
    }

    private suspend fun executeOnce(request: HttpRequest): JsonObject {
        val responseRef = AtomicReference<HttpResponse<InputStream>?>(null)
        try {
            val response = suspendCancellableCoroutine<HttpResponse<InputStream>> { cont ->
                val future = httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream())
                cont.invokeOnCancellation {
                    future.cancel(true)
                    runCatching { responseRef.getAndSet(null)?.body()?.close() }
                }
                future.whenComplete { resp, error ->
                    if (error != null) {
                        val cause = (error as? CompletionException)?.cause ?: error
                        if (resp != null) runCatching { resp.body().close() }
                        if (cont.isActive && cause !is CancellationException) {
                            cont.resumeWithException(cause)
                        }
                        return@whenComplete
                    }
                    if (resp == null) {
                        if (cont.isActive) cont.resumeWithException(IOException("Empty AniList HTTP response"))
                        return@whenComplete
                    }
                    if (!cont.isActive) {
                        runCatching { resp.body().close() }
                        return@whenComplete
                    }
                    responseRef.set(resp)
                    // Re-check after publishing so cancellation racing with completion cannot leak the stream.
                    if (!cont.isActive) {
                        runCatching { responseRef.getAndSet(null)?.body()?.close() }
                        return@whenComplete
                    }
                    cont.resume(resp)
                }
            }
            currentCoroutineContext().ensureActive()
            val status = response.statusCode()
            val retryAfterMs = parseRetryAfterMs(response.headers().firstValue("Retry-After").orElse(null))
            val stream = responseRef.getAndSet(null)?.body()
                ?: throw IOException("AniList response stream was closed")
            stream.use { input ->
                if (status !in 200..299) {
                    val snippet = runCatching {
                        readBoundedBytes(input, contentLength = -1L, limit = ERROR_BODY_LIMIT_BYTES)
                            .toString(StandardCharsets.UTF_8)
                            .replace(WHITESPACE_REGEX, " ")
                            .trim()
                            .take(240)
                    }.getOrDefault("")
                    throw AniListHttpException(
                        statusCode = status,
                        detail = snippet.ifEmpty { "AniList request failed" },
                        retryAfterMs = retryAfterMs
                    )
                }
                val contentLength = response.headers().firstValueAsLong("Content-Length").orElse(-1L)
                val bytes = readBoundedBytes(input, contentLength, maxResponseBytes)
                return DesktopAniListJson.parseObject(bytes.toString(StandardCharsets.UTF_8))
            }
        } finally {
            runCatching { responseRef.getAndSet(null)?.body()?.close() }
        }
    }

    private suspend fun readBoundedBytes(
        input: InputStream,
        contentLength: Long,
        limit: Long
    ): ByteArray {
        if (contentLength > limit) {
            throw IOException("AniList response exceeded $limit bytes")
        }
        val initialCapacity = if (contentLength in 1..65_536L) contentLength.toInt() else 8_192
        val output = ByteArrayOutputStream(initialCapacity)
        val buffer = ByteArray(16_384)
        var total = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > limit) {
                throw IOException("AniList response exceeded $limit bytes")
            }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun getCached(key: String): JsonObject? = synchronized(cacheLock) {
        val entry = cache[key] ?: return null
        if (System.nanoTime() - entry.expiresAtNanos >= 0L) {
            cache.remove(key)
            return null
        }
        entry.value
    }

    private fun putCached(key: String, value: JsonObject, ttlMs: Long) {
        if (maxCacheEntries <= 0 || ttlMs <= 0L) return
        val ttlNanos = if (ttlMs > Long.MAX_VALUE / 1_000_000L) Long.MAX_VALUE / 2 else ttlMs * 1_000_000L
        val expiresAtNanos = System.nanoTime() + ttlNanos
        synchronized(cacheLock) {
            cache[key] = CacheEntry(value, expiresAtNanos)
        }
    }

    private fun retryDelayMs(statusCode: Int, attempt: Int, retryAfterMs: Long?): Long {
        if (statusCode == 429 && retryAfterMs != null) return retryAfterMs
        return if (statusCode == 429) (attempt + 1) * 1_200L else (attempt + 1) * 300L
    }

    private fun parseRetryAfterMs(raw: String?): Long? {
        val seconds = raw?.trim()?.toLongOrNull() ?: return null
        return seconds.coerceIn(0L, 5L) * 1_000L
    }

    private data class CacheEntry(
        val value: JsonObject,
        val expiresAtNanos: Long
    )

    private companion object {
        const val ANILIST_ENDPOINT = "https://graphql.anilist.co"
        const val ANILIST_REFERER = "https://anilist.co/graphiql"
        const val ANILIST_ORIGIN = "https://anilist.co"
        const val USER_AGENT = "AnimeTV-Desktop/1.0"
        const val DEFAULT_MAX_CACHE_ENTRIES = 64
        const val DEFAULT_MAX_RESPONSE_BYTES = 4L * 1024L * 1024L
        const val ERROR_BODY_LIMIT_BYTES = 16L * 1024L
        const val MAX_RETRIES = 2
        val WHITESPACE_REGEX = Regex("\\s+")
    }
}
