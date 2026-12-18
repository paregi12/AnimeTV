package com.paregi.animetv.jvm.source.shared

import com.paregi.animetv.domain.SourceCatalog
import com.paregi.animetv.jvm.JvmNetworkStack
import com.paregi.animetv.jvm.readBoundedBytes
import com.paregi.animetv.jvm.source.CatalogSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.Locale

/** Applies provider request headers and adapts the shared JVM network stack for source APIs. */
class JvmSourceHttpClient(
    private val networkStack: JvmNetworkStack,
    private val sourceSnapshot: () -> CatalogSource
) {
    suspend fun requestJson(
        url: String,
        body: String? = null,
        referer: String,
        origin: String? = null,
        source: CatalogSource? = null
    ): JSONObject {
        val headers = mutableMapOf(
            "Accept" to "application/json, text/plain, */*",
            "Referer" to referer
        )
        origin?.let { headers["Origin"] = it }
        return JSONObject(
            requestBytes(
                url = url,
                body = body,
                contentType = "application/json",
                headers = headers,
                source = source ?: sourceSnapshot()
            ).toString(StandardCharsets.UTF_8)
        )
    }

    suspend fun request(
        url: String,
        body: String? = null,
        contentType: String? = null,
        accept: String = "*/*",
        source: CatalogSource = sourceSnapshot(),
        referer: String = if (source.isReAnime) source.root + "/home" else source.root + "/",
        origin: String? = null
    ): String = requestWithUrl(url, body, contentType, accept, source, referer, origin).second

    suspend fun requestWithUrl(
        url: String,
        body: String? = null,
        contentType: String? = null,
        accept: String = "*/*",
        source: CatalogSource = sourceSnapshot(),
        referer: String = if (source.isReAnime) source.root + "/home" else source.root + "/",
        origin: String? = null
    ): Pair<String, String> {
        val (resolvedUrl, bytes) = requestBytesWithUrl(
            url = url,
            body = body,
            contentType = contentType,
            headers = buildMap {
                put("Accept", accept)
                put("Referer", referer)
                origin?.let { put("Origin", it) }
            },
            source = source
        )
        return resolvedUrl to bytes.toString(StandardCharsets.UTF_8)
    }

    suspend fun requestBytes(
        url: String,
        body: String? = null,
        contentType: String? = null,
        headers: Map<String, String> = emptyMap(),
        source: CatalogSource = sourceSnapshot()
    ): ByteArray = requestBytesWithUrl(url, body, contentType, headers, source).second

    suspend fun requestBytesWithUrl(
        url: String,
        body: String? = null,
        contentType: String? = null,
        headers: Map<String, String> = emptyMap(),
        source: CatalogSource = sourceSnapshot()
    ): Pair<String, ByteArray> = withContext(Dispatchers.IO) {
        fun Map<String, String>.hasHeader(name: String): Boolean =
            keys.any { it.equals(name, ignoreCase = true) }

        val requestHeaders = buildMap {
            putAll(headers)
            put("User-Agent", USER_AGENT)
            val host = url.toHttpUrlOrNull()?.host?.lowercase(Locale.ROOT)
            val activeHost = source.domain.lowercase(Locale.ROOT)
            val sourceMirrors = SourceCatalog.find(source.index)?.mirrors.orEmpty()
                .map { it.trim().lowercase(Locale.ROOT) }
                .filter { it.isNotEmpty() }
            val isCurrentSource = host != null && (host == activeHost || host in sourceMirrors)
            if (isCurrentSource) {
                val providerRoot = "https://${source.domain}"
                put("X-Org-Prox", providerRoot)
                put("X-Ref-Prox", providerRoot + if (source.isReAnime) "/home" else "/")
                if (!hasHeader("Sec-Fetch-Dest")) put("Sec-Fetch-Dest", "empty")
                if (!hasHeader("Sec-Fetch-Mode")) put("Sec-Fetch-Mode", "cors")
                if (!hasHeader("Sec-Fetch-Site")) put("Sec-Fetch-Site", "same-origin")
            } else if (
                (host != null && (host == "flixcloud.cc" || host.endsWith(".flixcloud.cc"))) ||
                entries.firstOrNull { it.key.equals("Origin", ignoreCase = true) }?.value == "https://flixcloud.cc"
            ) {
                if (!hasHeader("Origin")) put("Origin", "https://flixcloud.cc")
                if (!hasHeader("Referer")) put("Referer", "https://flixcloud.cc/")
                if (!hasHeader("Sec-Fetch-Dest")) put("Sec-Fetch-Dest", "empty")
                if (!hasHeader("Sec-Fetch-Mode")) put("Sec-Fetch-Mode", "cors")
                if (!hasHeader("Sec-Fetch-Site")) {
                    put("Sec-Fetch-Site", if (host == "flixcloud.cc") "same-origin" else "same-site")
                }
            }
            if (body != null) put("Content-Type", contentType ?: "application/json")
        }
        val response = networkStack.execute(
            url = url,
            method = if (body == null) "GET" else "POST",
            headers = requestHeaders,
            body = body?.toByteArray(StandardCharsets.UTF_8),
            connectTimeoutMs = 12_000,
            readTimeoutMs = 18_000
        )
        try {
            val status = response.responseCode
            check(status in 200..299) { "Request failed with HTTP " + status }
            val resolvedUrl = response.finalUrl ?: url
            val bytes = response.inputStream?.use { it.readBoundedBytes() } ?: ByteArray(0)
            resolvedUrl to bytes
        } finally {
            response.close()
        }
    }

    private companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/136.0.0.0 Mobile Safari/537.36"
    }
}
