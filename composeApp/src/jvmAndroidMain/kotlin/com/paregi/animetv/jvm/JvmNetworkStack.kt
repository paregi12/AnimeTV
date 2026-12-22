package com.paregi.animetv.jvm

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Cache
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.dnsoverhttps.DnsOverHttps
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** Optional pluggable HTTP engine (e.g., Cronet on Android) used when httpClient == 2. */
interface JvmExternalHttpClient {
    val cacheDirName: String? get() = null

    fun open(cacheDir: File?, cacheSizeBytes: Long): Session

    interface Session : Closeable {
        fun openConnection(url: URL): HttpURLConnection
    }
}

/** Shared JVM HTTP client, DNS-over-HTTPS, disk cache, and pinned-DNS execution stack. */
class JvmNetworkStack(
    internal val cacheDir: File,
    private val enableDiskCache: Boolean = true,
    private val externalClient: JvmExternalHttpClient? = null
) : Closeable {
    internal val cacheGeneration = AtomicLong(0L)
    private val clients = ConcurrentHashMap<NetworkConfig, NetworkClients>()
    private val drainingClients = mutableListOf<NetworkClients>()
    private val ephemeralUncached = mutableMapOf<NetworkConfig, NetworkClients>()
    private var maintenanceDepth = 0
    private val closedStack = AtomicBoolean(false)
    private val configureMutex = Mutex()

    @Volatile
    private var activeConfig = NetworkConfig()

    suspend fun configure(httpClient: Int, useDnsOverHttps: Boolean, cacheSizeMb: Int) {
        if (closedStack.get()) return
        val config = NetworkConfig(
            httpClient = httpClient.coerceIn(0, 2),
            useDnsOverHttps = useDnsOverHttps,
            cacheSizeMb = cacheSizeMb.coerceIn(5, 150)
        )
        if (config == activeConfig && clients.containsKey(config)) return
        configureMutex.withLock {
            if (closedStack.get()) return@withLock
            if (config == activeConfig && clients.containsKey(config)) return@withLock
            withContext(Dispatchers.IO) {
                val desiredDir = cacheDirName(config)
                val waitList = synchronized(clients) {
                    if (closedStack.get()) return@synchronized emptyList()
                    pruneDrainingLocked()
                    val evicted = clients.keys.filter { it != config }.mapNotNull { clients.remove(it) }
                    activeConfig = config
                    evicted.forEach { runCatching { it.close() } }
                    drainingClients.addAll(evicted.filter { it.cacheDirName != null && !it.isClosed })
                    ephemeralUncached.values.forEach { runCatching { it.close() } }
                    ephemeralUncached.clear()
                    val blocked = maintenanceDepth > 0 ||
                        (desiredDir != null && drainingClients.any { !it.isClosed && it.cacheDirName == desiredDir })
                    if (!blocked) {
                        clients.getOrPut(config) { createClients(config, allowDiskCache = true) }
                        emptyList()
                    } else if (desiredDir != null) {
                        drainingClients.filter { !it.isClosed && it.cacheDirName == desiredDir }
                    } else {
                        emptyList()
                    }
                }
                if (waitList.isNotEmpty()) {
                    withTimeoutOrNull(CONFIGURE_DRAIN_TIMEOUT_MS) {
                        waitList.forEach { it.awaitClosed() }
                    }
                    synchronized(clients) {
                        pruneDrainingLocked()
                        val stillBlocked = maintenanceDepth > 0 ||
                            (desiredDir != null && drainingClients.any { !it.isClosed && it.cacheDirName == desiredDir })
                        if (!closedStack.get() && !stillBlocked && config == activeConfig && !clients.containsKey(config)) {
                            ephemeralUncached.remove(config)?.let { runCatching { it.close() } }
                            clients[config] = createClients(config, allowDiskCache = true)
                        }
                    }
                }
                if (enableDiskCache) {
                    pruneStaleCacheDirs(config)
                }
            }
        }
    }

    suspend fun clearCache() {
        configureMutex.withLock {
            withContext(Dispatchers.IO) {
                val retiredClients = synchronized(clients) {
                    maintenanceDepth++
                    pruneDrainingLocked()
                    val retired = (clients.values + drainingClients).toSet()
                    clients.clear()
                    drainingClients.clear()
                    drainingClients.addAll(retired.filter { it.cacheDirName != null && !it.isClosed })
                    ephemeralUncached.values.forEach { runCatching { it.close() } }
                    ephemeralUncached.clear()
                    retired.forEach { runCatching { it.close() } }
                    retired
                }
                try {
                    val drained = withTimeoutOrNull(CLEAR_DRAIN_TIMEOUT_MS) {
                        retiredClients.forEach { it.awaitClosed() }
                        true
                    } == true
                    check(drained) { "Close active streams before clearing the HTTP cache" }
                    val undeleted = httpCacheDirs()
                        .filter { it.exists() && !it.deleteRecursively() && it.exists() }
                    check(undeleted.isEmpty()) { "Could not remove the HTTP cache" }
                    cacheGeneration.incrementAndGet()
                } finally {
                    withContext(NonCancellable) {
                        synchronized(clients) {
                            maintenanceDepth = (maintenanceDepth - 1).coerceAtLeast(0)
                            pruneDrainingLocked()
                            val cfg = activeConfig
                            val targetDir = cacheDirName(cfg)
                            val dirBlocked = targetDir != null &&
                                drainingClients.any { !it.isClosed && it.cacheDirName == targetDir }
                            if (!closedStack.get() && maintenanceDepth == 0 && !dirBlocked && !clients.containsKey(cfg)) {
                                ephemeralUncached.remove(cfg)?.let { runCatching { it.close() } }
                                clients[cfg] = createClients(cfg, allowDiskCache = true)
                            }
                        }
                    }
                }
            }
        }
    }

    fun resolveAddresses(host: String): List<InetAddress> {
        var network: NetworkClients
        while (true) {
            val initialConfig = activeConfig
            network = clients[initialConfig] ?: synchronized(clients) {
                acquireClientLocked(activeConfig)
            }
            if (network.tryAcquire()) break
        }
        return try {
            network.okHttp.dns.lookup(host)
        } finally {
            network.release()
        }
    }

    fun execute(
        url: String,
        method: String = "GET",
        headers: Map<String, String> = emptyMap(),
        body: ByteArray? = null,
        connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = DEFAULT_READ_TIMEOUT_MS,
        bypassDiskCache: Boolean = false,
        followRedirects: Boolean = true,
        pinnedHost: String? = null,
        pinnedAddresses: List<InetAddress>? = null,
        callTimeoutMs: Long? = null
    ): NetworkResponse {
        require((pinnedHost == null) == (pinnedAddresses == null)) {
            "Pinned host and addresses must be supplied together"
        }
        require(pinnedAddresses == null || pinnedAddresses.isNotEmpty()) {
            "Pinned address list must not be empty"
        }
        var resolvedConfig: NetworkConfig
        var network: NetworkClients
        while (true) {
            val initialConfig = activeConfig
            resolvedConfig = initialConfig
            network = clients[initialConfig] ?: synchronized(clients) {
                resolvedConfig = activeConfig
                acquireClientLocked(resolvedConfig)
            }
            if (network.tryAcquire()) break
        }
        return try {
            when {
                resolvedConfig.httpClient == 2 && pinnedAddresses == null && externalClient != null ->
                    executeWithUrlConnection(
                        network = network,
                        url = url,
                        method = method,
                        headers = headers,
                        body = body,
                        connectTimeoutMs = connectTimeoutMs,
                        readTimeoutMs = readTimeoutMs,
                        bypassDiskCache = bypassDiskCache,
                        followRedirects = followRedirects,
                        callTimeoutMs = callTimeoutMs
                    )
                resolvedConfig.httpClient == 0 || pinnedAddresses != null ->
                    executeWithOkHttp(
                        network = network,
                        url = url,
                        method = method,
                        headers = headers,
                        body = body,
                        connectTimeoutMs = connectTimeoutMs,
                        readTimeoutMs = readTimeoutMs,
                        bypassDiskCache = bypassDiskCache,
                        followRedirects = followRedirects,
                        pinnedHost = pinnedHost,
                        pinnedAddresses = pinnedAddresses,
                        callTimeoutMs = callTimeoutMs
                    )
                else ->
                    executeWithUrlConnection(
                        network = network,
                        url = url,
                        method = method,
                        headers = headers,
                        body = body,
                        connectTimeoutMs = connectTimeoutMs,
                        readTimeoutMs = readTimeoutMs,
                        bypassDiskCache = bypassDiskCache,
                        followRedirects = followRedirects,
                        callTimeoutMs = callTimeoutMs
                    )
            }
        } catch (t: Throwable) {
            network.release()
            throw t
        }
    }

    override fun close() {
        closedStack.set(true)
        val current = synchronized(clients) {
            (clients.values + drainingClients + ephemeralUncached.values).toSet().also {
                clients.clear()
                drainingClients.clear()
                ephemeralUncached.clear()
            }
        }
        current.forEach { runCatching { it.close() } }
    }

    private fun cacheDirName(config: NetworkConfig): String? =
        okHttpCacheDirName(config) ?: externalCacheDirName(config)

    private fun pruneDrainingLocked() {
        drainingClients.removeAll { it.isClosed }
    }

    private fun acquireClientLocked(config: NetworkConfig): NetworkClients {
        clients[config]?.let { return it }
        pruneDrainingLocked()
        val targetDir = cacheDirName(config)
        val dirBlocked = targetDir != null && drainingClients.any { !it.isClosed && it.cacheDirName == targetDir }
        if (closedStack.get() || maintenanceDepth > 0 || dirBlocked) {
            return ephemeralUncached.getOrPut(config) { createClients(config, allowDiskCache = false) }
        }
        ephemeralUncached.remove(config)?.let { runCatching { it.close() } }
        return clients.getOrPut(config) { createClients(config, allowDiskCache = true) }
    }

    private fun okHttpCacheDirName(config: NetworkConfig): String? =
        if (enableDiskCache && config.httpClient == 0) "okhttpcache" else null

    private fun externalCacheDirName(config: NetworkConfig): String? {
        if (!enableDiskCache || config.httpClient != 2) return null
        val name = externalClient?.cacheDirName?.trim().orEmpty()
        if (name.isEmpty() || name == "." || name == ".." || '/' in name || '\\' in name) return null
        return name
    }

    private fun httpCacheDirs(): List<File> {
        val externalDir = externalClient?.cacheDirName?.trim()?.takeIf {
            it.isNotEmpty() && it != "." && it != ".." && '/' !in it && '\\' !in it
        }
        return cacheDir.listFiles()
            ?.filter {
                it.name == "okhttpcache" ||
                    it.name == "cronet" ||
                    (externalDir != null && it.name == externalDir) ||
                    it.name.startsWith("http-okhttp-") ||
                    it.name.startsWith("http-cronet-")
            }
            .orEmpty()
    }

    private fun pruneStaleCacheDirs(config: NetworkConfig) {
        runCatching {
            val activeDirs = buildSet {
                val liveDirs = synchronized(clients) {
                    pruneDrainingLocked()
                    buildList {
                        (clients.keys + activeConfig + config).forEach { cfg ->
                            okHttpCacheDirName(cfg)?.let(::add)
                            externalCacheDirName(cfg)?.let(::add)
                        }
                        drainingClients.forEach { it.cacheDirName?.let(::add) }
                    }
                }
                addAll(liveDirs)
            }
            httpCacheDirs()
                .filter { it.name !in activeDirs }
                .forEach { it.deleteRecursively() }
        }
    }

    private fun createClients(config: NetworkConfig, allowDiskCache: Boolean = true): NetworkClients {
        val cacheBytes = (config.cacheSizeMb.coerceIn(5, 150) * 20L / 100L).coerceAtLeast(1L) * 1024L * 1024L
        val resolvedOkHttpDir = if (allowDiskCache) okHttpCacheDirName(config) else null
        val okHttpCache = resolvedOkHttpDir?.let { dirName ->
            Cache(cacheDir.resolve(dirName), cacheBytes)
        }
        val bootstrapClient = OkHttpClient.Builder().apply {
            connectTimeout(DOH_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            readTimeout(DOH_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            writeTimeout(DOH_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            callTimeout(DOH_CALL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            if (okHttpCache != null) cache(okHttpCache)
        }.build()
        val dns = if (config.httpClient == 0 && config.useDnsOverHttps) {
            runCatching {
                DnsOverHttps.Builder()
                    .client(bootstrapClient)
                    .url("https://1.1.1.1/dns-query".toHttpUrl())
                    .bootstrapDnsHosts(InetAddress.getByName("1.1.1.1"))
                    .build()
            }.getOrNull()
        } else null
        val okHttp = bootstrapClient.newBuilder().apply {
            if (dns != null) dns(dns)
            connectTimeout(DEFAULT_CONNECT_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            readTimeout(DEFAULT_READ_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            writeTimeout(DEFAULT_WRITE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            callTimeout(
                defaultCallTimeoutMs(DEFAULT_CONNECT_TIMEOUT_MS, DEFAULT_READ_TIMEOUT_MS),
                TimeUnit.MILLISECONDS
            )
        }.build()

        val resolvedExternalDir = if (allowDiskCache) externalCacheDirName(config) else null
        val client = externalClient
        val externalSession = if (config.httpClient == 2 && client != null) {
            runCatching {
                val dir = resolvedExternalDir?.let { cacheDir.resolve(it).apply { mkdirs() } }
                client.open(dir, cacheBytes)
            }.getOrNull()
        } else null
        return NetworkClients(okHttp, okHttpCache, externalSession, resolvedOkHttpDir ?: resolvedExternalDir)
    }

    private fun executeWithOkHttp(
        network: NetworkClients,
        url: String,
        method: String,
        headers: Map<String, String>,
        body: ByteArray?,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        bypassDiskCache: Boolean,
        followRedirects: Boolean = true,
        pinnedHost: String? = null,
        pinnedAddresses: List<InetAddress>? = null,
        callTimeoutMs: Long? = null
    ): NetworkResponse {
        val request = Request.Builder().url(url).apply {
            headers.forEach { (name, value) -> header(name, value) }
            val contentType = headers.entries.firstOrNull { it.key.equals("Content-Type", true) }
                ?.value?.toMediaTypeOrNull()
            val requestBody = body?.toRequestBody(contentType)
                ?: if (method in BODY_METHODS) ByteArray(0).toRequestBody(contentType) else null
            method(method, requestBody)
        }.build()
        val baseClient = network.clientFor(connectTimeoutMs, readTimeoutMs, bypassDiskCache, followRedirects, callTimeoutMs)
        val client = if (pinnedHost != null && pinnedAddresses != null) {
            require(request.url.host.equals(pinnedHost, ignoreCase = true)) {
                "Pinned host must match request host"
            }
            val canonicalHost = pinnedHost.lowercase(Locale.ROOT)
            val pinned = pinnedAddresses.toList()
            baseClient.newBuilder()
                .cache(null)
                .dns(PinnedDns(canonicalHost, pinned, baseClient.dns))
                .build()
        } else {
            baseClient
        }
        val response = client.newCall(request).execute()
        return NetworkResponse(response, onClose = network::release)
    }

    private fun executeWithUrlConnection(
        network: NetworkClients,
        url: String,
        method: String,
        headers: Map<String, String>,
        body: ByteArray?,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        bypassDiskCache: Boolean,
        followRedirects: Boolean = true,
        callTimeoutMs: Long? = null
    ): NetworkResponse {
        val connection = if (network.externalSession != null) {
            runCatching { network.externalSession.openConnection(URL(url)) }
                .getOrElse { URL(url).openConnection() as HttpURLConnection }
        } else {
            URL(url).openConnection() as HttpURLConnection
        }
        try {
            val clampedCallMs = callTimeoutMs?.takeIf { it > 0L }?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt()
            connection.instanceFollowRedirects = followRedirects
            connection.useCaches = !bypassDiskCache
            connection.requestMethod = method
            connection.connectTimeout = if (clampedCallMs != null) minOf(connectTimeoutMs, clampedCallMs) else connectTimeoutMs
            connection.readTimeout = if (clampedCallMs != null) minOf(readTimeoutMs, clampedCallMs) else readTimeoutMs
            headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            if (body != null) {
                connection.doOutput = true
                connection.outputStream.use { it.write(body) }
            }
            val status = connection.responseCode
            return NetworkResponse(connection, status, onClose = network::release)
        } catch (t: Throwable) {
            runCatching { connection.disconnect() }
            throw t
        }
    }

    private data class NetworkConfig(
        val httpClient: Int = 0,
        val useDnsOverHttps: Boolean = true,
        val cacheSizeMb: Int = 100
    )

    private data class TimeoutClientKey(
        val connectTimeoutMs: Int,
        val readTimeoutMs: Int,
        val bypassDiskCache: Boolean,
        val followRedirects: Boolean = true,
        val callTimeoutMs: Long? = null
    )

    internal data class PinnedDns(
        val canonicalHost: String,
        val pinnedAddresses: List<InetAddress>,
        val fallback: Dns
    ) : Dns {
        override fun lookup(hostname: String): List<InetAddress> =
            if (hostname.equals(canonicalHost, ignoreCase = true)) pinnedAddresses
            else fallback.lookup(hostname)
    }

    private class NetworkClients(
        val okHttp: OkHttpClient,
        val okHttpCache: Cache?,
        val externalSession: JvmExternalHttpClient.Session?,
        val cacheDirName: String?
    ) : Closeable {
        private val uncachedOkHttp: OkHttpClient = okHttp.newBuilder().cache(null).build()
        private val timeoutClients = ConcurrentHashMap<TimeoutClientKey, OkHttpClient>()
        private val activeCalls = AtomicInteger(0)
        private val retired = AtomicBoolean(false)
        private val closedResources = AtomicBoolean(false)
        private val closedDeferred = CompletableDeferred<Unit>()

        val isClosed: Boolean get() = closedDeferred.isCompleted

        fun tryAcquire(): Boolean {
            while (true) {
                if (retired.get()) return false
                val current = activeCalls.get()
                if (activeCalls.compareAndSet(current, current + 1)) {
                    if (!retired.get()) return true
                    release()
                    return false
                }
            }
        }

        fun release() {
            if (activeCalls.decrementAndGet() == 0 && retired.get()) {
                closeNow()
            }
        }

        suspend fun awaitClosed() {
            closedDeferred.await()
        }

        fun clientFor(
            connectTimeoutMs: Int,
            readTimeoutMs: Int,
            bypassDiskCache: Boolean = false,
            followRedirects: Boolean = true,
            callTimeoutMs: Long? = null
        ): OkHttpClient {
            val baseClient = if (bypassDiskCache) uncachedOkHttp else okHttp
            if (connectTimeoutMs == DEFAULT_CONNECT_TIMEOUT_MS &&
                readTimeoutMs == DEFAULT_READ_TIMEOUT_MS &&
                followRedirects &&
                callTimeoutMs == null
            ) {
                return baseClient
            }
            val key = TimeoutClientKey(connectTimeoutMs, readTimeoutMs, bypassDiskCache, followRedirects, callTimeoutMs)
            timeoutClients[key]?.let { return it }
            return synchronized(timeoutClients) {
                timeoutClients.getOrPut(key) {
                    val resolvedCallTimeout = callTimeoutMs?.coerceAtLeast(0L)
                        ?: defaultCallTimeoutMs(connectTimeoutMs, readTimeoutMs)
                    baseClient.newBuilder()
                        .connectTimeout(connectTimeoutMs.toLong(), TimeUnit.MILLISECONDS)
                        .readTimeout(readTimeoutMs.toLong(), TimeUnit.MILLISECONDS)
                        .callTimeout(resolvedCallTimeout, TimeUnit.MILLISECONDS)
                        .followRedirects(followRedirects)
                        .followSslRedirects(followRedirects)
                        .build()
                }
            }
        }

        override fun close() {
            if (retired.compareAndSet(false, true) && activeCalls.get() == 0) {
                closeNow()
            }
        }

        private fun closeNow() {
            if (!closedResources.compareAndSet(false, true)) return
            try {
                runCatching { okHttp.dispatcher.executorService.shutdown() }
                runCatching { okHttp.connectionPool.evictAll() }
                runCatching { okHttpCache?.close() }
                runCatching { externalSession?.close() }
            } finally {
                closedDeferred.complete(Unit)
            }
        }
    }

    private companion object {
        const val DEFAULT_CONNECT_TIMEOUT_MS = 12_000
        const val DEFAULT_READ_TIMEOUT_MS = 18_000
        const val DEFAULT_WRITE_TIMEOUT_MS = 15_000L
        const val DOH_TIMEOUT_MS = 8_000L
        const val DOH_CALL_TIMEOUT_MS = 10_000L
        const val CONFIGURE_DRAIN_TIMEOUT_MS = 2_000L
        const val CLEAR_DRAIN_TIMEOUT_MS = 5_000L
        val BODY_METHODS = setOf("POST", "PUT", "PATCH")

        fun defaultCallTimeoutMs(connectTimeoutMs: Int, readTimeoutMs: Int): Long =
            if (readTimeoutMs > 20_000) 0L
            else maxOf(connectTimeoutMs.toLong() + readTimeoutMs.toLong() * 2L, 30_000L)
    }
}

fun InputStream.readBoundedBytes(maxBytes: Int = 16 * 1024 * 1024): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var total = 0
    while (true) {
        val read = read(buffer)
        if (read == -1) break
        total += read
        check(total <= maxBytes) { "Response exceeded $maxBytes bytes" }
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}

/** Small common view of OkHttp and HttpURLConnection responses, including streaming bodies. */
class NetworkResponse internal constructor(
    private val connection: HttpURLConnection? = null,
    val responseCode: Int,
    private val okHttpResponse: Response? = null,
    private val onClose: () -> Unit = {}
) : Closeable {
    private val closed = AtomicBoolean(false)

    val finalUrl: String?
        get() = okHttpResponse?.request?.url?.toString() ?: connection?.url?.toString()

    internal constructor(response: Response, onClose: () -> Unit = {}) : this(
        responseCode = response.code,
        okHttpResponse = response,
        onClose = onClose
    )

    val inputStream: InputStream?
        get() = if (responseCode in 200..299) {
            okHttpResponse?.body?.byteStream() ?: connection?.inputStream
        } else null

    val errorStream: InputStream?
        get() = if (responseCode !in 200..299) {
            okHttpResponse?.body?.byteStream() ?: connection?.errorStream
        } else null

    fun getHeaderField(name: String): String? = okHttpResponse?.header(name) ?: connection?.getHeaderField(name)

    fun getHeaderFieldLong(name: String, defaultValue: Long): Long =
        getHeaderField(name)?.toLongOrNull() ?: defaultValue

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        try {
            okHttpResponse?.close()
            connection?.disconnect()
        } finally {
            onClose()
        }
    }
}
