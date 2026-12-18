package com.paregi.animetv.jvm

import android.util.Base64

actual object PlatformBase64 {
    actual fun decode(input: String): ByteArray = Base64.decode(input, Base64.DEFAULT)

    actual fun decodeUrlSafe(input: String): ByteArray? = runCatching {
        Base64.decode(input, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }.getOrNull()

    actual fun encode(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    actual fun encodeUrlNoPadding(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
}
