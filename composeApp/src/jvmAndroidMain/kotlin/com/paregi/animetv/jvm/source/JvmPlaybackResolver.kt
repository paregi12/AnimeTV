package com.paregi.animetv.jvm.source

import com.paregi.animetv.domain.PlaybackChoice
import com.paregi.animetv.domain.PlaybackStreamType
import com.paregi.animetv.domain.SubtitleTrack
import com.paregi.animetv.domain.TranslationRateLimitedException
import com.paregi.animetv.domain.TranslationRepository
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
import java.util.Locale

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
        targetLanguage: String
    ): SubtitleTrack? = withContext(Dispatchers.IO) {
        if (targetLanguage.isBlank() || targetLanguage in setOf("hard", "nosub", "dub", "en")) return@withContext null
        fun matchesTarget(track: SubtitleTrack): Boolean {
            val trackLanguage = track.language.lowercase(Locale.ROOT)
            val target = targetLanguage.lowercase(Locale.ROOT)
            return trackLanguage == target || trackLanguage.substringBefore('-') == target.substringBefore('-')
        }
        if (choice.subtitles.any(::matchesTarget)) return@withContext null
        val candidates = choice.subtitles.filter {
            it.language.equals("en", ignoreCase = true) || it.language.startsWith("en-", ignoreCase = true)
        } + choice.subtitles.filter { it.defaultSelected } + choice.subtitles
        val sourceTrack = candidates.distinctBy { it.id }.firstOrNull { track ->
            track.url.substringBefore('?').substringAfterLast('.', "").lowercase(Locale.ROOT) in
                setOf("vtt", "srt", "ass", "ssa")
        } ?: run {
            if (choice.subtitles.isNotEmpty()) {
                logger.warn("Translation", "No translatable subtitle track found for $targetLanguage")
            }
            return@withContext null
        }
        try {
            translationRepository.translateSubtitle(sourceTrack, choice.headers, targetLanguage)
        } catch (cancelled: CancellationException) {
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
