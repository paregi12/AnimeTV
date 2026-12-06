package com.paregi.animetv

import android.util.Base64
import android.util.LruCache
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Arrays
import java.util.zip.InflaterInputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Android implementation of the current Gotaku API and manifest envelope. */
internal object AndroidGotakuCrypto {
    const val DEFAULT_API_VERSION = "11"
    const val DEFAULT_HKDF_INFO = "api-seal|v1"
    private const val MAX_INFLATED_BYTES = 4 * 1024 * 1024

    private val apiSeedV8 = byteArrayOf(
        0xA9.toByte(), 0x61, 0x0D, 0xE5.toByte(), 0x89.toByte(), 0x6A, 0xC7.toByte(), 0x5B,
        0x7C, 0x35, 0x82.toByte(), 0x67, 0xEB.toByte(), 0xD8.toByte(), 0xCC.toByte(), 0x29,
        0xA1.toByte(), 0xCF.toByte(), 0x04, 0x9D.toByte(), 0x6D, 0x6A, 0x82.toByte(), 0x05,
        0x39, 0xB0.toByte(), 0x9B.toByte(), 0x37, 0x12, 0x94.toByte(), 0x50, 0x80.toByte()
    )
    private val apiSeedV10 = byteArrayOf(
        0x1E, 0x63, 0xCE.toByte(), 0xEC.toByte(), 0xB0.toByte(), 0x1A, 0xE4.toByte(), 0x93.toByte(),
        0x37, 0x23, 0x98.toByte(), 0x7B, 0x06, 0x11, 0x7E, 0xB3.toByte(),
        0x28, 0xB5.toByte(), 0xC5.toByte(), 0xD2.toByte(), 0xC2.toByte(), 0x5A, 0xE8.toByte(), 0x23,
        0xF7.toByte(), 0x14, 0x82.toByte(), 0x2B, 0x47, 0x75, 0x7B, 0x52
    )
    val DEFAULT_API_SEED = byteArrayOf(
        0xF5.toByte(), 0x0C, 0x25, 0xCD.toByte(), 0xC4.toByte(), 0xFB.toByte(), 0x97.toByte(), 0x4C,
        0x90.toByte(), 0xAA.toByte(), 0xCE.toByte(), 0x76, 0x84.toByte(), 0x38, 0x8E.toByte(), 0x5A,
        0x64, 0x52, 0x11, 0x17, 0x87.toByte(), 0x7B, 0xAB.toByte(), 0x8A.toByte(),
        0x34, 0x2D, 0xFF.toByte(), 0x0F, 0x36, 0x90.toByte(), 0x29, 0x07
    )
    private val manifestSeed = "458e5403c40a73332706df406193dd6b040a2ea97a6bb59b52b294a61006e6ef"
        .chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private val captionHkdfInfos = listOf("captions-resp|v1", "manifest-resp|v1")
    private val secureRandom = object : ThreadLocal<SecureRandom>() {
        override fun initialValue(): SecureRandom = SecureRandom()
    }
    private val apiKeyCache = LruCache<DerivedKeyCacheKey, ByteArray>(16)

    private class DerivedKeyCacheKey(
        private val version: Int,
        private val seed: ByteArray,
        private val info: String
    ) {
        override fun equals(other: Any?): Boolean =
            this === other || (
                other is DerivedKeyCacheKey &&
                    version == other.version &&
                    info == other.info &&
                    seed.contentEquals(other.seed)
                )

        override fun hashCode(): Int {
            var result = version
            result = 31 * result + seed.contentHashCode()
            result = 31 * result + info.hashCode()
            return result
        }
    }

    fun decryptApi(
        body: ByteArray,
        apiVersion: String = DEFAULT_API_VERSION,
        apiSeed: ByteArray = DEFAULT_API_SEED,
        hkdfInfo: String = DEFAULT_HKDF_INFO
    ): String? {
        if (body.size <= 29) return null
        val versionInt = apiVersion.toIntOrNull() ?: DEFAULT_API_VERSION.toInt()
        val isDefaultSeed = apiSeed.contentEquals(DEFAULT_API_SEED)
        fun matchesVersion(firstByte: Byte): Boolean {
            val v = firstByte.toInt() and 0xFF
            return v == versionInt || (isDefaultSeed && (v == 8 || v == 10))
        }
        fun decryptBlob(blob: ByteArray): String? {
            if (blob.size <= 29 || !matchesVersion(blob[0])) return null
            val blobVersion = blob[0].toInt() and 0xFF
            val seed = when {
                isDefaultSeed && blobVersion == 8 -> apiSeedV8
                isDefaultSeed && blobVersion == 10 -> apiSeedV10
                else -> apiSeed
            }
            val iv = blob.copyOfRange(1, 13)
            val key = cachedApiKey(blobVersion, seed, hkdfInfo) ?: return null
            val compressed = gcmSlice(Cipher.DECRYPT_MODE, key, iv, blob, 13, blob.size - 13) ?: return null
            return (inflate(compressed) as? InflateResult.Text)?.value
        }
        if (matchesVersion(body[0])) {
            decryptBlob(body)?.let { return it }
        }
        val decoded = decodeUrlSafe(String(body, StandardCharsets.UTF_8)) ?: return null
        return decryptBlob(decoded)
    }

    fun newNonce(): ByteArray = ByteArray(16).also { requireNotNull(secureRandom.get()).nextBytes(it) }

    fun encryptManifest(stamp: String, nonce: ByteArray): String? {
        val payload = JSONObject()
            .put("nonce", encodeUrlSafe(nonce))
            .put("stamp", stamp)
            .toString()
        val iv = ByteArray(12).also { requireNotNull(secureRandom.get()).nextBytes(it) }
        val encrypted = gcm(Cipher.ENCRYPT_MODE, manifestSeed, iv, payload.toByteArray(StandardCharsets.UTF_8)) ?: return null
        return encodeUrlSafe(iv + encrypted)
    }

    fun decryptManifest(body: String, nonce: ByteArray): String? {
        val blob = decodeUrlSafe(body) ?: return null
        if (blob.size < 28) return null
        val key = hkdf(manifestSeed, nonce, "manifest-resp|v1".toByteArray(StandardCharsets.UTF_8), 32) ?: return null
        return gcmSlice(Cipher.DECRYPT_MODE, key, blob.copyOfRange(0, 12), blob, 12, blob.size - 12)
            ?.toString(StandardCharsets.UTF_8)
    }

    fun decryptCaption(body: String, nonce: ByteArray): String? {
        val blob = decodeUrlSafe(body) ?: return null
        if (blob.size < 28) return null
        val iv = blob.copyOfRange(0, 12)
        for (info in captionHkdfInfos) {
            val key = hkdf(manifestSeed, nonce, info.toByteArray(StandardCharsets.UTF_8), 32) ?: continue
            val plain = gcmSlice(Cipher.DECRYPT_MODE, key, iv, blob, 12, blob.size - 12) ?: continue
            val inflated = when (val result = inflate(plain)) {
                is InflateResult.Text -> result.value
                InflateResult.Overflow -> return null
                InflateResult.InvalidStream -> plain.toString(StandardCharsets.UTF_8)
            }
            val trimmed = inflated.trimStart().removePrefix("\uFEFF").trimStart()
            if (trimmed.startsWith("{")) {
                val unwrapped = runCatching {
                    val obj = JSONObject(trimmed)
                    if (obj.has("vtt") && !obj.isNull("vtt")) obj.optString("vtt") else null
                }.getOrNull()
                if (unwrapped != null) return unwrapped
            }
            return inflated
        }
        return null
    }

    private fun cachedApiKey(version: Int, seed: ByteArray, info: String): ByteArray? {
        val key = DerivedKeyCacheKey(version, seed, info)
        apiKeyCache.get(key)?.let { return it }
        val derived = hkdf(seed, ByteArray(0), info.toByteArray(StandardCharsets.UTF_8), 32) ?: return null
        apiKeyCache.put(key, derived)
        return derived
    }

    internal fun decodeUrlSafe(value: String): ByteArray? = runCatching {
        val cleaned = value.trim().trimEnd('=').replace('-', '+').replace('_', '/')
        val padded = if (cleaned.length % 4 == 0) cleaned else cleaned + "=".repeat(4 - cleaned.length % 4)
        Base64.decode(padded, Base64.NO_WRAP)
    }.getOrNull()

    internal fun encodeUrlSafe(value: ByteArray): String =
        Base64.encodeToString(value, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP).trim()

    internal fun hkdf(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray? {
        val actualSalt = if (salt.isEmpty()) ByteArray(32) else salt
        val prk = hmac(actualSalt, ikm) ?: return null
        val output = ByteArrayOutputStream()
        var previous = ByteArray(0)
        var counter = 1
        while (output.size() < length) {
            previous = hmac(prk, previous + info + byteArrayOf(counter.toByte())) ?: return null
            output.write(previous)
            counter++
        }
        return Arrays.copyOf(output.toByteArray(), length)
    }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray? = runCatching {
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            doFinal(data)
        }
    }.getOrNull()

    internal fun gcm(mode: Int, key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray? =
        gcmSlice(mode, key, iv, data, 0, data.size)

    private fun gcmSlice(
        mode: Int,
        key: ByteArray,
        iv: ByteArray,
        data: ByteArray,
        offset: Int,
        length: Int
    ): ByteArray? = runCatching {
        Cipher.getInstance("AES/GCM/NoPadding").run {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            doFinal(data, offset, length)
        }
    }.getOrNull()

    private sealed interface InflateResult {
        data class Text(val value: String) : InflateResult
        data object Overflow : InflateResult
        data object InvalidStream : InflateResult
    }

    private fun inflate(data: ByteArray): InflateResult = try {
        InflaterInputStream(ByteArrayInputStream(data)).use { input ->
            val out = ByteArrayOutputStream(minOf(data.size * 4, 1 shl 20))
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n == -1) break
                total += n
                if (total > MAX_INFLATED_BYTES) return InflateResult.Overflow
                out.write(buf, 0, n)
            }
            InflateResult.Text(out.toString("UTF-8"))
        }
    } catch (_: Exception) {
        InflateResult.InvalidStream
    }
}
