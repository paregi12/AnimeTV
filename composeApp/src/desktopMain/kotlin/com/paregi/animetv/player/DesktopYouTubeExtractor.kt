package com.paregi.animetv.player

import java.net.Inet6Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Dns
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

internal data class TrailerPlaybackSource(
    val videoUrl: String,
    val audioUrl: String? = null
)

internal fun mpvTrailerPlaybackSource(videoUrl: String, audioUrl: String?): String {
    if (audioUrl.isNullOrBlank() || audioUrl == videoUrl) return videoUrl
    return "edl://${videoUrl.edlEntry()};!new_stream;${audioUrl.edlEntry()}"
}

private fun String.edlEntry(): String =
    "!no_clip;%${toByteArray(StandardCharsets.UTF_8).size}%$this"

/** Pure-Kotlin YouTube InnerTube extractor modeled after NuvioDesktop's desktop trailer resolver. */
internal object DesktopYouTubeExtractor {
    private const val REQUEST_TIMEOUT_MS = 20_000L
    private const val EXTRACTOR_TIMEOUT_MS = 30_000L
    private const val CACHE_TTL_NS = 10L * 60L * 1_000_000_000L
    private const val PREFERRED_SEPARATE_CLIENT = "visionos"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private val VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")
    private val API_KEY_REGEX = Regex("\"INNERTUBE_API_KEY\":\"([^\"]+)\"")
    private val VISITOR_DATA_REGEX = Regex("\"VISITOR_DATA\":\"([^\"]+)\"")
    private val QUALITY_LABEL_REGEX = Regex("(\\d{2,4})p")
    private val RR_PREFIX_REGEX = Regex("^rr\\d+---")
    private val SN_HOST_REGEX = Regex("sn-[a-z0-9]+-[a-z0-9]+")

    private val isWindows: Boolean =
        System.getProperty("os.name").orEmpty().lowercase(Locale.ROOT).contains("win")

    val defaultHeaders: Map<String, String> = mapOf(
        "accept-language" to "en-US,en;q=0.9",
        "user-agent" to
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36"
    )

    // YouTube binds stream URLs to the requesting IP family; match Windows libmpv's IPv6 preference.
    private val hasGlobalIpv6Address: Boolean by lazy {
        runCatching {
            NetworkInterface.getNetworkInterfaces().asSequence()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.asSequence() }
                .any { address ->
                    address is Inet6Address &&
                        !address.isLinkLocalAddress &&
                        !address.isSiteLocalAddress &&
                        !address.isLoopbackAddress &&
                        (address.address[0].toInt() and 0xFE) != 0xFC
                }
        }.getOrDefault(false)
    }

    private val playerAlignedDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val addresses = Dns.SYSTEM.lookup(hostname)
            return if (isWindows && hasGlobalIpv6Address) {
                addresses.sortedBy { it !is Inet6Address }
            } else {
                addresses
            }
        }
    }

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .writeTimeout(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .dns(playerAlignedDns)
        .build()

    private val probeClient = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .dns(playerAlignedDns)
        .build()

    private data class YouTubeClient(
        val key: String,
        val id: String,
        val version: String,
        val userAgent: String,
        val context: JSONObject,
        val priority: Int
    )

    private data class StreamCandidate(
        val client: String,
        val priority: Int,
        val url: String,
        val score: Double,
        val bitrate: Long,
        val hasN: Boolean,
        val height: Int,
        val ext: String,
        val isDefaultAudioTrack: Boolean = true
    )

    private data class ManifestCandidate(
        val manifestUrl: String,
        val height: Int,
        val bandwidth: Long
    )

    private data class CachedSource(
        val source: TrailerPlaybackSource,
        val cachedAtNs: Long
    )

    private val clients = listOf(
        YouTubeClient(
            key = "visionos",
            id = "101",
            version = "1.02",
            userAgent = "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 " +
                "(KHTML, like Gecko) Version/26.0 Safari/605.1.15",
            context = JSONObject()
                .put("clientName", "VISIONOS")
                .put("clientVersion", "1.02")
                .put("deviceMake", "Apple")
                .put("deviceModel", "RealityDevice17,1")
                .put("osName", "visionOS")
                .put("osVersion", "26.5.23O471")
                .put("hl", "en")
                .put("gl", "US"),
            priority = 0
        ),
        YouTubeClient(
            key = "android",
            id = "3",
            version = "20.10.35",
            userAgent = "com.google.android.youtube/20.10.35 (Linux; U; Android 14; en_US) gzip",
            context = JSONObject()
                .put("clientName", "ANDROID")
                .put("clientVersion", "20.10.35")
                .put("osName", "Android")
                .put("osVersion", "14")
                .put("platform", "MOBILE")
                .put("androidSdkVersion", 34)
                .put("hl", "en")
                .put("gl", "US"),
            priority = 1
        ),
        YouTubeClient(
            key = "ios",
            id = "5",
            version = "20.10.1",
            userAgent = "com.google.ios.youtube/20.10.1 (iPhone16,2; U; CPU iOS 17_4 like Mac OS X)",
            context = JSONObject()
                .put("clientName", "IOS")
                .put("clientVersion", "20.10.1")
                .put("deviceModel", "iPhone16,2")
                .put("osName", "iPhone")
                .put("osVersion", "17.4.0.21E219")
                .put("platform", "MOBILE")
                .put("hl", "en")
                .put("gl", "US"),
            priority = 2
        )
    )

    private val cacheMutex = Mutex()
    private val cache = LinkedHashMap<String, CachedSource>()

    suspend fun resolveFromYouTubeId(youtubeId: String): TrailerPlaybackSource? {
        val videoId = youtubeId.trim()
        if (!VIDEO_ID_REGEX.matches(videoId)) return null
        val now = System.nanoTime()
        cacheMutex.withLock {
            cache.entries.removeIf { now - it.value.cachedAtNs >= CACHE_TTL_NS }
            cache[videoId]?.let { return it.source }
        }
        val source = withContext(Dispatchers.IO) {
            runCatching {
                withTimeout(EXTRACTOR_TIMEOUT_MS) { extractInternal(videoId) }
            }.getOrNull()
        }
        if (source != null) {
            cacheMutex.withLock {
                cache[videoId] = CachedSource(source = source, cachedAtNs = System.nanoTime())
            }
        }
        return source
    }

    private suspend fun extractInternal(videoId: String): TrailerPlaybackSource? {
        val watchHtml = performGet("https://www.youtube.com/watch?v=$videoId&hl=en", defaultHeaders)
            ?: return null
        val apiKey = API_KEY_REGEX.find(watchHtml)?.groupValues?.getOrNull(1) ?: return null
        val visitorData = VISITOR_DATA_REGEX.find(watchHtml)?.groupValues?.getOrNull(1)

        val progressive = mutableListOf<StreamCandidate>()
        val adaptiveVideo = mutableListOf<StreamCandidate>()
        val adaptiveAudio = mutableListOf<StreamCandidate>()
        val manifestUrls = mutableListOf<String>()

        for (client in clients) {
            runCatching {
                val playerJson = fetchPlayerResponse(apiKey, videoId, client, visitorData) ?: return@runCatching
                val streamingData = playerJson.optJSONObject("streamingData") ?: return@runCatching
                streamingData.optString("hlsManifestUrl").takeIf { it.isNotBlank() }?.let { manifestUrls += it }
                collectFormats(streamingData.optJSONArray("formats"), client, progressiveOnly = true, progressive, adaptiveVideo, adaptiveAudio)
                collectFormats(streamingData.optJSONArray("adaptiveFormats"), client, progressiveOnly = false, progressive, adaptiveVideo, adaptiveAudio)
            }
        }

        if (manifestUrls.isEmpty() && progressive.isEmpty() && adaptiveVideo.isEmpty() && adaptiveAudio.isEmpty()) {
            return null
        }

        var bestManifest: ManifestCandidate? = null
        for (manifestUrl in manifestUrls.distinct()) {
            val variant = parseHlsBestVariant(manifestUrl) ?: continue
            val candidate = ManifestCandidate(manifestUrl, variant.first, variant.second)
            if (bestManifest == null ||
                candidate.height > bestManifest.height ||
                (candidate.height == bestManifest.height && candidate.bandwidth > bestManifest.bandwidth)
            ) {
                bestManifest = candidate
            }
        }

        val bestProgressive = sortCandidates(progressive).firstOrNull()
        val supportedVideo = adaptiveVideo.filter { isWindows || it.ext == "mp4" }
        val supportedAudio = adaptiveAudio.filter { isWindows || it.ext == "m4a" }
        val bestVideo = pickBestForClient(supportedVideo, PREFERRED_SEPARATE_CLIENT)
        val bestAudio = pickBestForClient(supportedAudio, PREFERRED_SEPARATE_CLIENT)

        val bestCombinedIsManifest = bestManifest != null &&
            (bestProgressive == null || bestManifest.height > bestProgressive.height)
        val preferManifestPlayback = bestManifest != null &&
            (bestVideo == null || (bestManifest.height >= bestVideo.height && !isWindows))
        val combinedUrl = if (bestCombinedIsManifest) bestManifest?.manifestUrl else bestProgressive?.url

        val separatedVideoUrl = if (preferManifestPlayback) null else bestVideo?.url?.let { resolveReachableUrl(it) }
        val separatedAudioUrl = if (!separatedVideoUrl.isNullOrBlank()) bestAudio?.url?.let { resolveReachableUrl(it) } else null
        val useSeparated = separatedVideoUrl != null && separatedAudioUrl != null
        val combinedCandidateUrl = if (!useSeparated) combinedUrl?.let { resolveReachableUrl(it) } else null
        val videoUrl = if (useSeparated) separatedVideoUrl else combinedCandidateUrl ?: separatedVideoUrl ?: return null
        val audioUrl = separatedAudioUrl.takeIf { useSeparated }
        return TrailerPlaybackSource(videoUrl = videoUrl, audioUrl = audioUrl)
    }

    private fun fetchPlayerResponse(
        apiKey: String,
        videoId: String,
        client: YouTubeClient,
        visitorData: String?
    ): JSONObject? {
        val encodedKey = URLEncoder.encode(apiKey, StandardCharsets.UTF_8.name())
        val endpoint = "https://www.youtube.com/youtubei/v1/player?key=$encodedKey"
        val headers = LinkedHashMap<String, String>(defaultHeaders).apply {
            put("content-type", "application/json")
            put("origin", "https://www.youtube.com")
            put("x-youtube-client-name", client.id)
            put("x-youtube-client-version", client.version)
            put("user-agent", client.userAgent)
            if (!visitorData.isNullOrBlank()) put("x-goog-visitor-id", visitorData)
        }
        val payload = JSONObject()
            .put("videoId", videoId)
            .put("contentCheckOk", true)
            .put("racyCheckOk", true)
            .put("context", JSONObject().put("client", client.context))
            .put(
                "playbackContext",
                JSONObject().put("contentPlaybackContext", JSONObject().put("html5Preference", "HTML5_PREF_WANTS"))
            )
            .toString()
        val request = Request.Builder()
            .url(endpoint)
            .headers(buildHeaders(headers))
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val body = response.body.string()
            runCatching { JSONObject(body) }.getOrNull()
        }
    }

    private fun collectFormats(
        formats: JSONArray?,
        client: YouTubeClient,
        progressiveOnly: Boolean,
        progressive: MutableList<StreamCandidate>,
        adaptiveVideo: MutableList<StreamCandidate>,
        adaptiveAudio: MutableList<StreamCandidate>
    ) {
        if (formats == null) return
        for (i in 0 until formats.length()) {
            val format = formats.optJSONObject(i) ?: continue
            val url = format.optString("url").takeIf { it.isNotBlank() } ?: continue
            val mimeType = format.optString("mimeType").orEmpty()
            val hasVideo = mimeType.contains("video/")
            val hasAudio = mimeType.contains("audio/")
            if (progressiveOnly) {
                if (!hasVideo && mimeType.isNotBlank()) continue
                val height = resolveHeight(format)
                val fps = format.optInt("fps", 0)
                val bitrate = resolveBitrate(format)
                progressive += StreamCandidate(
                    client = client.key,
                    priority = client.priority,
                    url = url,
                    score = height * 1_000_000_000.0 + fps * 1_000_000.0 + bitrate,
                    bitrate = bitrate.toLong(),
                    hasN = hasNParam(url),
                    height = height,
                    ext = if (mimeType.contains("webm")) "webm" else "mp4"
                )
            } else if (hasVideo) {
                val height = resolveHeight(format)
                val fps = format.optInt("fps", 0)
                val bitrate = resolveBitrate(format)
                adaptiveVideo += StreamCandidate(
                    client = client.key,
                    priority = client.priority,
                    url = url,
                    score = height * 1_000_000_000.0 + fps * 1_000_000.0 + bitrate,
                    bitrate = bitrate.toLong(),
                    hasN = hasNParam(url),
                    height = height,
                    ext = if (mimeType.contains("webm")) "webm" else "mp4"
                )
            } else if (hasAudio) {
                val bitrate = resolveBitrate(format)
                val sampleRate = format.optString("audioSampleRate").toDoubleOrNull() ?: format.optDouble("audioSampleRate", 0.0).takeIf { it.isFinite() } ?: 0.0
                val isDefaultAudio = format.optJSONObject("audioTrack")?.let {
                    if (it.has("audioIsDefault")) it.optBoolean("audioIsDefault", true) else true
                } ?: true
                adaptiveAudio += StreamCandidate(
                    client = client.key,
                    priority = client.priority,
                    url = url,
                    score = bitrate * 1_000_000.0 + sampleRate,
                    bitrate = bitrate.toLong(),
                    hasN = hasNParam(url),
                    height = 0,
                    ext = if (mimeType.contains("webm")) "webm" else "m4a",
                    isDefaultAudioTrack = isDefaultAudio
                )
            }
        }
    }

    private fun parseHlsBestVariant(manifestUrl: String): Pair<Int, Long>? {
        val body = performGet(manifestUrl, defaultHeaders) ?: return null
        val lines = body.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
        var bestHeight = 0
        var bestBandwidth = 0L
        for (i in lines.indices) {
            val line = lines[i]
            if (!line.startsWith("#EXT-X-STREAM-INF:")) continue
            val next = lines.getOrNull(i + 1) ?: continue
            if (next.startsWith('#')) continue
            val attrs = parseHlsAttributes(line)
            val height = attrs["RESOLUTION"]?.substringAfter('x')?.toIntOrNull() ?: 0
            val bandwidth = attrs["BANDWIDTH"]?.toLongOrNull() ?: 0L
            if (height > bestHeight || (height == bestHeight && bandwidth > bestBandwidth)) {
                bestHeight = height
                bestBandwidth = bandwidth
            }
        }
        return if (bestHeight > 0 || bestBandwidth > 0L) bestHeight to bestBandwidth else null
    }

    private fun parseHlsAttributes(line: String): Map<String, String> {
        val raw = line.substringAfter(':', "")
        val out = LinkedHashMap<String, String>()
        val key = StringBuilder()
        val value = StringBuilder()
        var inKey = true
        var inQuote = false
        for (ch in raw) {
            when {
                inKey && ch == '=' -> inKey = false
                inKey -> key.append(ch)
                ch == '"' -> inQuote = !inQuote
                ch == ',' && !inQuote -> {
                    val k = key.toString().trim()
                    if (k.isNotEmpty()) out[k] = value.toString().trim()
                    key.clear()
                    value.clear()
                    inKey = true
                }
                else -> value.append(ch)
            }
        }
        val lastKey = key.toString().trim()
        if (lastKey.isNotEmpty()) out[lastKey] = value.toString().trim()
        return out
    }

    private suspend fun resolveReachableUrl(url: String): String? {
        if (!url.contains("googlevideo.com")) return url
        val parsed = url.toHttpUrlOrNull() ?: return null
        val servers = parsed.queryParameter("mn")
            ?.split(',')
            ?.map(String::trim)
            ?.filter(String::isNotEmpty)
            .orEmpty()
        val host = parsed.host
        val candidates = buildList {
            add(url)
            servers.forEachIndexed { index, server ->
                val alternate = host
                    .replaceFirst(RR_PREFIX_REGEX, "rr${index + 1}---")
                    .replaceFirst(SN_HOST_REGEX, server)
                if (alternate != host) {
                    add(parsed.newBuilder().host(alternate).build().toString())
                }
            }
        }.distinct()

        if (candidates.size == 1) return candidates.first().takeIf(::isUrlReachable)

        val winner = CompletableDeferred<String>()
        val probeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        return try {
            candidates.forEach { candidate ->
                probeScope.launch {
                    if (isUrlReachable(candidate)) winner.complete(candidate)
                }
            }
            withTimeoutOrNull(4_000L) { winner.await() }
        } finally {
            probeScope.cancel()
        }
    }

    private fun isUrlReachable(url: String): Boolean = runCatching {
        val parsed = url.toHttpUrlOrNull()
        val size = parsed?.queryParameter("clen")?.toLongOrNull()?.takeIf { it > 0L }
        val ranges = size?.let {
            listOf(
                0L to 65_535L.coerceAtMost(it - 1L),
                (it - 65_536L).coerceAtLeast(0L) to it - 1L
            ).distinct()
        } ?: listOf(0L to 0L)

        ranges.all { (start, end) ->
            val request = Request.Builder()
                .url(url)
                .headers(buildHeaders(defaultHeaders))
                .header("Range", "bytes=$start-$end")
                .get()
                .build()
            probeClient.newCall(request).execute().use { response ->
                response.code == 206 || (size == null && start == 0L && response.code in 200..299)
            }
        }
    }.getOrDefault(false)

    private fun performGet(url: String, headers: Map<String, String>): String? = runCatching {
        val request = Request.Builder().url(url).headers(buildHeaders(headers)).get().build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) null else response.body.string()
        }
    }.getOrNull()

    private fun buildHeaders(source: Map<String, String>): Headers = Headers.Builder().apply {
        source.forEach { (name, value) ->
            if (!name.equals("Accept-Encoding", ignoreCase = true)) {
                add(name, value)
            }
        }
        if (source.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
            add("User-Agent", defaultHeaders.getValue("user-agent"))
        }
    }.build()

    private fun resolveHeight(format: JSONObject): Int {
        val raw = format.optInt("height", 0)
        if (raw > 0) return raw
        return QUALITY_LABEL_REGEX.find(format.optString("qualityLabel"))?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    }

    private fun resolveBitrate(format: JSONObject): Double {
        val bitrate = format.optDouble("bitrate", Double.NaN)
        if (bitrate.isFinite() && bitrate > 0.0) return bitrate
        val avg = format.optDouble("averageBitrate", Double.NaN)
        return if (avg.isFinite() && avg > 0.0) avg else 0.0
    }

    private fun hasNParam(url: String): Boolean =
        !url.toHttpUrlOrNull()?.queryParameter("n").isNullOrBlank()

    private fun sortCandidates(items: List<StreamCandidate>): List<StreamCandidate> = items.sortedWith(
        compareBy<StreamCandidate> { if (it.isDefaultAudioTrack) 0 else 1 }
            .thenByDescending { it.score }
            .thenBy { if (it.hasN) 1 else 0 }
            .thenBy {
                when (it.ext) {
                    "mp4", "m4a" -> 0
                    "webm" -> 1
                    else -> 2
                }
            }
            .thenBy { it.priority }
    )

    private fun pickBestForClient(items: List<StreamCandidate>, clientKey: String): StreamCandidate? {
        val sameClient = items.filter { it.client == clientKey }
        return sortCandidates(if (sameClient.isNotEmpty()) sameClient else items).firstOrNull()
    }
}
