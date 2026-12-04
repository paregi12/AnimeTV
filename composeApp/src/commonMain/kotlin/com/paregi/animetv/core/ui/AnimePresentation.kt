package com.paregi.animetv.core.ui

import androidx.compose.runtime.Immutable
import com.paregi.animetv.domain.Anime
import com.paregi.animetv.domain.displayRPlusRating
import kotlin.math.roundToInt

private val IMAGE_CDN_HOSTS = listOf(
    "img.flawlessfiles.com/",
    "cdn.noitatnemucod.net/",
    "img.zorores.com/"
)
private val SYNOPSIS_BREAK_REGEX = Regex("(?i)<br\\s*/?>|</(p|div|li)\\s*>")
private val SYNOPSIS_TAG_REGEX = Regex("<[^>]*>")
private val SYNOPSIS_NBSP_REGEX = Regex("(?i)&nbsp;")
private val SYNOPSIS_AMP_REGEX = Regex("(?i)&amp;|&#38;")
private val SYNOPSIS_QUOT_REGEX = Regex("(?i)&quot;|&#34;")
private val SYNOPSIS_APOS_REGEX = Regex("(?i)&#39;|&apos;")
private val SYNOPSIS_LT_REGEX = Regex("(?i)&lt;")
private val SYNOPSIS_GT_REGEX = Regex("(?i)&gt;")
private val SYNOPSIS_SPACES_REGEX = Regex("[ \\t]+")
private val SYNOPSIS_NEWLINES_REGEX = Regex("\\n{2,}")
private val SYNOPSIS_PARAGRAPH_NEWLINES_REGEX = Regex("\\n{3,}")
private val DIGITS_REGEX = Regex("\\d+")
private val DURATION_HOUR_REGEX = Regex("""(\d+)\s*(?:hr|hrs|hour|hours|h)\b""", RegexOption.IGNORE_CASE)
private val DURATION_MIN_REGEX = Regex("""(\d+)\s*(?:min|mins|minute|minutes|m)\b""", RegexOption.IGNORE_CASE)
private val DURATION_SEC_REGEX = Regex("""(\d+)\s*(?:sec|secs|second|seconds|s)\b""", RegexOption.IGNORE_CASE)
private val UPCOMING_MONTH_NAMES = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

internal fun formatAnimeDuration(raw: String?): String? {
    val trimmed = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
    val hours = DURATION_HOUR_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.toIntOrNull()
    val mins = DURATION_MIN_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.toIntOrNull()
    return when {
        hours != null -> {
            val extraMins = mins ?: 0
            "${hours * 60 + extraMins} min"
        }
        mins != null -> "$mins min"
        DURATION_SEC_REGEX.containsMatchIn(trimmed) -> trimmed.lowercase()
        else -> DIGITS_REGEX.find(trimmed)?.value?.let { "$it min" } ?: trimmed.lowercase()
    }
}

internal fun imageCdnUrl(url: String?, enabled: Boolean): String? {
    if (url.isNullOrBlank() || !enabled || url.contains("wsrv.nl", ignoreCase = true)) return url
    val supportedHost = IMAGE_CDN_HOSTS.any { url.contains(it, ignoreCase = true) }
    if (!supportedHost) return url
    return "https://wsrv.nl/?url=${encodeURIComponent(url)}&w=256&we"
}

private fun encodeURIComponent(value: String): String = buildString {
    val hex = "0123456789ABCDEF"
    value.encodeToByteArray().forEach { byte ->
        val code = byte.toInt() and 0xFF
        val safe = code in 0x41..0x5A || code in 0x61..0x7A || code in 0x30..0x39 ||
            code == 0x2D || code == 0x5F || code == 0x2E || code == 0x21 ||
            code == 0x7E || code == 0x2A || code == 0x27 || code == 0x28 || code == 0x29
        if (safe) append(code.toChar()) else {
            append('%')
            append(hex[code shr 4])
            append(hex[code and 0x0F])
        }
    }
}

internal fun displayAnimeTitle(anime: Anime, japaneseTitles: Boolean): String =
    if (japaneseTitles) anime.originalTitle?.takeIf { it.isNotBlank() } ?: anime.title else anime.title

internal fun displayAnimeSynopsis(synopsis: String, preserveParagraphs: Boolean = false): String = synopsis
    .replace(SYNOPSIS_BREAK_REGEX, "\n")
    .replace(SYNOPSIS_TAG_REGEX, "")
    .replace(SYNOPSIS_NBSP_REGEX, " ")
    .replace(SYNOPSIS_AMP_REGEX, "&")
    .replace(SYNOPSIS_QUOT_REGEX, "\"")
    .replace(SYNOPSIS_APOS_REGEX, "'")
    .replace(SYNOPSIS_LT_REGEX, "<")
    .replace(SYNOPSIS_GT_REGEX, ">")
    .replace(SYNOPSIS_SPACES_REGEX, " ")
    .replace(
        if (preserveParagraphs) SYNOPSIS_PARAGRAPH_NEWLINES_REGEX else SYNOPSIS_NEWLINES_REGEX,
        if (preserveParagraphs) "\n\n" else "\n"
    )
    .trim()

internal enum class CardBadgeMode {
    Catalog,
    Schedule,
    AniListMyList,
    MalMyList,
    LocalMyList
}

@Immutable
internal data class CardBadgeData(
    val format: String? = null,
    val subEpisode: Int? = null,
    val dubEpisode: Int? = null,
    val totalEpisodes: Int? = null,
    val airedEpisode: Int? = null,
    val isAdult: Boolean = false,
    val rating: String? = null,
    val score: Int? = null,
    val scoreFormatted: String? = null,
    val duration: String? = null,
    val year: String? = null,
    val isUpcoming: Boolean = false,
    val progressPercent: Float? = null,
    val progressEpisode: String? = null,
    val hasNextAired: Boolean = false,
    val airingTime: String? = null,
    val airingAired: Boolean = false
)

internal fun resolveCardBadges(
    anime: Anime,
    progressPercent: Float? = null,
    progressEpisode: String? = null,
    airingAired: Boolean? = null,
    airingTime: String? = null,
    mode: CardBadgeMode = CardBadgeMode.Catalog,
    showBottomBadges: Boolean = false
): CardBadgeData {
    val normFormat = anime.format
        ?.replace("TV_SHORT", "TV", ignoreCase = true)
        ?.takeIf { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }
        ?.uppercase()
    val rPlusRating = displayRPlusRating(anime.rating, anime.adult)
    val isAdult = rPlusRating != null
    val nextAiredEp = anime.nextAiringEpisode?.let { it - 1 }?.takeIf { it > 0 }
    val watchedNum = progressEpisode?.let { DIGITS_REGEX.find(it)?.value?.toIntOrNull() } ?: 0
    val isAniList = anime.id.startsWith("anilist:")

    return when (mode) {
        CardBadgeMode.LocalMyList -> CardBadgeData(
            format = normFormat,
            progressPercent = progressPercent,
            progressEpisode = progressEpisode?.takeIf { it.isNotBlank() }
        )
        CardBadgeMode.MalMyList -> CardBadgeData(
            format = normFormat,
            totalEpisodes = anime.episodeCount?.takeIf { it > 0 },
            progressEpisode = progressEpisode?.takeIf { it.isNotBlank() }
        )
        CardBadgeMode.AniListMyList -> CardBadgeData(
            format = normFormat,
            totalEpisodes = anime.episodeCount?.takeIf { it > 0 },
            airedEpisode = nextAiredEp,
            isAdult = isAdult,
            rating = rPlusRating,
            progressEpisode = progressEpisode?.takeIf { it.isNotBlank() },
            hasNextAired = nextAiredEp != null && watchedNum < nextAiredEp
        )
        CardBadgeMode.Schedule -> {
            val isMovie = normFormat == "MOVIE"
            val totalEpisodes = if (isMovie) null else anime.episodeCount?.takeIf { it > 0 }
            val airedEpisode = if (isMovie) {
                1
            } else {
                nextAiredEp ?: if (anime.status?.contains("airing", ignoreCase = true) == true) {
                    anime.episodeCount?.takeIf { it > 0 }
                } else null
            }
            CardBadgeData(
                format = normFormat,
                totalEpisodes = totalEpisodes,
                airedEpisode = airedEpisode,
                isAdult = isAdult,
                rating = rPlusRating,
                progressPercent = progressPercent,
                progressEpisode = progressEpisode,
                airingTime = airingTime,
                airingAired = airingAired ?: false
            )
        }
        CardBadgeMode.Catalog -> {
            if (!isAniList) {
                val haveEpCount = (if (anime.latestSubEpisode > 0) 1 else 0) + (if (anime.latestDubEpisode > 0) 1 else 0)
                val positiveEpisodeCount = anime.episodeCount?.takeIf { it > 0 }
                CardBadgeData(
                    format = normFormat,
                    subEpisode = anime.latestSubEpisode.takeIf { it > 0 },
                    dubEpisode = anime.latestDubEpisode.takeIf { it > 0 },
                    totalEpisodes = if (haveEpCount < 2) positiveEpisodeCount else null,
                    airedEpisode = if (haveEpCount == 0) positiveEpisodeCount else null,
                    progressPercent = progressPercent,
                    progressEpisode = progressEpisode,
                    airingTime = airingTime,
                    airingAired = airingAired ?: false
                )
            } else {
                val allowBottom = showBottomBadges
                val durationFormatted = if (allowBottom) {
                    formatAnimeDuration(anime.duration)?.lowercase()
                } else null
                val scoreVal = if (allowBottom) {
                    anime.score?.takeIf { it > 0f }?.let { if (it > 10f) it / 10f else it }
                } else null
                val scoreFormatted = scoreVal?.takeIf { it > 0f }?.let {
                    val rounded = kotlin.math.round(it * 10f) / 10f
                    if (rounded % 1f == 0f) "${rounded.toInt()}.0" else rounded.toString()
                }
                val scorePercent = if (allowBottom) {
                    anime.score?.takeIf { it > 0f }?.let { raw ->
                        if (raw <= 10f) (raw * 10f).roundToInt() else raw.roundToInt()
                    }?.coerceIn(0, 100)
                } else null
                val isMovie = normFormat == "MOVIE"
                val totalEpisodes = if (isMovie) null else anime.episodeCount?.takeIf { it > 0 }
                val airedEpisode = if (isMovie) {
                    1
                } else {
                    nextAiredEp ?: if (anime.status?.contains("airing", ignoreCase = true) == true) {
                        anime.episodeCount?.takeIf { it > 0 }
                    } else null
                }
                val isUpcoming = allowBottom && anime.status?.contains("not_yet", ignoreCase = true) == true
                val displayYear = anime.year
                val monthShort = anime.startMonth?.let { UPCOMING_MONTH_NAMES.getOrNull(it - 1) }
                val yearBadge = if (!allowBottom) {
                    null
                } else if (isUpcoming && displayYear != null && monthShort != null) {
                    "$monthShort $displayYear"
                } else {
                    displayYear?.toString()
                }
                CardBadgeData(
                    format = normFormat,
                    totalEpisodes = totalEpisodes,
                    airedEpisode = airedEpisode,
                    isAdult = allowBottom && isAdult,
                    rating = if (allowBottom) rPlusRating else null,
                    score = scorePercent,
                    scoreFormatted = scoreFormatted,
                    duration = durationFormatted,
                    year = yearBadge,
                    isUpcoming = isUpcoming,
                    progressPercent = progressPercent,
                    progressEpisode = progressEpisode,
                    airingTime = airingTime,
                    airingAired = airingAired ?: false
                )
            }
        }
    }
}
