package com.paregi.animetv.jvm.source.shared

import java.text.Normalizer
import java.util.Locale

private val DIACRITICS_REGEX = Regex("\\p{Mn}+")
private val NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{N}]")

fun normalizeAnimeTitle(value: String): String =
    Normalizer.normalize(Normalizer.normalize(value, Normalizer.Form.NFKC), Normalizer.Form.NFD)
        .replace(DIACRITICS_REGEX, "")
        .lowercase(Locale.ROOT)
        .replace(NON_ALNUM_REGEX, "")
