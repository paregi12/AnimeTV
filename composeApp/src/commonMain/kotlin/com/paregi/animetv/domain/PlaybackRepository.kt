package com.paregi.animetv.domain

class TranslationRateLimitedException(message: String) : IllegalStateException(message)

interface TranslationRepository {
    suspend fun translateText(text: String, targetLanguage: String): String
    suspend fun translateSubtitle(
        track: SubtitleTrack,
        headers: Map<String, String>,
        targetLanguage: String
    ): SubtitleTrack?
}
