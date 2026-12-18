package com.paregi.animetv.jvm.source.reanime

import com.paregi.animetv.jvm.JvmNetworkStack
import com.paregi.animetv.jvm.JvmUrlUtils
import com.paregi.animetv.jvm.source.CatalogSource
import com.paregi.animetv.jvm.source.shared.SourceRequestText
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Locale

/** Resolves FlixCloud direct MKV downloads from /d/<aid>/__data.json and SSE progress streams. */
internal object FlixCloudDdl {
    data class DdlData(
        val base: String,
        val fileId: String,
        val token: String,
        val resolution: String?
    )

    private const val FLIXCLOUD_ORIGIN = "https://flixcloud.cc"
    private const val FLIXCLOUD_REFERER = "https://flixcloud.cc/"
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/136.0.0.0 Mobile Safari/537.36"
    private const val PROGRESS_CONNECT_TIMEOUT_MS = 5_000
    private const val PROGRESS_READ_TIMEOUT_MS = 30_000

    private val PROGRESS_STATUS_REGEX = Regex(""""status":\s*"(\w+)"""")
    private val FILE_ID_REGEX = Regex("""[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}""")
    private val JWT_REGEX = Regex("""eyJ[\w-]+\.[\w-]+\.[\w-]+""")
    private val FETCH_HOST_REGEX = Regex("""fetch\d*\.flixcloud\.cc""")
    private val FETCH_BASE_REGEX = Regex("""https://fetch\d*\.flixcloud\.cc(?![\w.-])""")
    private val RESOLUTION_REGEX = Regex("""(\d{3,4}p)(?![a-zA-Z])""", RegexOption.IGNORE_CASE)
    val EMBED_AID_REGEX = Regex("""/e/([a-zA-Z0-9_-]+)""")

    suspend fun fetchMetadata(
        requestText: SourceRequestText,
        aid: String,
        dataLink: String,
        source: CatalogSource
    ): DdlData? {
        val jsonUrl = buildDataJsonUrl(aid, dataLink)
        val dataBody = try {
            requestText(jsonUrl, null, null, "*/*", source, FLIXCLOUD_REFERER, FLIXCLOUD_ORIGIN)
        } catch (_: Exception) {
            return null
        }
        val fileId = FILE_ID_REGEX.find(dataBody)?.value ?: return null
        val token = JWT_REGEX.find(dataBody)?.value ?: return null
        val base = FETCH_BASE_REGEX.find(dataBody)?.value ?: FLIXCLOUD_ORIGIN
        val resolution = RESOLUTION_REGEX.find(dataBody)?.groupValues?.get(1)
        return DdlData(base = base, fileId = fileId, token = token, resolution = resolution)
    }

    fun resolveUrl(networkStack: JvmNetworkStack?, data: DdlData): String? {
        val stack = networkStack ?: return null
        if (data.base != FLIXCLOUD_ORIGIN && !FETCH_BASE_REGEX.matches(data.base)) return null
        repeat(2) {
            if (pollDownloadReady(stack, data)) {
                return "${data.base}/download/${data.fileId}?token=${JvmUrlUtils.encodeComponent(data.token)}"
            }
        }
        return null
    }

    private fun isTrustedFlixCloudHost(host: String): Boolean {
        val normalized = host.lowercase(Locale.ROOT)
        return normalized == "flixcloud.cc" || FETCH_HOST_REGEX.matches(normalized)
    }

    private fun buildDataJsonUrl(aid: String, dataLink: String): String {
        val parsed = dataLink.takeIf { it.startsWith("https://", ignoreCase = true) }?.toHttpUrlOrNull()
        if (parsed != null && parsed.port == 443 && isTrustedFlixCloudHost(parsed.host)) {
            val segments = parsed.encodedPathSegments.filter { it.isNotEmpty() }.toMutableList()
            if (segments.size >= 2 && segments[0] == "e") {
                segments[0] = "d"
                segments.add("__data.json")
                return parsed.newBuilder()
                    .encodedPath("/" + segments.joinToString("/"))
                    .query(null)
                    .fragment(null)
                    .build()
                    .toString()
            }
        }
        return "$FLIXCLOUD_ORIGIN/d/${JvmUrlUtils.encodeComponent(aid)}/__data.json"
    }

    private fun pollDownloadReady(networkStack: JvmNetworkStack, data: DdlData): Boolean {
        val url = "${data.base}/download/${data.fileId}/progress?token=${JvmUrlUtils.encodeComponent(data.token)}"
        val headers = mapOf(
            "Accept" to "*/*",
            "Referer" to FLIXCLOUD_REFERER,
            "Origin" to FLIXCLOUD_ORIGIN,
            "User-Agent" to USER_AGENT
        )
        return try {
            val response = networkStack.execute(
                url = url,
                method = "GET",
                headers = headers,
                connectTimeoutMs = PROGRESS_CONNECT_TIMEOUT_MS,
                readTimeoutMs = PROGRESS_READ_TIMEOUT_MS,
                bypassDiskCache = true
            )
            response.use { res ->
                if (res.responseCode !in 200..299) return false
                val stream = res.inputStream ?: return false
                // The SSE endpoint stays open after emitting "ready", so read line by line and return early.
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        when (PROGRESS_STATUS_REGEX.find(line)?.groupValues?.get(1)) {
                            "ready" -> return true
                            "failed" -> return false
                        }
                    }
                }
                false
            }
        } catch (_: Exception) {
            false
        }
    }
}
