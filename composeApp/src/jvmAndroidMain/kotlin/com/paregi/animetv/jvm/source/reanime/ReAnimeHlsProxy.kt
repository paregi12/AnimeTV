package com.paregi.animetv.jvm.source.reanime

import com.paregi.animetv.jvm.JvmLogger
import com.paregi.animetv.jvm.JvmNetworkStack
import com.paregi.animetv.jvm.JvmUrlUtils
import com.paregi.animetv.jvm.NetworkResponse
import com.paregi.animetv.jvm.NoOpJvmLogger
import com.paregi.animetv.jvm.executeValidatedUpstream
import com.paregi.animetv.jvm.isPassthroughKeyUri
import com.paregi.animetv.jvm.readStreamBounded
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.IOException
import java.io.OutputStream
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets
import java.util.Locale

/** ReAnime/FlixCloud HLS manifest and obfuscated segment adaptation for the local player proxy. */
internal class ReAnimeHlsProxy(
    private val networkStack: JvmNetworkStack,
    private val endpoint: () -> Pair<Int, String>,
    private val maskForId: (String?) -> ByteArray,
    private val trackConnection: (Closeable) -> Unit = {},
    private val untrackConnection: (Closeable) -> Unit = {},
    private val logger: JvmLogger = NoOpJvmLogger
) {
    fun servePlaylist(
        out: OutputStream,
        url: String,
        wPayload: String,
        root: Boolean,
        maskId: String? = null,
        headOnly: Boolean = false,
        onHeadersSent: () -> Unit = {}
    ) {
        val master = root || isMasterPlaylist(url)
        val fetchUrl = if (master && !isEncDecHost(url)) {
            val encodedUrl = JvmUrlUtils.encodeComponent(url)
            val encodedPayload = JvmUrlUtils.encodeComponent(wPayload)
            "https://enc-dec.app/api/parse-flixcloud?url=" + encodedUrl + "&w_payload=" + encodedPayload
        } else url

        var text: String? = null
        var attempt = 0
        while (text == null) {
            var connection: NetworkResponse? = null
            try {
                connection = upstreamReAnime(fetchUrl).also(trackConnection)
                val status = connection.responseCode
                if (status !in 200..299) {
                    logger.warn(TAG, "Playlist upstream HTTP $status: $fetchUrl")
                    onHeadersSent()
                    return response(out, status, "Upstream Error", "text/plain", ByteArray(0), headOnly)
                }
                val body = connection.inputStream?.use { readStreamBounded(it, MAX_PLAYLIST_BYTES) }
                    ?: run {
                        onHeadersSent()
                        return response(out, 502, "Bad Gateway", "text/plain", ByteArray(0), headOnly)
                    }
                text = body.toString(StandardCharsets.UTF_8)
            } catch (e: SocketTimeoutException) {
                attempt++
                if (attempt >= MAX_PLAYLIST_ATTEMPTS) {
                    logger.warn(TAG, "Manifest timeout after $attempt attempts", e)
                    onHeadersSent()
                    runCatching {
                        response(
                            out,
                            503,
                            "Service Unavailable",
                            "text/plain",
                            (e.message ?: "Upstream timeout").toByteArray(StandardCharsets.UTF_8),
                            headOnly
                        )
                    }
                    return
                }
                logger.warn(TAG, "Manifest timeout, retrying... (Attempt $attempt/$MAX_PLAYLIST_ATTEMPTS)")
            } finally {
                connection?.let {
                    untrackConnection(it)
                    it.close()
                }
            }
        }

        if (!text.removePrefix("\uFEFF").trimStart().startsWith("#EXTM3U")) {
            logger.warn(TAG, "Playlist upstream was not an M3U8 manifest: $fetchUrl")
            onHeadersSent()
            return response(out, 502, "Bad Gateway", "text/plain", ByteArray(0), headOnly)
        }
        val parentUrl = if (isEncDecHost(url)) {
            JvmUrlUtils.queryParam(url, "url") ?: url
        } else url
        val rewritten = rewriteReAnimeManifest(text, parentUrl, wPayload, maskId)
            .toByteArray(StandardCharsets.UTF_8)
        onHeadersSent()
        response(out, 200, "OK", "application/vnd.apple.mpegurl", rewritten, headOnly)
    }

    fun isManifestRequest(url: String): Boolean = isPlaylistUrl(url)

    private fun rewriteReAnimeManifest(
        text: String,
        parentUrl: String,
        wPayload: String,
        maskId: String?
    ): String {
        val parent = parentUrl.toHttpUrlOrNull() ?: throw IOException("Invalid manifest URL")
        val master = text.contains("#EXT-X-STREAM-INF")
        return text.lineSequence().joinToString("\n", postfix = "\n") { line ->
            val trimmed = line.trim()
            when {
                trimmed.isEmpty() -> line
                !trimmed.startsWith("#") -> {
                    val resolvedUrl = parent.resolve(trimmed)?.toString()
                        ?: throw IOException("Invalid manifest entry URL")
                    val resolved = ensureReAnimeToken(resolvedUrl, parentUrl)
                    reAnimeProxyUrl(resolved, wPayload, master || isPlaylistUrl(resolved), maskId = maskId)
                }
                else -> {
                    val cleanedLine = if (trimmed.startsWith("#EXT-X-STREAM-INF")) fixBandwidth(line) else line
                    if (URI_REGEX.containsMatchIn(cleanedLine)) {
                        val isKeyLine = trimmed.startsWith("#EXT-X-KEY") ||
                            trimmed.startsWith("#EXT-X-SESSION-KEY")
                        val forcePlaylist = trimmed.startsWith("#EXT-X-MEDIA") ||
                            trimmed.startsWith("#EXT-X-I-FRAME-STREAM-INF")
                        URI_REGEX.replace(cleanedLine) { match ->
                            val rawUri = match.groupValues[1]
                            if (rawUri.isEmpty() || (isKeyLine && isPassthroughKeyUri(rawUri))) {
                                match.value
                            } else {
                                val resolvedUrl = parent.resolve(rawUri)?.toString()
                                    ?: throw IOException("Invalid manifest tag URL")
                                val resolved = ensureReAnimeToken(resolvedUrl, parentUrl)
                                val playlist = !isKeyLine && (forcePlaylist || isPlaylistUrl(resolved))
                                "URI=\"" + reAnimeProxyUrl(resolved, wPayload, playlist, plain = isKeyLine, maskId = maskId) + "\""
                            }
                        }
                    } else {
                        cleanedLine
                    }
                }
            }
        }
    }

    private fun fixBandwidth(line: String): String {
        val peak = BANDWIDTH_REGEX.find(line)?.groupValues?.get(1)?.toLongOrNull() ?: return line
        if (peak >= 100_000L) return line
        val avg = AVERAGE_BANDWIDTH_REGEX.find(line)?.groupValues?.get(1)?.toLongOrNull()
        val fixed = if (avg != null && avg > 100_000L) avg else peak * 1000L
        return BANDWIDTH_REGEX.replaceFirst(line, "BANDWIDTH=$fixed")
    }

    private fun reAnimeProxyUrl(
        url: String,
        wPayload: String,
        playlist: Boolean,
        plain: Boolean = false,
        maskId: String? = null
    ): String {
        val (activePort, activeToken) = endpoint()
        val query = StringBuilder("url=").append(JvmUrlUtils.encodeComponent(url))
            .append("&re=1")
        if (playlist) query.append("&m3u8=1")
        if (plain) query.append("&plain=1")
        if (wPayload.isNotBlank()) query.append("&wp=").append(JvmUrlUtils.encodeComponent(wPayload))
        if (!maskId.isNullOrBlank()) query.append("&mk=").append(maskId)
        query.append("&st=").append(activeToken)
        val path = if (playlist) "/proxy/playlist.m3u8?" else "/proxy?"
        return "http://127.0.0.1:" + activePort + path + query
    }

    private fun isEncDecHost(url: String): Boolean {
        val host = url.toHttpUrlOrNull()?.host?.lowercase(Locale.ROOT) ?: return false
        return host == "enc-dec.app" || host.endsWith(".enc-dec.app")
    }

    private fun isMasterPlaylist(url: String): Boolean {
        if (isEncDecHost(url)) return false
        val parsed = url.toHttpUrlOrNull() ?: return false
        val path = parsed.encodedPath.lowercase(Locale.ROOT)
        if (!path.endsWith(".m3u8")) return false
        val host = parsed.host.lowercase(Locale.ROOT)
        val isFlixHost = host == "flixcloud.cc" || host.endsWith(".flixcloud.cc")
        val fileName = path.substringAfterLast('/')
        return fileName == "master.m3u8" ||
            (isFlixHost && fileName != "audio.m3u8" && fileName != "video.m3u8")
    }

    private fun isPlaylistUrl(url: String, depth: Int = 0): Boolean {
        val path = url.toHttpUrlOrNull()?.encodedPath?.lowercase(Locale.ROOT) ?: url.lowercase(Locale.ROOT)
        if (path.endsWith(".m3u8")) return true
        // Proxy-wrapped manifests (e.g. enc-dec.app/api/parse-flixcloud?url=...) carry the real playlist path in ?url=.
        if (depth < 2) {
            val nested = JvmUrlUtils.queryParam(url, "url")
            if (!nested.isNullOrBlank()) return isPlaylistUrl(nested, depth + 1)
        }
        return false
    }

    private fun ensureReAnimeToken(url: String, parentUrl: String): String {
        val parsed = url.toHttpUrlOrNull() ?: return url
        if (!parsed.queryParameter("token").isNullOrEmpty()) return url
        var current = parentUrl
        repeat(3) {
            val parent = current.toHttpUrlOrNull() ?: return url
            val token = parent.queryParameter("token")
            if (!token.isNullOrEmpty()) {
                return parsed.newBuilder().setQueryParameter("token", token).build().toString()
            }
            current = parent.queryParameter("url") ?: return url
        }
        return url
    }

    fun serveSegment(
        out: OutputStream,
        url: String,
        rangeStart: Long,
        rangeEnd: Long?,
        sendRange: Boolean,
        plain: Boolean = false,
        maskId: String? = null,
        headOnly: Boolean = false,
        onHeadersSent: () -> Unit = {}
    ) {
        var headersWritten = false
        var connection: NetworkResponse? = null
        try {
            val upstreamRange = if (plain) rangeStart else 0L
            val upstreamEnd = if (plain) rangeEnd else null
            val sendUpstreamRange = plain && sendRange && (upstreamRange > 0L || upstreamEnd != null)
            val method = if (headOnly && plain) "HEAD" else "GET"
            connection = upstreamReAnime(url, upstreamRange, upstreamEnd, sendUpstreamRange, method).also(trackConnection)
            val status = connection.responseCode
            if (status !in 200..299) {
                logger.warn(TAG, "Segment upstream HTTP $status: $url")
                onHeadersSent()
                headersWritten = true
                return response(out, status, "Upstream Error", "text/plain", ByteArray(0), headOnly)
            }
            if (headOnly && plain) {
                val length = connection.getHeaderFieldLong("Content-Length", -1)
                val headers = buildHeaders(
                    partial = status == 206 && sendUpstreamRange,
                    contentType = connection.getHeaderField("Content-Type") ?: "application/octet-stream",
                    contentLength = length,
                    contentRange = connection.getHeaderField("Content-Range"),
                    acceptRanges = true
                )
                onHeadersSent()
                headersWritten = true
                out.write(headers.toByteArray(StandardCharsets.UTF_8))
                out.flush()
                return
            }
            val input = connection.inputStream ?: run {
                onHeadersSent()
                headersWritten = true
                return response(out, 502, "Bad Gateway", "text/plain", ByteArray(0), headOnly)
            }
            val stream = BufferedInputStream(input)
            var headerBytes = 0
            if (!plain) {
                stream.mark(32)
                val probe = ByteArray(13)
                var count = 0
                while (count < probe.size) {
                    val read = stream.read(probe, count, probe.size - count)
                    if (read <= 0) break
                    count += read
                }
                stream.reset()
                if (count > 0) headerBytes = detectReAnimeHeader(probe.copyOf(count))
            }
            val contentLength = connection.getHeaderFieldLong("Content-Length", -1)
            val totalPlainLength = if (contentLength >= 0) (contentLength - headerBytes).coerceAtLeast(0L) else -1L
            val contentType = if (headerBytes > 0) {
                "video/mp2t"
            } else {
                connection.getHeaderField("Content-Type") ?: "application/octet-stream"
            }

            if (!plain && sendRange && (rangeStart > 0L || rangeEnd != null)) {
                if (totalPlainLength >= 0L && rangeStart >= totalPlainLength) {
                    onHeadersSent()
                    headersWritten = true
                    val header = "HTTP/1.1 416 Range Not Satisfiable\r\n" +
                        "Content-Range: bytes */$totalPlainLength\r\n" +
                        "Connection: close\r\nContent-Length: 0\r\n\r\n"
                    out.write(header.toByteArray(StandardCharsets.UTF_8))
                    out.flush()
                    return
                }
                val resolvedEnd = when {
                    totalPlainLength >= 0L -> minOf(rangeEnd ?: (totalPlainLength - 1L), totalPlainLength - 1L)
                    else -> rangeEnd
                }
                if (resolvedEnd != null && resolvedEnd >= rangeStart) {
                    val outLength = resolvedEnd - rangeStart + 1L
                    val contentRange = if (totalPlainLength >= 0L) {
                        "bytes $rangeStart-$resolvedEnd/$totalPlainLength"
                    } else {
                        "bytes $rangeStart-$resolvedEnd/*"
                    }
                    val headers = buildHeaders(
                        partial = true,
                        contentType = contentType,
                        contentLength = if (totalPlainLength >= 0L) outLength else -1L,
                        contentRange = contentRange,
                        acceptRanges = true
                    )
                    onHeadersSent()
                    headersWritten = true
                    out.write(headers.toByteArray(StandardCharsets.UTF_8))
                    if (headOnly) {
                        out.flush()
                        return
                    }
                    streamMasked(stream, out, headerBytes + rangeStart, outLength, maskForId(maskId), rangeStart, applyMask = headerBytes > 0)
                    out.flush()
                    return
                }
            }

            val headers = buildHeaders(
                partial = status == 206 && sendUpstreamRange,
                contentType = contentType,
                contentLength = totalPlainLength,
                contentRange = if (plain) connection.getHeaderField("Content-Range") else null,
                acceptRanges = plain || totalPlainLength >= 0L
            )
            onHeadersSent()
            headersWritten = true
            out.write(headers.toByteArray(StandardCharsets.UTF_8))
            if (headOnly) {
                out.flush()
                return
            }
            streamMasked(
                stream = stream,
                out = out,
                skipBytes = headerBytes.toLong(),
                maxOutputBytes = null,
                mask = maskForId(maskId),
                maskOffset = 0L,
                applyMask = !plain && headerBytes > 0
            )
            out.flush()
        } catch (e: SocketTimeoutException) {
            logger.warn(TAG, "Segment upstream timeout", e)
            if (!headersWritten) {
                onHeadersSent()
                runCatching {
                    response(
                        out,
                        503,
                        "Service Unavailable",
                        "text/plain",
                        (e.message ?: "Upstream timeout").toByteArray(StandardCharsets.UTF_8),
                        headOnly
                    )
                }
            }
        } catch (e: IOException) {
            if (!headersWritten) {
                logger.warn(TAG, "Segment stream failed", e)
                onHeadersSent()
                runCatching { response(out, 502, "Bad Gateway", "text/plain", ByteArray(0), headOnly) }
            }
        } finally {
            connection?.let {
                untrackConnection(it)
                it.close()
            }
        }
    }

    private fun streamMasked(
        stream: BufferedInputStream,
        out: OutputStream,
        skipBytes: Long,
        maxOutputBytes: Long?,
        mask: ByteArray,
        maskOffset: Long,
        applyMask: Boolean
    ) {
        var skipped = 0L
        while (skipped < skipBytes) {
            val count = stream.skip(skipBytes - skipped)
            if (count <= 0L) {
                if (stream.read() < 0) break else skipped++
            } else {
                skipped += count
            }
        }
        val maskLen = mask.size
        val buffer = ByteArray(8192)
        var maskIdx = if (maskLen > 0) (maskOffset % maskLen).toInt() else 0
        var remaining = maxOutputBytes ?: Long.MAX_VALUE
        while (remaining > 0L) {
            val toRead = minOf(buffer.size.toLong(), remaining).toInt()
            val count = stream.read(buffer, 0, toRead)
            if (count < 0) break
            if (applyMask && maskLen > 0) {
                var i = 0
                while (i < count) {
                    buffer[i] = (buffer[i].toInt() xor mask[maskIdx].toInt()).toByte()
                    i++
                    maskIdx++
                    if (maskIdx == maskLen) maskIdx = 0
                }
            }
            out.write(buffer, 0, count)
            if (maxOutputBytes != null) remaining -= count
        }
    }

    private fun detectReAnimeHeader(data: ByteArray): Int {
        if (data.size >= 12 && data[0] == 0x52.toByte() && data[1] == 0x49.toByte() &&
            data[2] == 0x46.toByte() && data[3] == 0x46.toByte() && data[8] == 0x57.toByte() &&
            data[9] == 0x45.toByte() && data[10] == 0x42.toByte() && data[11] == 0x50.toByte()
        ) return 12
        if (data.size >= 8 && data[0] == 0x89.toByte() && data[1] == 0x50.toByte() &&
            data[2] == 0x4E.toByte() && data[3] == 0x47.toByte() && data[4] == 0x0D.toByte() &&
            data[5] == 0x0A.toByte() && data[6] == 0x1A.toByte() && data[7] == 0x0A.toByte()
        ) return 8
        return 0
    }

    private fun upstreamReAnime(
        url: String,
        rangeStart: Long = 0,
        rangeEnd: Long? = null,
        sendRange: Boolean = rangeStart > 0L,
        method: String = "GET"
    ): NetworkResponse {
        val headers = buildMap {
            put("Accept", "*/*")
            put("User-Agent", USER_AGENT)
            if (isEncDecHost(url)) {
                put("Origin", "https://enc-dec.app")
                put("Referer", "https://enc-dec.app/")
            } else {
                put("Origin", "https://flixcloud.cc")
                put("Referer", "https://flixcloud.cc/")
                put("Sec-Fetch-Dest", "empty")
                put("Sec-Fetch-Mode", "cors")
                put("Sec-Fetch-Site", "same-site")
            }
            if (sendRange && (rangeStart > 0L || rangeEnd != null)) {
                val rangeValue = if (rangeEnd != null) "bytes=$rangeStart-$rangeEnd" else "bytes=$rangeStart-"
                put("Range", rangeValue)
            }
        }
        return executeValidatedUpstream(
            networkStack = networkStack,
            url = url,
            method = method,
            headers = headers,
            connectTimeoutMs = 15_000,
            readTimeoutMs = 30_000,
            bypassDiskCache = true
        )
    }

    private fun sanitizeHeaderValue(value: String): String =
        value.replace("\r", "").replace("\n", "").trim()

    private fun buildHeaders(
        partial: Boolean,
        contentType: String,
        contentLength: Long,
        contentRange: String?,
        acceptRanges: Boolean
    ): String {
        val headers = StringBuilder("HTTP/1.1 ")
            .append(if (partial) "206 Partial Content" else "200 OK").append("\r\n")
            .append("Content-Type: ").append(sanitizeHeaderValue(contentType)).append("\r\n")
            .append("Connection: close\r\n")
        if (acceptRanges) headers.append("Accept-Ranges: bytes\r\n")
        if (contentLength >= 0) headers.append("Content-Length: ").append(contentLength).append("\r\n")
        contentRange?.let { headers.append("Content-Range: ").append(sanitizeHeaderValue(it)).append("\r\n") }
        return headers.append("\r\n").toString()
    }

    private fun response(
        out: OutputStream,
        status: Int,
        label: String,
        type: String,
        body: ByteArray,
        headOnly: Boolean = false
    ) {
        val header = "HTTP/1.1 " + status + " " + label + "\r\nContent-Type: " + sanitizeHeaderValue(type) +
            "\r\nConnection: close\r\nContent-Length: " + body.size + "\r\n\r\n"
        out.write(header.toByteArray(StandardCharsets.UTF_8))
        if (!headOnly && body.isNotEmpty()) out.write(body)
        out.flush()
    }

    private companion object {
        const val TAG = "ReAnimeHlsProxy"
        const val MAX_PLAYLIST_ATTEMPTS = 3
        const val MAX_PLAYLIST_BYTES = 4 * 1024 * 1024
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/136.0.0.0 Mobile Safari/537.36"
        val URI_REGEX = Regex("URI=\"([^\"]*)\"")
        val BANDWIDTH_REGEX = Regex("""(?<![A-Z-])BANDWIDTH=(\d+)""")
        val AVERAGE_BANDWIDTH_REGEX = Regex("""AVERAGE-BANDWIDTH=(\d+)""")
    }
}
