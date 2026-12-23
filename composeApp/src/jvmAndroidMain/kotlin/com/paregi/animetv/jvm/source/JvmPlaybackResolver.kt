package com.paregi.animetv.jvm.source

import com.paregi.animetv.domain.LiveSubtitleCue
import com.paregi.animetv.domain.PlaybackChoice
import com.paregi.animetv.domain.PlaybackStreamType
import com.paregi.animetv.domain.SubtitleTrack
import com.paregi.animetv.domain.TranslationRateLimitedException
import com.paregi.animetv.domain.TranslationRepository
import com.paregi.animetv.domain.selectTranslatableSubtitleTrack
import com.paregi.animetv.domain.subtitleTrackExtension
import com.paregi.animetv.domain.subtitleTrackMatchesLanguage
import com.paregi.animetv.jvm.JvmLogger
import com.paregi.animetv.jvm.JvmNetworkStack
import com.paregi.animetv.jvm.KeyValueStore
import com.paregi.animetv.jvm.LocalStreamProxy
import com.paregi.animetv.jvm.NoOpJvmLogger
import com.paregi.animetv.jvm.source.gotaku.GotakuPlaybackResolver
import com.paregi.animetv.jvm.source.reanime.ReAnimePlaybackResolver
import com.paregi.animetv.jvm.source.shared.SourceRequestJson
import com.paregi.animetv.jvm.source.shared.SourceRequestText
import com.paregi.animetv.jvm.source.shared.SourceRequestTextWithUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Selects a provider playback resolver and translates subtitles on demand. */
class JvmPlaybackResolver(
    streamProxy: LocalStreamProxy,
    catalogApi: JvmCatalogApi,
    requestText: SourceRequestText,
    requestJsonCall: SourceRequestJson,
    private val translationRepository: TranslationRepository,
    cacheGeneration: () -> Long = { 0L },
    keyValueStore: KeyValueStore? = null,
    networkStack: JvmNetworkStack? = null,
    requestTextWithUrl: SourceRequestTextWithUrl = { url, body, contentType, accept, source, referer, origin ->
        url to requestText(url, body, contentType, accept, source, referer, origin)
    },
    private val logger: JvmLogger = NoOpJvmLogger
) {
    private val gotakuResolver = GotakuPlaybackResolver(streamProxy, catalogApi, requestText, requestTextWithUrl)
    private val reAnimeResolver = ReAnimePlaybackResolver(
        streamProxy = streamProxy,
        catalogApi = catalogApi,
        requestText = requestText,
        requestJsonCall = requestJsonCall,
        cacheGeneration = cacheGeneration,
        keyValueStore = keyValueStore,
        networkStack = networkStack
    )

    suspend fun resolvePlayback(
        episodeId: String,
        preferDub: Boolean,
        mirrorIndex: Int,
        subtitleLanguage: String,
        hasSub: Boolean,
        requestedStreamType: PlaybackStreamType?,
        source: CatalogSource
    ): PlaybackChoice = withContext(Dispatchers.IO) {
        if (source.isReAnime) {
            reAnimeResolver.resolvePlayback(
                episodeId = episodeId,
                preferDub = preferDub,
                mirrorIndex = mirrorIndex,
                subtitleLanguage = subtitleLanguage,
                requestedStreamType = requestedStreamType,
                source = source
            )
        } else {
            gotakuResolver.resolvePlayback(
                episodeId = episodeId,
                preferDub = preferDub,
                hasSub = hasSub,
                source = source,
                mirrorIndex = mirrorIndex,
                subtitleLanguage = subtitleLanguage,
                requestedStreamType = requestedStreamType
            )
        }
    }

    suspend fun translateChoiceSubtitle(
        choice: PlaybackChoice,
        targetLanguage: String,
        onProgress: suspend (List<LiveSubtitleCue>) -> Unit = {}
    ): SubtitleTrack? = withContext(Dispatchers.IO) {
        if (targetLanguage.isBlank() || targetLanguage in setOf("hard", "nosub", "dub", "en")) return@withContext null
        if (choice.subtitles.any { subtitleTrackMatchesLanguage(it, targetLanguage) }) {
            logger.info("Translation", "Skipping translation for $targetLanguage: matching subtitle track already present")
            return@withContext null
        }
        if (choice.subtitles.isEmpty()) {
            logger.info("Translation", "Skipping translation for $targetLanguage: no soft subtitles (streamType=${choice.selectedStreamType})")
            return@withContext null
        }
        val sourceTrack = selectTranslatableSubtitleTrack(choice.subtitles) ?: run {
            logger.warn("Translation", "No translatable subtitle track found for $targetLanguage (tracks=${choice.subtitles.size}, streamType=${choice.selectedStreamType})")
            return@withContext null
        }
        val sourceFormat = subtitleTrackExtension(sourceTrack)
            .ifBlank { sourceTrack.mimeType?.substringBefore(';')?.trim().orEmpty().ifBlank { "unknown" } }
        logger.info(
            "Translation",
            "Starting subtitle translation: source=${sourceTrack.language.ifBlank { "unknown" }} target=$targetLanguage format=$sourceFormat streamType=${choice.selectedStreamType}"
        )
        try {
            val translated = translationRepository.translateSubtitle(sourceTrack, choice.headers, targetLanguage, onProgress)
            if (translated == null) {
                logger.warn(
                    "Translation",
                    "Subtitle translation returned null for $targetLanguage (source=${sourceTrack.language.ifBlank { "unknown" }}, format=$sourceFormat)"
                )
            } else {
                val outExt = subtitleTrackExtension(translated)
                    .ifBlank { translated.mimeType?.substringBefore(';')?.trim().orEmpty().ifBlank { "unknown" } }
                logger.info("Translation", "Subtitle translation ready: target=$targetLanguage outExt=$outExt")
            }
            translated
        } catch (cancelled: CancellationException) {
            logger.info("Translation", "Subtitle translation cancelled for $targetLanguage")
            throw cancelled
        } catch (rateLimited: TranslationRateLimitedException) {
            logger.warn("Translation", "Subtitle translation rate limited for $targetLanguage", rateLimited)
            throw rateLimited
        } catch (error: Exception) {
            logger.warn("Translation", "Subtitle translation failed for $targetLanguage", error)
            null
        }
    }
}
