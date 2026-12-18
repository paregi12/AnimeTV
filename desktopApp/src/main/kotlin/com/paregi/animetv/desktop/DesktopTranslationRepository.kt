package com.paregi.animetv.desktop

import com.paregi.animetv.domain.SubtitleTrack
import com.paregi.animetv.domain.TranslationRepository

internal class DesktopTranslationRepository : TranslationRepository {
    override suspend fun translateText(text: String, targetLanguage: String): String = text

    override suspend fun translateSubtitle(
        track: SubtitleTrack,
        headers: Map<String, String>,
        targetLanguage: String
    ): SubtitleTrack? = null
}
