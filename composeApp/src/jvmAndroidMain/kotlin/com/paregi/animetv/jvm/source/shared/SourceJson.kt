package com.paregi.animetv.jvm.source.shared

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

fun JSONArray?.toSourceStringList(): List<String> = this?.let { array ->
    (0 until array.length()).mapNotNull { index ->
        // Android's bundled org.json returns "null" from optString on JSON null entries.
        if (array.isNull(index)) null
        else array.optString(index).takeIf(String::isNotBlank)
    }
}.orEmpty()

fun JSONArray?.toSourceGenreList(): List<String> {
    val array = this ?: return emptyList()
    return (0 until array.length()).mapNotNull { index ->
        if (array.isNull(index)) return@mapNotNull null
        val value = array.opt(index)
        if (value is JSONObject) {
            if (value.isNull("name")) null else value.optString("name").takeIf(String::isNotBlank)
        } else {
            value?.toString()?.takeIf(String::isNotBlank)
        }
    }
}

fun String.toSubtitleLanguageTag(): String = when (trim().lowercase(Locale.ROOT)) {
    "english" -> "en"
    "japanese" -> "ja"
    "spanish" -> "es"
    "portuguese" -> "pt"
    "french" -> "fr"
    "german" -> "de"
    "italian" -> "it"
    "russian" -> "ru"
    "arabic" -> "ar"
    "chinese" -> "zh"
    "korean" -> "ko"
    "kurdish", "kurmanji", "kmr", "kur" -> "ku"
    "sorani" -> "ckb"
    "unknown", "" -> "und"
    else -> trim()
}

fun JSONObject.optSourceFlag(key: String): Boolean {
    if (isNull(key)) return false
    val value = opt(key) ?: return false
    return when (value) {
        is Boolean -> value
        is Number -> value.toInt() != 0
        is String -> value.equals("true", ignoreCase = true) || value == "1"
        else -> false
    }
}
