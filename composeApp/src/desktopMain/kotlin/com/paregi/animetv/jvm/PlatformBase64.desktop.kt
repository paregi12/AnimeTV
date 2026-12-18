package com.paregi.animetv.jvm

import java.util.Base64

actual object PlatformBase64 {
    actual fun decode(input: String): ByteArray = Base64.getMimeDecoder().decode(input)

    actual fun decodeUrlSafe(input: String): ByteArray? = runCatching {
        val normalized = input.trimEnd('=')
        Base64.getUrlDecoder().decode(normalized)
    }.getOrNull()

    actual fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    actual fun encodeUrlNoPadding(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}
