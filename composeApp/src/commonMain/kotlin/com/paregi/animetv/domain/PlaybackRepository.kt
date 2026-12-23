package com.paregi.animetv.domain

data class LiveSubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

class TranslationRateLimitedException(message: String) : IllegalStateException(message)

interface TranslationRepository {
    suspend fun translateText(text: String, targetLanguage: String): String
    suspend fun translateSubtitle(
        track: SubtitleTrack,
        headers: Map<String, String>,
        targetLanguage: String
    ): SubtitleTrack?
    suspend fun translateSubtitle(
        track: SubtitleTrack,
        headers: Map<String, String>,
        targetLanguage: String,
        onProgress: suspend (List<LiveSubtitleCue>) -> Unit
    ): SubtitleTrack? = translateSubtitle(track, headers, targetLanguage)
}

private val TRANSLATABLE_SUBTITLE_EXTENSIONS = setOf("vtt", "srt", "ass", "ssa")
private val TRANSLATABLE_SUBTITLE_MIME_TYPES = setOf(
    "text/vtt",
    "text/x-ssa",
    "text/x-ass",
    "application/x-subrip"
)

fun subtitleTrackMatchesLanguage(track: SubtitleTrack, targetLanguage: String): Boolean {
    val target = targetLanguage.trim().lowercase().replace('_', '-')
    if (target.isEmpty()) return false
    val trackLang = track.language.trim().lowercase().replace('_', '-')
    if (trackLang.isEmpty()) return false
    return trackLang == target || trackLang.substringBefore('-') == target.substringBefore('-')
}

fun subtitleTrackExtension(track: SubtitleTrack): String =
    track.url.substringBefore('?').substringBefore('#').substringAfterLast('.', "").lowercase()

fun isTranslatableSubtitleTrack(track: SubtitleTrack): Boolean {
    if (subtitleTrackExtension(track) in TRANSLATABLE_SUBTITLE_EXTENSIONS) return true
    val mime = track.mimeType?.substringBefore(';')?.trim()?.lowercase()
    return mime != null && mime in TRANSLATABLE_SUBTITLE_MIME_TYPES
}

fun selectTranslatableSubtitleTrack(subtitles: List<SubtitleTrack>): SubtitleTrack? {
    val candidates = subtitles.filter {
        val lang = it.language.trim().lowercase().replace('_', '-')
        lang == "en" || lang.startsWith("en-")
    } + subtitles.filter { it.defaultSelected } + subtitles
    return candidates.distinctBy { it.id }.firstOrNull(::isTranslatableSubtitleTrack)
}
