package com.paregi.animetv.jvm

import com.paregi.animetv.jvm.source.reanime.ReAnimeHlsProxy
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Local loopback HLS adapter for Gotaku's encrypted playlists and segment prefixes. */
class LocalStreamProxy(
    private val networkStack: JvmNetworkStack,
    private val logger: JvmLogger = NoOpJvmLogger
) : AutoCloseable {
    @Volatile private var server: ServerSocket? = null
    @Volatile private var workers: ExecutorService? = null
    @Volatile private var acceptThread: Thread? = null
    @Volatile private var port: Int = 0
    @Volatile private var sessionToken: String = ""
    private val activeResources = ConcurrentHashMap.newKeySet<Closeable>()
    private val fullPathBySession = object : LinkedHashMap<String, Boolean>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean = size > 16
    }
    private val reAnimeMasks = object : LinkedHashMap<String, ByteArray>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?): Boolean = size > 32
    }
    private val fallbackHostSets = object : LinkedHashMap<String, List<String>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<String>>?): Boolean = size > 32
    }
    private val reAnimeMask = AtomicReference(byteArrayOf(
        157.toByte(), 42, 241.toByte(), 71, 179.toByte(), 142.toByte(), 92, 112,
        166.toByte(), 25, 228.toByte(), 59, 216.toByte(), 98, 15, 197.toByte()
    ))
    private val reAnimeProxy = ReAnimeHlsProxy(
        networkStack = networkStack,
        endpoint = ::currentEndpoint,
        maskForId = ::maskForId,
        trackConnection = ::trackResource,
        untrackConnection = ::untrackResource,
        logger = logger
    )

    @Synchronized
    fun start() {
        if (server?.isClosed == false) return
        val listener = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
        val tokenBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        sessionToken = tokenBytes.joinToString("") { "%02x".format(Locale.ROOT, it) }
        server = listener
        port = listener.localPort
        val pool = ThreadPoolExecutor(
            MAX_WORKER_THREADS,
            MAX_WORKER_THREADS,
            30L,
            TimeUnit.SECONDS,
            LinkedBlockingQueue(64)
        ).apply { allowCoreThreadTimeOut(true) }
        workers = pool
        val thread = Thread({
            while (!listener.isClosed) {
                try {
                    val socket = listener.accept()
                    try {
                        pool.execute { handle(socket) }
                    } catch (_: RejectedExecutionException) {
                        runCatching { socket.close() }
                    }
                } catch (error: Exception) {
                    if (!listener.isClosed) logger.warn(TAG, "Proxy accept failed", error)
                }
            }
        }, "StreamProxy-Accept").apply {
            isDaemon = true
            start()
        }
        acceptThread = thread
    }

    @Synchronized
    private fun ensureEndpoint(): Pair<Int, String> {
        start()
        return port to sessionToken
    }

    @Synchronized
    private fun currentEndpoint(): Pair<Int, String> = port to sessionToken

    private fun registerReAnimeMask(mask: ByteArray?): String? {
        if (mask == null || mask.isEmpty()) return null
        val digest = MessageDigest.getInstance("SHA-256").digest(mask)
        val id = (0 until 8).joinToString("") { "%02x".format(Locale.ROOT, digest[it]) }
        synchronized(reAnimeMasks) {
            reAnimeMasks[id] = mask.copyOf()
        }
        return id
    }

    private fun maskForId(maskId: String?): ByteArray {
        if (!maskId.isNullOrBlank()) {
            synchronized(reAnimeMasks) {
                reAnimeMasks[maskId]?.copyOf()
            }?.let { return it }
        }
        return reAnimeMask.get()
    }

    private fun registerFallbackHosts(hosts: List<String>): String? {
        val clean = hosts.mapNotNull { raw ->
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return@mapNotNull null
            val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
            withScheme.toHttpUrlOrNull()?.host?.lowercase(Locale.ROOT)
        }.distinct()
        if (clean.isEmpty()) return null
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(clean.joinToString("\n").toByteArray(StandardCharsets.UTF_8))
        val id = (0 until 8).joinToString("") { "%02x".format(Locale.ROOT, digest[it]) }
        synchronized(fallbackHostSets) {
            fallbackHostSets[id] = clean
        }
        return id
    }

    private fun fallbackHostsForId(hostsId: String?): List<String> {
        if (hostsId.isNullOrBlank()) return emptyList()
        return synchronized(fallbackHostSets) { fallbackHostSets[hostsId].orEmpty() }
    }

    @JvmOverloads
    fun createPlaylistUrl(
        source: String,
        key: String?,
        segmentBytes: Int,
        referer: String? = null,
        hosts: List<String> = emptyList()
    ): String {
        val (activePort, activeToken) = ensureEndpoint()
        return proxyUrl(
            url = source,
            key = key,
            segmentBytes = segmentBytes,
            playlist = true,
            referer = referer,
            hostsId = registerFallbackHosts(hosts),
            activePort = activePort,
            activeToken = activeToken
        )
    }

    @JvmOverloads
    fun createSubtitleUrl(
        source: String,
        referer: String? = null,
        nonce: ByteArray? = null,
        formatHint: String? = null,
        key: String? = null,
        segmentBytes: Int = 0,
        hosts: List<String> = emptyList()
    ): String {
        val (activePort, activeToken) = ensureEndpoint()
        val normalizedHint = formatHint?.trim()?.lowercase(Locale.ROOT)?.let { hint ->
            when {
                hint == "ass" || hint.contains("x-ass") || hint == "text/ass" || hint.endsWith("/ass") -> "ass"
                hint == "ssa" || hint.contains("x-ssa") || hint == "text/ssa" || hint.endsWith("/ssa") -> "ssa"
                hint == "srt" || hint.contains("subrip") || hint == "text/srt" || hint.endsWith("/srt") -> "srt"
                hint == "vtt" || hint.contains("vtt") -> "vtt"
                else -> null
            }
        }
        val sourceExt = source.substringBefore('?')
            .substringBefore('#')
            .substringAfterLast('.', "")
            .lowercase(Locale.ROOT)
        val proxyExt = when {
            sourceExt in SUBTITLE_EXTENSIONS -> sourceExt
            normalizedHint != null -> normalizedHint
            else -> "vtt"
        }
        val query = StringBuilder("url=").append(JvmUrlUtils.encodeComponent(source)).append("&sub=1")
        if (referer != null) query.append("&ref=").append(JvmUrlUtils.encodeComponent(referer))
        if (nonce != null && nonce.isNotEmpty()) {
            query.append("&cn=").append(JvmUrlUtils.encodeComponent(GotakuCrypto.encodeUrlSafe(nonce)))
        } else if (!key.isNullOrBlank() && segmentBytes > 0) {
            query.append("&key=").append(JvmUrlUtils.encodeComponent(key))
                .append("&sb=").append(segmentBytes)
        }
        registerFallbackHosts(hosts)?.let { hostsId ->
            query.append("&fh=").append(hostsId)
        }
        query.append("&st=").append(activeToken)
        return "http://127.0.0.1:" + activePort + "/proxy/subtitles." + proxyExt + "?" + query
    }

    fun updateReAnimeMask(mask: ByteArray) {
        if (mask.isNotEmpty()) reAnimeMask.set(mask.copyOf())
    }

    @JvmOverloads
    fun createReAnimePlaylistUrl(source: String, wPayload: String, mask: ByteArray? = null): String {
        val (activePort, activeToken) = ensureEndpoint()
        val maskId = registerReAnimeMask(mask)
        val query = StringBuilder("url=").append(JvmUrlUtils.encodeComponent(source))
            .append("&re=1&m3u8=1")
        if (wPayload.isNotBlank()) query.append("&wp=").append(JvmUrlUtils.encodeComponent(wPayload))
        if (maskId != null) query.append("&mk=").append(maskId)
        query.append("&st=").append(activeToken)
        return "http://127.0.0.1:" + activePort + "/manifest.m3u8?" + query
    }

    @Synchronized
    override fun close() {
        runCatching { server?.close() }
        server = null
        port = 0
        sessionToken = ""
        acceptThread?.interrupt()
        acceptThread = null
        activeResources.toList().forEach { resource ->
            activeResources.remove(resource)
            runCatching { resource.close() }
        }
        workers?.shutdownNow()
        workers = null
        synchronized(fullPathBySession) {
            fullPathBySession.clear()
        }
        synchronized(reAnimeMasks) {
            reAnimeMasks.clear()
        }
        synchronized(fallbackHostSets) {
            fallbackHostSets.clear()
        }
    }

    private fun trackResource(resource: Closeable) {
        activeResources.add(resource)
    }

    private fun untrackResource(resource: Closeable) {
        activeResources.remove(resource)
    }

    private fun handle(socket: Socket) {
        trackResource(socket)
        try {
            socket.use { client ->
                var headersSent = false
                val markHeadersSent = { headersSent = true }
                var isHead = false
                try {
                    client.soTimeout = SOCKET_SO_TIMEOUT_MS
                    val reader = BufferedReader(InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8))
                    val parts = (reader.readLine() ?: return).split(' ')
                    if (parts.size < 2) return
                    val method = parts[0].uppercase(Locale.ROOT)
                    isHead = method == "HEAD"
                    var rangeStart = 0L
                    var rangeEnd: Long? = null
                    var hasRangeHeader = false
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        if (line.startsWith("range:", ignoreCase = true)) {
                            val spec = line.substringAfter(':').trim()
                            if (spec.startsWith("bytes=", ignoreCase = true)) {
                                val rangePart = spec.substring(6).substringBefore(',').trim()
                                val dashIdx = rangePart.indexOf('-')
                                if (dashIdx > 0) {
                                    val parsedStart = rangePart.substring(0, dashIdx).trim().toLongOrNull()
                                    val parsedEnd = rangePart.substring(dashIdx + 1).trim().toLongOrNull()
                                    if (parsedStart != null && parsedStart >= 0L) {
                                        rangeStart = parsedStart
                                        rangeEnd = parsedEnd?.takeIf { it >= parsedStart }
                                        hasRangeHeader = true
                                    }
                                }
                            }
                        }
                    }
                    val out = client.getOutputStream()
                    if (method != "GET" && !isHead) {
                        markHeadersSent()
                        return response(out, 405, "Method Not Allowed", "text/plain", ByteArray(0), headOnly = false)
                    }
                    val target = parts[1]
                    val local = when {
                        target.startsWith("http://", ignoreCase = true) || target.startsWith("https://", ignoreCase = true) ->
                            target.toHttpUrlOrNull()
                        target.startsWith("/") ->
                            ("http://127.0.0.1$target").toHttpUrlOrNull()
                        else -> null
                    } ?: run {
                        markHeadersSent()
                        return badRequest(out, headOnly = isHead)
                    }
                    val requestPath = "/" + local.pathSegments.joinToString("/")
                    val expectedToken = sessionToken
                    val providedToken = local.queryParameter("st")
                    if (expectedToken.isEmpty() ||
                        providedToken == null ||
                        !MessageDigest.isEqual(
                            providedToken.toByteArray(StandardCharsets.UTF_8),
                            expectedToken.toByteArray(StandardCharsets.UTF_8)
                        )
                    ) {
                        markHeadersSent()
                        return response(out, 403, "Forbidden", "text/plain", ByteArray(0), headOnly = isHead)
                    }
                    val upstreamUrl = local.queryParameter("url") ?: run {
                        logger.warn(TAG, "Missing url query in proxy request: ${redactProxyTarget(target)}")
                        markHeadersSent()
                        return badRequest(out, headOnly = isHead)
                    }
                    if (!isAllowedUpstreamUrl(upstreamUrl, networkStack)) {
                        logger.warn(TAG, "Blocked upstream URL in proxy request: ${redactProxyTarget(target)}")
                        markHeadersSent()
                        return badRequest(out, headOnly = isHead)
                    }
                    val key = local.queryParameter("key")
                    val segmentBytes = local.queryParameter("sb")?.toIntOrNull() ?: 0
                    val referer = local.queryParameter("ref")
                    val hostsId = local.queryParameter("fh")?.takeIf { it.isNotBlank() }
                    when {
                        local.queryParameter("re") == "1" && (
                            local.queryParameter("m3u8") == "1" ||
                                requestPath.startsWith("/manifest") ||
                                reAnimeProxy.isManifestRequest(upstreamUrl)
                            ) -> {
                            reAnimeProxy.servePlaylist(
                                out = out,
                                url = upstreamUrl,
                                wPayload = local.queryParameter("wp").orEmpty(),
                                root = requestPath.startsWith("/manifest"),
                                maskId = local.queryParameter("mk"),
                                headOnly = isHead,
                                onHeadersSent = markHeadersSent
                            )
                        }
                        local.queryParameter("re") == "1" -> {
                            reAnimeProxy.serveSegment(
                                out = out,
                                url = upstreamUrl,
                                rangeStart = rangeStart,
                                rangeEnd = rangeEnd,
                                sendRange = hasRangeHeader,
                                plain = local.queryParameter("plain") == "1",
                                maskId = local.queryParameter("mk"),
                                headOnly = isHead,
                                onHeadersSent = markHeadersSent
                            )
                        }
                        local.queryParameter("sub") == "1" -> {
                            val rawNonce = local.queryParameter("cn")
                            val nonce = if (rawNonce != null) {
                                GotakuCrypto.decodeUrlSafe(rawNonce)?.takeIf { it.isNotEmpty() } ?: run {
                                    markHeadersSent()
                                    return badRequest(out, headOnly = isHead)
                                }
                            } else {
                                null
                            }
                            val proxyFormat = requestPath.substringAfterLast('.', "")
                                .lowercase(Locale.ROOT)
                                .takeIf { it in SUBTITLE_EXTENSIONS }
                            serveSubtitle(
                                out = out,
                                url = upstreamUrl,
                                referer = referer,
                                nonce = nonce,
                                key = key,
                                segmentBytes = segmentBytes,
                                hostsId = hostsId,
                                proxyFormat = proxyFormat,
                                headOnly = isHead,
                                onHeadersSent = markHeadersSent
                            )
                        }
                        local.queryParameter("m3u8") == "1" -> {
                            servePlaylist(out, upstreamUrl, key, segmentBytes, referer, hostsId, isHead, markHeadersSent)
                        }
                        local.queryParameter("plain") == "1" -> {
                            servePassthrough(out, upstreamUrl, rangeStart, rangeEnd, hasRangeHeader, referer, hostsId, isHead, markHeadersSent)
                        }
                        else -> {
                            serveSegment(out, upstreamUrl, key, segmentBytes, rangeStart, rangeEnd, hasRangeHeader, referer, hostsId, isHead, markHeadersSent)
                        }
                    }
                } catch (_: SocketTimeoutException) {
                    logger.warn(TAG, "Proxy upstream timeout")
                    if (!headersSent && !client.isClosed) {
                        runCatching {
                            response(
                                client.getOutputStream(),
                                503,
                                "Service Unavailable",
                                "text/plain",
                                "Upstream timeout".toByteArray(StandardCharsets.UTF_8),
                                headOnly = isHead
                            )
                        }
                    }
                } catch (error: IOException) {
                    if (!headersSent && !client.isClosed) {
                        logger.warn(TAG, "Proxy request I/O failed", error)
                        runCatching {
                            response(client.getOutputStream(), 502, "Bad Gateway", "text/plain", ByteArray(0), headOnly = isHead)
                        }
                    }
                } catch (error: Exception) {
                    logger.warn(TAG, "Proxy request failed", error)
                    if (!headersSent && !client.isClosed) {
                        runCatching {
                            response(client.getOutputStream(), 502, "Bad Gateway", "text/plain", ByteArray(0), headOnly = isHead)
                        }
                    }
                }
            }
        } finally {
            untrackResource(socket)
        }
    }

    private fun servePlaylist(
        out: OutputStream,
        url: String,
        key: String?,
        segmentBytes: Int,
        referer: String?,
        hostsId: String?,
        headOnly: Boolean,
        onHeadersSent: () -> Unit
    ) {
        val fallbackHosts = fallbackHostsForId(hostsId)
        var body: ByteArray? = null
        var attempt = 0
        while (body == null) {
            var connection: NetworkResponse? = null
            try {
                connection = upstreamWithFallback(url, fallbackHosts, referer = referer).also(::trackResource)
                val status = connection.responseCode
                if (status !in 200..299) {
                    logger.warn(TAG, "Playlist upstream HTTP $status: $url")
                    onHeadersSent()
                    return response(out, status, "Upstream Error", "text/plain", ByteArray(0), headOnly = headOnly)
                }
                body = connection.inputStream?.use { readStreamBounded(it, MAX_PLAYLIST_BYTES) }
                    ?: run {
                        onHeadersSent()
                        return response(out, 502, "Bad Gateway", "text/plain", ByteArray(0), headOnly = headOnly)
                    }
            } catch (error: SocketTimeoutException) {
                attempt++
                if (attempt >= 3) throw error
                logger.warn(TAG, "Manifest timeout, retrying ($attempt/3)")
            } finally {
                connection?.let {
                    untrackResource(it)
                    it.close()
                }
            }
        }

        val manifest = if (!key.isNullOrBlank()) {
            try {
                if (body.size < 28) error("Encrypted playlist too short (${body.size})")
                val seed = GotakuCrypto.decodeUrlSafe(key) ?: error("Bad playlist key")
                val parsedUrl = url.toHttpUrlOrNull()
                val token = parsedUrl?.queryParameter("token") ?: parsedUrl?.pathSegments?.getOrNull(3).orEmpty()
                val plKey = GotakuCrypto.hkdf(
                    seed,
                    token.toByteArray(StandardCharsets.UTF_8),
                    "pl|v1".toByteArray(StandardCharsets.UTF_8),
                    32
                ) ?: error("Could not derive playlist key")
                GotakuCrypto.gcm(
                    Cipher.DECRYPT_MODE,
                    plKey,
                    body.copyOfRange(0, 12),
                    body.copyOfRange(12, body.size)
                )?.toString(StandardCharsets.UTF_8) ?: error("Could not decrypt playlist")
            } catch (error: Exception) {
                logger.warn(TAG, "Playlist GCM decrypt failed: len=${body.size} - ${error.message}")
                val asText = String(body, StandardCharsets.UTF_8)
                if (asText.removePrefix("\uFEFF").trimStart().startsWith("#EXTM3U")) {
                    asText
                } else {
                    onHeadersSent()
                    return response(
                        out,
                        500,
                        "Internal Server Error",
                        "text/plain",
                        "Playlist decrypt failed: ${error.message}".toByteArray(StandardCharsets.UTF_8),
                        headOnly = headOnly
                    )
                }
            }
        } else {
            String(body, StandardCharsets.UTF_8)
        }
        if (!manifest.removePrefix("\uFEFF").trimStart().startsWith("#EXTM3U")) {
            logger.warn(TAG, "Playlist upstream was not an M3U8 manifest: $url")
            onHeadersSent()
            return response(out, 502, "Bad Gateway", "text/plain", ByteArray(0), headOnly = headOnly)
        }
        val (activePort, activeToken) = currentEndpoint()
        val rewritten = rewriteManifest(manifest, url, key, segmentBytes, referer, hostsId, activePort, activeToken)
            .toByteArray(StandardCharsets.UTF_8)
        onHeadersSent()
        response(out, 200, "OK", "application/vnd.apple.mpegurl", rewritten, headOnly = headOnly)
    }

    private fun rewriteManifest(
        text: String,
        parentUrl: String,
        key: String?,
        segmentBytes: Int,
        referer: String?,
        hostsId: String?,
        activePort: Int,
        activeToken: String
    ): String {
        val parent = parentUrl.toHttpUrlOrNull() ?: throw IOException("Invalid manifest URL")
        val master = text.contains("#EXT-X-STREAM-INF")
        return text.lineSequence().joinToString("\n", postfix = "\n") { line ->
            val trimmed = line.trim()
            when {
                trimmed.isEmpty() -> line
                !trimmed.startsWith("#") -> {
                    val resolved = parent.resolve(trimmed)?.toString()
                        ?: throw IOException("Invalid manifest entry URL")
                    proxyUrl(
                        url = resolved,
                        key = key,
                        segmentBytes = segmentBytes,
                        playlist = master,
                        referer = referer,
                        hostsId = hostsId,
                        activePort = activePort,
                        activeToken = activeToken
                    )
                }
                trimmed.contains("URI=\"") ->
                    rewriteTagLine(trimmed, parent, key, segmentBytes, referer, hostsId, activePort, activeToken)
                else -> line
            }
        }
    }

    private fun rewriteTagLine(
        line: String,
        parent: HttpUrl,
        key: String?,
        segmentBytes: Int,
        referer: String?,
        hostsId: String?,
        activePort: Int,
        activeToken: String
    ): String {
        val isKeyLine = line.startsWith("#EXT-X-KEY") || line.startsWith("#EXT-X-SESSION-KEY")
        return URI_REGEX.replace(line) { match ->
            val rawUri = match.groupValues[1]
            if (rawUri.isEmpty() || (isKeyLine && isPassthroughKeyUri(rawUri))) {
                match.value
            } else {
                val resolved = parent.resolve(rawUri)?.toString()
                    ?: throw IOException("Invalid manifest tag URL")
                val replacement = when {
                    isKeyLine ->
                        proxyUrl(resolved, null, 0, playlist = false, plain = true, referer = referer, hostsId = hostsId, activePort = activePort, activeToken = activeToken)
                    line.startsWith("#EXT-X-MEDIA") ->
                        if (line.contains("TYPE=SUBTITLES")) {
                            proxyUrl(resolved, key = null, segmentBytes = 0, playlist = true, referer = referer, hostsId = hostsId, activePort = activePort, activeToken = activeToken)
                        } else {
                            proxyUrl(resolved, key, segmentBytes, playlist = true, referer = referer, hostsId = hostsId, activePort = activePort, activeToken = activeToken)
                        }
                    line.startsWith("#EXT-X-I-FRAME-STREAM-INF") ->
                        proxyUrl(resolved, key, segmentBytes, playlist = true, referer = referer, hostsId = hostsId, activePort = activePort, activeToken = activeToken)
                    else -> proxyUrl(resolved, key, segmentBytes, playlist = false, referer = referer, hostsId = hostsId, activePort = activePort, activeToken = activeToken)
                }
                "URI=\"$replacement\""
            }
        }
    }

    private fun proxyUrl(
        url: String,
        key: String?,
        segmentBytes: Int,
        playlist: Boolean = false,
        plain: Boolean = false,
        referer: String? = null,
        hostsId: String? = null,
        activePort: Int,
        activeToken: String
    ): String {
        val query = StringBuilder("url=").append(JvmUrlUtils.encodeComponent(url))
        if (!plain && !key.isNullOrBlank()) {
            query.append("&key=").append(JvmUrlUtils.encodeComponent(key))
                .append("&sb=").append(segmentBytes)
        }
        if (playlist) query.append("&m3u8=1")
        if (plain) query.append("&plain=1")
        if (referer != null) query.append("&ref=").append(JvmUrlUtils.encodeComponent(referer))
        if (!hostsId.isNullOrBlank()) query.append("&fh=").append(hostsId)
        query.append("&st=").append(activeToken)
        val path = when {
            playlist -> "/proxy/playlist.m3u8?"
            plain -> "/proxy/passthrough?"
            else -> "/proxy/segment.ts?"
        }
        return "http://127.0.0.1:" + activePort + path + query
    }

    private fun serveSegment(
        out: OutputStream,
        url: String,
        key: String?,
        segmentBytes: Int,
        rangeStart: Long,
        rangeEnd: Long?,
        sendRange: Boolean,
        referer: String?,
        hostsId: String?,
        headOnly: Boolean,
        onHeadersSent: () -> Unit
    ) {
        val connection = upstreamWithFallback(
            url = url,
            fallbackHosts = fallbackHostsForId(hostsId),
            rangeStart = rangeStart,
            rangeEnd = rangeEnd,
            sendRange = sendRange,
            referer = referer,
            method = if (headOnly) "HEAD" else "GET"
        ).also(::trackResource)
        var headersWritten = false
        try {
            val status = connection.responseCode
            if (status !in 200..299) {
                logger.warn(TAG, "Segment upstream HTTP $status: $url")
                onHeadersSent()
                headersWritten = true
                return response(out, status, "Upstream Error", "text/plain", ByteArray(0), headOnly = headOnly)
            }
            if (headOnly) {
                val length = connection.getHeaderFieldLong("Content-Length", -1)
                val headers = buildStreamHeaders(
                    partial = status == 206,
                    contentType = connection.getHeaderField("Content-Type") ?: "video/mp2t",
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
                return response(out, 502, "Bad Gateway", "text/plain", ByteArray(0), headOnly = false)
            }
            val stream = BufferedInputStream(input)
            val actualStart = if (status == 206) rangeStart else 0L
            val keyBytes = key?.takeIf { it.isNotBlank() }?.let { GotakuCrypto.decodeUrlSafe(it) }
            val sessionKey = if (!key.isNullOrBlank()) {
                val host = url.toHttpUrlOrNull()?.host.orEmpty()
                "$key|$host"
            } else null
            var cipher: Cipher? = null
            if (keyBytes != null && segmentBytes > 0 && actualStart < segmentBytes) {
                if (actualStart == 0L) {
                    stream.mark(512)
                    val probe = ByteArray(384)
                    var count = 0
                    while (count < probe.size) {
                        val read = stream.read(probe, count, probe.size - count)
                        if (read <= 0) break
                        count += read
                    }
                    stream.reset()
                    val sample = probe.copyOf(count)
                    if (!looksLikeMedia(sample) && !looksLikePlainAudio(sample)) {
                        val cachedFullPath = sessionKey?.let {
                            synchronized(fullPathBySession) { fullPathBySession[it] }
                        }
                        if (cachedFullPath != null) {
                            cipher = segmentCipher(keyBytes, url, cachedFullPath, actualStart)
                        } else if (sample.size >= 189) {
                            val detectedFullPath = listOf(false, true).firstOrNull {
                                looksLikeMedia(decryptPreview(sample, url, keyBytes, it, segmentBytes))
                            }
                            if (detectedFullPath != null) {
                                if (sessionKey != null) {
                                    synchronized(fullPathBySession) { fullPathBySession[sessionKey] = detectedFullPath }
                                    logger.info(TAG, "Counter interpretation: ${if (detectedFullPath) "full URL" else "path only"}")
                                }
                                cipher = segmentCipher(keyBytes, url, detectedFullPath, actualStart)
                            }
                        }
                    }
                } else {
                    val cachedFullPath = sessionKey?.let {
                        synchronized(fullPathBySession) { fullPathBySession[it] }
                    }
                    if (cachedFullPath != null) {
                        cipher = segmentCipher(keyBytes, url, cachedFullPath, actualStart)
                    }
                }
            }
            val length = connection.getHeaderFieldLong("Content-Length", -1)
            val headers = buildStreamHeaders(
                partial = status == 206,
                contentType = connection.getHeaderField("Content-Type") ?: "video/mp2t",
                contentLength = length,
                contentRange = connection.getHeaderField("Content-Range"),
                acceptRanges = true
            )
            onHeadersSent()
            headersWritten = true
            out.write(headers.toByteArray(StandardCharsets.UTF_8))

            // Do not let mid-body exceptions emit an HTTP error status into the media stream.
            runCatching {
                val buffer = ByteArray(8192)
                val zeroBuf = if (cipher != null) ByteArray(8192) else null
                val maskBuf = if (cipher != null) ByteArray(cipher.getOutputSize(8192).coerceAtLeast(8192)) else null
                var currentPos = actualStart
                while (true) {
                    val count = stream.read(buffer)
                    if (count < 0) break
                    if (cipher != null && zeroBuf != null && maskBuf != null && currentPos < segmentBytes) {
                        val n = minOf(count.toLong(), segmentBytes - currentPos).toInt()
                        val written = cipher.update(zeroBuf, 0, n, maskBuf, 0)
                        val limit = minOf(n, written)
                        for (i in 0 until limit) {
                            buffer[i] = (buffer[i].toInt() xor maskBuf[i].toInt()).toByte()
                        }
                    }
                    currentPos += count
                    out.write(buffer, 0, count)
                }
                out.flush()
            }.onFailure {
                if (!headersWritten) throw it
                logger.warn(TAG, "Segment stream interrupted", it)
            }
        } finally {
            untrackResource(connection)
            connection.close()
        }
    }

    private fun servePassthrough(
        out: OutputStream,
        url: String,
        rangeStart: Long,
        rangeEnd: Long?,
        sendRange: Boolean,
        referer: String?,
        hostsId: String?,
        headOnly: Boolean,
        onHeadersSent: () -> Unit
    ) {
        val connection = upstreamWithFallback(
            url = url,
            fallbackHosts = fallbackHostsForId(hostsId),
            rangeStart = rangeStart,
            rangeEnd = rangeEnd,
            sendRange = sendRange,
            referer = referer,
            method = if (headOnly) "HEAD" else "GET"
        ).also(::trackResource)
        try {
            val status = connection.responseCode
            if (status !in 200..299) {
                logger.warn(TAG, "Passthrough upstream HTTP $status: $url")
                onHeadersSent()
                return response(out, status, "Upstream Error", "text/plain", ByteArray(0), headOnly = headOnly)
            }
            val length = connection.getHeaderFieldLong("Content-Length", -1)
            val headers = buildStreamHeaders(
                partial = status == 206,
                contentType = connection.getHeaderField("Content-Type") ?: "application/octet-stream",
                contentLength = length,
                contentRange = connection.getHeaderField("Content-Range"),
                acceptRanges = true
            )
            if (headOnly) {
                onHeadersSent()
                out.write(headers.toByteArray(StandardCharsets.UTF_8))
                out.flush()
                return
            }
            val input = connection.inputStream ?: run {
                onHeadersSent()
                return response(out, 502, "Bad Gateway", "text/plain", ByteArray(0), headOnly = false)
            }
            onHeadersSent()
            out.write(headers.toByteArray(StandardCharsets.UTF_8))
            runCatching {
                input.use { it.copyTo(out) }
                out.flush()
            }.onFailure { logger.warn(TAG, "Passthrough stream interrupted", it) }
        } finally {
            untrackResource(connection)
            connection.close()
        }
    }

    private fun serveSubtitle(
        out: OutputStream,
        url: String,
        referer: String?,
        nonce: ByteArray?,
        key: String?,
        segmentBytes: Int,
        hostsId: String?,
        proxyFormat: String?,
        headOnly: Boolean,
        onHeadersSent: () -> Unit
    ) {
        val accept = if (nonce != null) "text/plain, */*" else "*/*"
        val connection = upstreamWithFallback(
            url = url,
            fallbackHosts = fallbackHostsForId(hostsId),
            referer = referer,
            method = if (headOnly) "HEAD" else "GET",
            accept = accept
        ).also(::trackResource)
        try {
            val status = connection.responseCode
            if (status !in 200..299) {
                onHeadersSent()
                return response(out, status, "Upstream Error", "text/plain", ByteArray(0), headOnly = headOnly)
            }
            val path = url.substringBefore('?').substringBefore('#')
            val detectedType = subtitleMimeForExtension(path.substringAfterLast('.', "").lowercase(Locale.ROOT))
            val fallbackHintType = subtitleMimeForExtension(proxyFormat)
            val mayTransformBody = nonce != null || !key.isNullOrBlank() || proxyFormat == "vtt"
            if (headOnly) {
                val contentType = sanitizeHeaderValue(
                    detectedType ?: fallbackHintType ?: if (nonce != null) "text/vtt" else (connection.getHeaderField("Content-Type") ?: "text/plain")
                )
                val length = if (mayTransformBody) {
                    -1L
                } else {
                    connection.getHeaderFieldLong("Content-Length", -1)
                }
                val headers = buildStreamHeaders(
                    partial = false,
                    contentType = contentType,
                    contentLength = length,
                    contentRange = null,
                    acceptRanges = false
                )
                onHeadersSent()
                out.write(headers.toByteArray(StandardCharsets.UTF_8))
                out.flush()
                return
            }
            val input = connection.inputStream ?: run {
                onHeadersSent()
                return response(out, 502, "Bad Gateway", "text/plain", ByteArray(0), headOnly = false)
            }
            val rawBytes = try {
                input.use { stream -> readStreamBounded(stream, MAX_SUBTITLE_BYTES) }
            } catch (_: Exception) {
                onHeadersSent()
                return response(
                    out,
                    500,
                    "Internal Server Error",
                    "text/plain",
                    "Subtitle too large / read error".toByteArray(StandardCharsets.UTF_8),
                    headOnly = false
                )
            }
            val decryptedText = if (nonce != null) {
                val bodyText = String(rawBytes, StandardCharsets.UTF_8).trim()
                GotakuCrypto.decryptCaption(bodyText, nonce)
            } else {
                GotakuCrypto.decryptCaption(
                    bodyBytes = rawBytes,
                    keySeed = key,
                    segmentBytes = segmentBytes,
                    url = url
                )
            }
            val candidateText = decryptedText ?: String(rawBytes, StandardCharsets.UTF_8)
            val preview = candidateText.removePrefix("\uFEFF").trimStart()
            val isAssText = looksLikeAss(preview)
            val normalizedVttText = if ((detectedType == null || detectedType == "text/vtt") && proxyFormat == "vtt") {
                when {
                    isAssText -> convertAssToWebVtt(candidateText)
                    !preview.startsWith("WEBVTT", ignoreCase = true) &&
                        preview.replace("\r\n", "\n").replace('\r', '\n')
                            .lineSequence().take(32).any { SRT_TIMING_LINE_REGEX.matches(it) } ->
                        convertSrtToWebVtt(candidateText)
                    else -> null
                }
            } else {
                null
            }
            val outputBytes = (normalizedVttText ?: decryptedText)?.toByteArray(StandardCharsets.UTF_8) ?: rawBytes
            val contentType = sanitizeHeaderValue(
                when {
                    normalizedVttText != null || preview.startsWith("WEBVTT", ignoreCase = true) -> "text/vtt"
                    isAssText -> "text/x-ass"
                    detectedType != null -> detectedType
                    fallbackHintType != null -> fallbackHintType
                    else -> connection.getHeaderField("Content-Type") ?: "text/plain"
                }
            )
            onHeadersSent()
            response(out, 200, "OK", contentType, outputBytes, headOnly = false)
        } finally {
            untrackResource(connection)
            connection.close()
        }
    }

    private fun subtitleMimeForExtension(ext: String?): String? = when (ext) {
        "ass", "ssa" -> "text/x-ass"
        "srt" -> "application/x-subrip"
        "vtt" -> "text/vtt"
        else -> null
    }

    private fun looksLikeAss(preview: String): Boolean {
        for (rawLine in preview.lineSequence().take(16)) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith(";")) continue
            return line.equals("[Script Info]", ignoreCase = true) || line.equals("[Events]", ignoreCase = true)
        }
        return false
    }

    private fun convertSrtToWebVtt(rawText: String): String {
        val normalized = rawText.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        val converted = normalized.lineSequence().joinToString("\n") { line ->
            val match = SRT_TIMING_LINE_REGEX.matchEntire(line)
            if (match != null) {
                val h1 = match.groupValues[1].padStart(2, '0')
                val m1 = match.groupValues[2]
                val f1 = match.groupValues[3]
                val h2 = match.groupValues[4].padStart(2, '0')
                val m2 = match.groupValues[5]
                val f2 = match.groupValues[6]
                "$h1:$m1.$f1 --> $h2:$m2.$f2"
            } else {
                line.replace("-->", "--\u200B>")
            }
        }
        return "WEBVTT\n\n$converted"
    }

    private fun convertAssToWebVtt(rawText: String): String {
        val normalized = rawText.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        var inEvents = false
        var startIdx = 1
        var endIdx = 2
        var textIdx = 9
        var columnCount = 10
        val out = StringBuilder("WEBVTT\n\n")
        for (rawLine in normalized.lineSequence()) {
            val line = rawLine.trim()
            if (line.startsWith("[")) {
                inEvents = line.equals("[Events]", ignoreCase = true)
                continue
            }
            if (!inEvents) continue
            if (line.startsWith("Format:", ignoreCase = true)) {
                val cols = line.substringAfter(':').split(',').map { it.trim().lowercase(Locale.ROOT) }
                if (cols.isNotEmpty()) {
                    columnCount = cols.size
                    cols.indexOf("start").takeIf { it >= 0 }?.let { startIdx = it }
                    cols.indexOf("end").takeIf { it >= 0 }?.let { endIdx = it }
                    cols.indexOf("text").takeIf { it >= 0 }?.let { textIdx = it }
                }
                continue
            }
            if (!line.startsWith("Dialogue:", ignoreCase = true)) continue
            val fields = line.substringAfter(':').trimStart().split(',', limit = columnCount)
            if (fields.size <= maxOf(startIdx, endIdx, textIdx)) continue
            val start = formatAssTimestamp(fields[startIdx].trim()) ?: continue
            val end = formatAssTimestamp(fields[endIdx].trim()) ?: continue
            val withoutDrawings = ASS_DRAWING_BLOCK_REGEX.replace(fields[textIdx], "")
            val cueText = ASS_OVERRIDE_REGEX.replace(withoutDrawings, "")
                .replace("\\N", "\n")
                .replace("\\n", "\n")
                .replace("\\h", " ")
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace("-->", "--\u200B>")
                .replace(MULTI_NEWLINE_REGEX, "\n")
                .trim()
            if (cueText.isEmpty()) continue
            out.append(start).append(" --> ").append(end).append('\n').append(cueText).append("\n\n")
        }
        return out.toString()
    }

    private fun formatAssTimestamp(raw: String): String? {
        val match = ASS_TIME_REGEX.matchEntire(raw) ?: return null
        val hours = match.groupValues[1].toIntOrNull() ?: return null
        val minutes = match.groupValues[2]
        val seconds = match.groupValues[3]
        val millis = match.groupValues[4].padEnd(3, '0').take(3).toIntOrNull() ?: 0
        return String.format(Locale.ROOT, "%02d:%s:%s.%03d", hours, minutes, seconds, millis)
    }

    private fun upstreamWithFallback(
        url: String,
        fallbackHosts: List<String>,
        rangeStart: Long = 0,
        rangeEnd: Long? = null,
        sendRange: Boolean = rangeStart > 0L,
        referer: String? = null,
        method: String = "GET",
        accept: String = "*/*"
    ): NetworkResponse {
        val parsed = url.toHttpUrlOrNull()
        if (fallbackHosts.isEmpty() || parsed == null) {
            return upstream(url, rangeStart, rangeEnd, sendRange, referer, method, accept)
        }
        val candidates = buildList {
            add(url)
            for (host in fallbackHosts) {
                if (!host.equals(parsed.host, ignoreCase = true)) {
                    val candidate = parsed.newBuilder().host(host).build().toString()
                    if (isAllowedUpstreamUrl(candidate, networkStack)) add(candidate)
                }
            }
        }.distinct()
        var lastResponse: NetworkResponse? = null
        fun dropSaved() {
            lastResponse?.close()
            lastResponse = null
        }
        for ((index, targetUrl) in candidates.withIndex()) {
            try {
                val res = upstream(targetUrl, rangeStart, rangeEnd, sendRange, referer, method, accept)
                if (res.responseCode in 200..299 || index == candidates.lastIndex) {
                    dropSaved()
                    return res
                }
                dropSaved()
                lastResponse = res
            } catch (error: Exception) {
                if (index == candidates.lastIndex) {
                    dropSaved()
                    throw error
                }
            }
        }
        return lastResponse ?: upstream(url, rangeStart, rangeEnd, sendRange, referer, method, accept)
    }

    private fun upstream(
        url: String,
        rangeStart: Long = 0,
        rangeEnd: Long? = null,
        sendRange: Boolean = rangeStart > 0L,
        referer: String? = null,
        method: String = "GET",
        accept: String = "*/*"
    ): NetworkResponse {
        val headers = buildMap {
            put("Accept", accept)
            if (!referer.isNullOrBlank()) {
                val origin = runCatching {
                    val parsed = URL(referer)
                    "${parsed.protocol}://${parsed.authority}"
                }.getOrElse { referer.trimEnd('/') }
                val sameOrigin = runCatching {
                    val targetUrl = URL(url)
                    val refUrl = URL(referer)
                    targetUrl.protocol.equals(refUrl.protocol, ignoreCase = true) &&
                        targetUrl.host.equals(refUrl.host, ignoreCase = true) &&
                        (targetUrl.port.takeIf { it != -1 } ?: targetUrl.defaultPort) ==
                        (refUrl.port.takeIf { it != -1 } ?: refUrl.defaultPort)
                }.getOrDefault(false)
                put("Referer", referer)
                put("Origin", origin)
                put("Sec-Fetch-Dest", "empty")
                put("Sec-Fetch-Mode", "cors")
                put("Sec-Fetch-Site", if (sameOrigin) "same-origin" else "cross-site")
            } else {
                put("Referer", "https://gotaku.to/")
            }
            put("User-Agent", USER_AGENT)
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

    private fun redactProxyTarget(target: String): String =
        TOKEN_LOG_REGEX.replace(target, "$1$2=redacted")

    private fun segmentCipher(key: ByteArray, url: String, fullPath: Boolean, rangeStart: Long): Cipher? =
        runCatching {
            val rawPath = url.substringBefore('?').substringAfter("://").substringAfter('/', "")
            val pieces = rawPath.split('/').filter(String::isNotEmpty)
            val selected = pieces.drop(if (fullPath) 0 else 2).joinToString("/")
            val urlId = selected.substringBeforeLast('.', selected)
            val hash = MessageDigest.getInstance("SHA-256").digest(urlId.toByteArray(StandardCharsets.UTF_8))
            val iv = ByteArray(16)
            hash.copyInto(iv, endIndex = 8)
            val blockOffset = rangeStart ushr 4
            if (blockOffset > 0L) {
                for (i in 0 until 8) {
                    iv[15 - i] = ((blockOffset ushr (i * 8)) and 0xFFL).toByte()
                }
            }
            Cipher.getInstance("AES/CTR/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
                val intraBlock = (rangeStart and 0xFL).toInt()
                if (intraBlock > 0) {
                    update(ByteArray(intraBlock))
                }
            }
        }.getOrNull()

    private fun decryptPreview(data: ByteArray, url: String, key: ByteArray, fullPath: Boolean, segmentBytes: Int): ByteArray {
        val cipher = segmentCipher(key, url, fullPath, 0) ?: return data
        val size = minOf(data.size, segmentBytes)
        val mask = cipher.update(ByteArray(size)) ?: return data
        return data.copyOf().also { out ->
            repeat(size) { i -> out[i] = (out[i].toInt() xor mask[i].toInt()).toByte() }
        }
    }

    private fun looksLikePlainAudio(data: ByteArray): Boolean =
        data.size >= 3 && data[0] == 'I'.code.toByte() && data[1] == 'D'.code.toByte() && data[2] == '3'.code.toByte()

    private fun looksLikeMedia(data: ByteArray): Boolean {
        if (data.size >= 188 && (data[0].toInt() and 0xFF) == 0x47) {
            for (i in 188 until data.size step 188) if ((data[i].toInt() and 0xFF) != 0x47) return false
            return true
        }
        return data.size >= 8 && String(data, 4, 4, StandardCharsets.ISO_8859_1) in setOf("ftyp", "styp", "moof")
    }

    private fun sanitizeHeaderValue(value: String): String =
        value.replace("\r", "").replace("\n", "").trim()

    private fun buildStreamHeaders(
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

    private fun badRequest(out: OutputStream, headOnly: Boolean = false) =
        response(out, 400, "Bad Request", "text/plain", ByteArray(0), headOnly = headOnly)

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
        const val TAG = "LocalStreamProxy"
        const val MAX_WORKER_THREADS = 10
        const val SOCKET_SO_TIMEOUT_MS = 15_000
        const val MAX_PLAYLIST_BYTES = 4 * 1024 * 1024
        const val MAX_SUBTITLE_BYTES = 4 * 1024 * 1024
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/136.0.0.0 Mobile Safari/537.36"
        val URI_REGEX = Regex("URI=\"([^\"]+)\"")
        val TOKEN_LOG_REGEX = Regex("([?&])(st|cn)=[^&\\s]*")
        val SUBTITLE_EXTENSIONS = setOf("ass", "ssa", "srt", "vtt")
        val SRT_TIMING_LINE_REGEX = Regex(
            """^\s*(\d{1,2}):(\d{2}:\d{2}),(\d{3})\s*-->\s*(\d{1,2}):(\d{2}:\d{2}),(\d{3})(?:\s+.*)?$"""
        )
        val ASS_DRAWING_BLOCK_REGEX = Regex("""\{[^}]*\\p[1-9]\d*[^}]*\}.*?(?=\{[^}]*\\p0[^}]*\}|$)""")
        val ASS_OVERRIDE_REGEX = Regex("""\{[^}]*\}""")
        val ASS_TIME_REGEX = Regex("""(\d+):(\d{2}):(\d{2})[.:](\d{1,3})""")
        val MULTI_NEWLINE_REGEX = Regex("""\n[ \t]*\n+""")
    }
}

private const val MAX_PROXY_REDIRECTS = 5
private val PROXY_REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

internal fun isPassthroughKeyUri(uri: String): Boolean =
    uri.startsWith("data:", ignoreCase = true) || uri.startsWith("skd:", ignoreCase = true)

private val IPV4_LITERAL_REGEX = Regex("\\d{1,3}(?:\\.\\d{1,3}){3}")

private fun isIpLiteral(host: String): Boolean =
    host.contains(':') || IPV4_LITERAL_REGEX.matches(host)

internal fun isAllowedUpstreamUrl(url: String, networkStack: JvmNetworkStack? = null): Boolean {
    return allowedUpstreamAddresses(url, networkStack) != null
}

private fun allowedUpstreamAddresses(
    url: String,
    networkStack: JvmNetworkStack? = null
): Pair<String, List<InetAddress>>? {
    val parsed = url.toHttpUrlOrNull() ?: return null
    if (parsed.scheme != "http" && parsed.scheme != "https") return null
    val host = parsed.host.removePrefix("[").removeSuffix("]").lowercase(Locale.ROOT)
    if (host.isEmpty() || host == "localhost" || host.endsWith(".localhost")) return null
    val addresses = runCatching {
        if (isIpLiteral(host) || networkStack == null) {
            InetAddress.getAllByName(host).toList()
        } else {
            networkStack.resolveAddresses(host)
        }
    }.getOrNull() ?: return null
    if (addresses.isEmpty() || addresses.any(::isBlockedProxyAddress)) return null
    return host to addresses
}

private fun isBlockedProxyAddress(address: InetAddress): Boolean {
    if (address.isAnyLocalAddress ||
        address.isLoopbackAddress ||
        address.isLinkLocalAddress ||
        address.isSiteLocalAddress ||
        address.isMulticastAddress
    ) {
        return true
    }
    val bytes = address.address
    return when (bytes.size) {
        4 -> isBlockedIpv4Bytes(bytes, 0)
        16 -> {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            if ((b0 and 0xFE) == 0xFC) return true
            if (b0 == 0xFE && (b1 and 0xC0) == 0x80) return true
            if (b0 == 0xFF) return true
            val prefixZero10 = (0 until 10).all { bytes[it] == 0.toByte() }
            if (prefixZero10 && bytes[10] == 0xFF.toByte() && bytes[11] == 0xFF.toByte()) {
                return isBlockedIpv4Bytes(bytes, 12)
            }
            if (prefixZero10 && bytes[10] == 0.toByte() && bytes[11] == 0.toByte()) {
                return isBlockedIpv4Bytes(bytes, 12)
            }
            false
        }
        else -> true
    }
}

private fun isBlockedIpv4Bytes(bytes: ByteArray, offset: Int): Boolean {
    val b0 = bytes[offset].toInt() and 0xFF
    val b1 = bytes[offset + 1].toInt() and 0xFF
    return when {
        b0 == 0 -> true
        b0 == 10 -> true
        b0 == 100 && (b1 and 0xC0) == 64 -> true
        b0 == 127 -> true
        b0 == 169 && b1 == 254 -> true
        b0 == 172 && b1 in 16..31 -> true
        b0 == 192 && b1 == 168 -> true
        b0 >= 224 -> true
        else -> false
    }
}

internal fun executeValidatedUpstream(
    networkStack: JvmNetworkStack,
    url: String,
    method: String = "GET",
    headers: Map<String, String> = emptyMap(),
    connectTimeoutMs: Int = 15_000,
    readTimeoutMs: Int = 30_000,
    bypassDiskCache: Boolean = true
): NetworkResponse {
    var currentUrl = url
    var hops = 0
    while (true) {
        val resolved = allowedUpstreamAddresses(currentUrl, networkStack)
            ?: throw IOException("Blocked upstream URL")
        val response = networkStack.execute(
            url = currentUrl,
            method = method,
            headers = headers,
            connectTimeoutMs = connectTimeoutMs,
            readTimeoutMs = readTimeoutMs,
            bypassDiskCache = bypassDiskCache,
            followRedirects = false,
            pinnedHost = resolved.first,
            pinnedAddresses = resolved.second
        )
        if (response.responseCode !in PROXY_REDIRECT_CODES) {
            return response
        }
        val location = try {
            response.getHeaderField("Location")?.takeIf { it.isNotBlank() }
        } catch (t: Throwable) {
            runCatching { response.close() }
            throw t
        } ?: return response
        response.close()
        if (hops >= MAX_PROXY_REDIRECTS) {
            throw IOException("Too many redirects")
        }
        currentUrl = currentUrl.toHttpUrlOrNull()?.resolve(location)?.toString()
            ?: throw IOException("Invalid redirect URL")
        hops++
    }
}

internal fun readStreamBounded(input: InputStream, maxBytes: Int): ByteArray {
    val bufferOut = ByteArrayOutputStream()
    val buf = ByteArray(8192)
    var total = 0
    while (true) {
        val n = input.read(buf)
        if (n == -1) break
        total += n
        if (total > maxBytes) error("Response exceeded $maxBytes bytes")
        bufferOut.write(buf, 0, n)
    }
    return bufferOut.toByteArray()
}
