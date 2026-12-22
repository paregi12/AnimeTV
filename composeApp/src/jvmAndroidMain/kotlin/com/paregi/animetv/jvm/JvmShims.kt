package com.paregi.animetv.jvm

import java.net.URLDecoder
import java.net.URLEncoder
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Persistent key-value abstraction shared by Android SharedPreferences and Desktop stores. */
interface KeyValueStore {
    fun getString(key: String, default: String? = null): String?
    fun putString(key: String, value: String?)
    fun getInt(key: String, default: Int): Int
    fun putInt(key: String, value: Int)
    fun getBoolean(key: String, default: Boolean): Boolean
    fun putBoolean(key: String, value: Boolean)
    fun remove(key: String)
    fun allKeys(): Set<String>
}

interface JvmLogger {
    fun info(tag: String, message: String) {}
    fun warn(tag: String, message: String, error: Throwable? = null) {}
    fun error(tag: String, message: String, error: Throwable? = null) {}
}

object NoOpJvmLogger : JvmLogger

/** Thread-safe access-ordered LRU cache safe on Android minSdk 23 and desktop JVM. */
class JvmLruCache<K : Any, V : Any>(private val maxSize: Int) {
    private val map = object : LinkedHashMap<K, V>(minOf(maxSize.coerceAtLeast(1), 64), 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean =
            size > maxSize.coerceAtLeast(1)
    }

    @Synchronized
    fun get(key: K): V? = map[key]

    @Synchronized
    fun put(key: K, value: V): V? = map.put(key, value)

    @Synchronized
    fun remove(key: K): V? = map.remove(key)

    @Synchronized
    fun evictAll() = map.clear()

    @Synchronized
    fun snapshot(): Map<K, V> = LinkedHashMap(map)
}

object JvmClock {
    fun monotonicMillis(): Long = System.nanoTime() / 1_000_000L
}

object JvmUrlUtils {
    fun encodeComponent(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    fun decodeComponent(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

    fun queryParam(url: String, name: String): String? {
        val parsed = url.toHttpUrlOrNull() ?: return null
        return parsed.queryParameter(name)
    }

    fun resolve(baseUrl: String, relativeOrAbsolute: String): String? {
        val base = baseUrl.toHttpUrlOrNull() ?: return null
        return base.resolve(relativeOrAbsolute)?.toString()
    }
}

object JvmHtmlDecoder {
    private val ENTITY_REGEX = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);")

    fun unescape(input: String): String {
        if ('&' !in input) return input
        return ENTITY_REGEX.replace(input) { match ->
            val token = match.groupValues[1]
            when {
                token.startsWith("#x", ignoreCase = true) ->
                    codePointToString(token.substring(2).toIntOrNull(16)) ?: match.value
                token.startsWith("#") ->
                    codePointToString(token.substring(1).toIntOrNull(10)) ?: match.value
                else -> when (token) {
                    "amp" -> "&"
                    "lt" -> "<"
                    "gt" -> ">"
                    "quot" -> "\""
                    "apos" -> "'"
                    "nbsp" -> "\u00A0"
                    "hellip" -> "\u2026"
                    "mdash" -> "\u2014"
                    "ndash" -> "\u2013"
                    "rsquo" -> "\u2019"
                    "lsquo" -> "\u2018"
                    "rdquo" -> "\u201D"
                    "ldquo" -> "\u201C"
                    "zwj" -> "\u200D"
                    "zwnj" -> "\u200C"
                    "lrm" -> "\u200E"
                    "rlm" -> "\u200F"
                    else -> match.value
                }
            }
        }
    }

    private fun codePointToString(cp: Int?): String? {
        if (cp == null || !Character.isValidCodePoint(cp)) return null
        return String(Character.toChars(cp))
    }
}

expect object PlatformBase64 {
    fun decode(input: String): ByteArray
    fun decodeUrlSafe(input: String): ByteArray?
    fun encode(bytes: ByteArray): String
    fun encodeUrlNoPadding(bytes: ByteArray): String
}
